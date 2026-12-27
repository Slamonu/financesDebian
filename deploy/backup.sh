#!/usr/bin/env bash
# FinancesDebian nightly database backup (#19). See docs/backup-and-restore.md.
#
# Runs on the Raspberry Pi as root, in two ways:
#   my-wallet-backup                     nightly, from my-wallet-backup.timer: steps 1-5
#   my-wallet-backup --pre-deploy <tag>  from deploy.sh before a release starts: steps 1-3 into pre-deploy/, then
#                                        keeps the newest KEEP_PRE_DEPLOY copies. Waits for a running nightly backup
#                                        instead of skipping, so a release never starts without its backup.
# Both write straight to the stick, so backups add almost no writes to the microSD card.
#
# 1. Checks that the USB stick is mounted (its marker file), so copies never land on the microSD card.
# 2. Makes room: while free space is below MIN_FREE_MB plus the size of the last dump, deletes the oldest daily
#    copy (never the newest one).
# 3. pg_dump -Fc to a temporary file, checks it with pg_restore --list, moves it into daily/ and writes a .sha256.
# 4. Rolls copies up: the first Sunday's copy of a month goes to monthly/ and replaces the weekly and daily copies;
#    any other Sunday's copy goes to weekly/ and replaces the daily copies. If the Pi was off that Sunday, the next
#    backup takes its place. Also copies deploy.sh's pre-deploy backups from the card to pre-deploy/.
# 5. Deletes monthly copies more than KEEP_MONTHS calendar months old and all but the newest KEEP_PRE_DEPLOY
#    pre-deploy copies.
#
# Settings live in /etc/my-wallet/backup.env (see backup.env.example). PG_DUMP_CMD, PG_RESTORE_CMD, FREE_KB_CMD,
# LOCK_FILE and BACKUP_DATE exist so src/test/shell/backup_test.sh can run this without PostgreSQL or root.
set -euo pipefail

log() { echo "[backup] $*"; }
die() { echo "[backup] ERROR: $*" >&2; exit 1; }

mode=nightly
release_tag=
case "${1:-}" in
  "") ;;
  --pre-deploy)
    mode=pre-deploy
    release_tag="${2:-}"
    [[ $release_tag =~ ^[A-Za-z0-9._-]+$ ]] || die "invalid release tag '$release_tag' (usage: $0 --pre-deploy <tag>)"
    ;;
  *) die "unknown argument '$1' (usage: $0 [--pre-deploy <tag>])" ;;
esac

BACKUP_CONFIG="${BACKUP_CONFIG:-/etc/my-wallet/backup.env}"
if [[ -r $BACKUP_CONFIG ]]; then
  # shellcheck source=/dev/null
  source "$BACKUP_CONFIG"
fi

BACKUP_DIR="${BACKUP_DIR:-/mnt/backups/my-wallet}"
DB_NAME="${DB_NAME:-mywallet}"
DEPLOY_BACKUPS_DIR="${DEPLOY_BACKUPS_DIR:-/opt/my-wallet/backups}"
KEEP_MONTHS="${KEEP_MONTHS:-12}"
KEEP_PRE_DEPLOY="${KEEP_PRE_DEPLOY:-10}"
MIN_FREE_MB="${MIN_FREE_MB:-200}"
PG_DUMP_CMD="${PG_DUMP_CMD:-runuser -u postgres -- pg_dump}"
PG_RESTORE_CMD="${PG_RESTORE_CMD:-pg_restore}"
FREE_KB_CMD="${FREE_KB_CMD:-}"
LOCK_FILE="${LOCK_FILE:-/run/my-wallet-backup.lock}"
LOCK_WAIT_SECONDS="${LOCK_WAIT_SECONDS:-900}"
BACKUP_DATE="${BACKUP_DATE:-now}"
MARKER=".my-wallet-backups"

DAILY="$BACKUP_DIR/daily"
WEEKLY="$BACKUP_DIR/weekly"
MONTHLY="$BACKUP_DIR/monthly"
PRE_DEPLOY="$BACKUP_DIR/pre-deploy"

read -ra pg_dump_cmd <<<"$PG_DUMP_CMD"
read -ra pg_restore_cmd <<<"$PG_RESTORE_CMD"

free_kb() {
  if [[ -n $FREE_KB_CMD ]]; then
    "$FREE_KB_CMD" "$BACKUP_DIR"
  else
    df -Pk "$BACKUP_DIR" | awk 'NR == 2 {print $4}'
  fi
}

copies_oldest_first() { # <folder>: this database's copies; the timestamp in the name sorts them by age
  find "$1" -maxdepth 1 -type f -name "$DB_NAME-*.dump" -printf '%f\n' 2>/dev/null | sort
}

remove_copy() { # <folder> <file name>
  rm -f -- "$1/$2" "$1/$2.sha256"
}

day_of() { # <copy file name>, e.g. mywallet-20261207-031700.dump -> 20261207
  local stamp=${1#"$DB_NAME"-}
  echo "${stamp:0:8}"
}

has_copy_since() { # <folder> <YYYYMMDD>
  local copy
  while read -r copy; do
    (($(day_of "$copy") >= $2)) && return 0
  done < <(copies_oldest_first "$1")
  return 1
}

remove_all_copies() { # <folder>
  local copy
  while read -r copy; do
    remove_copy "$1" "$copy"
    log "removed $copy from $(basename "$1")/"
  done < <(copies_oldest_first "$1")
}

first_sunday_of() { # <YYYY-MM> -> YYYYMMDD
  local weekday
  weekday=$(date -d "$1-01" +%w)
  date -d "$1-01 +$(((7 - weekday) % 7)) days" +%Y%m%d
}

month_number() { # <YYYYMMDD> -> months since year 0, so two dates can be subtracted
  echo $((10#${1:0:4} * 12 + 10#${1:4:2}))
}

keep_newest_by_age() { # <folder> <how many>: for pre-deploy copies, whose names start with the release tag
  local file
  find "$1" -maxdepth 1 -type f -name '*.dump' -printf '%T@ %f\n' | sort -rn | tail -n +"$(($2 + 1))" \
    | cut -d' ' -f2- | while read -r file; do
      remove_copy "$1" "$file"
      log "removed old pre-deploy copy $file"
    done
}

# --- 0. One backup at a time (flock is part of util-linux on the Pi) ---------------------------------------------
if command -v flock >/dev/null 2>&1; then
  exec 9>"$LOCK_FILE"
  if [[ $mode == nightly ]]; then
    flock -n 9 || { log "another backup is running, skipping"; exit 0; }
  else
    flock -w "$LOCK_WAIT_SECONDS" 9 || die "another backup held the lock for over ${LOCK_WAIT_SECONDS}s"
  fi
fi

# --- 1. Is the stick there? -----------------------------------------------------------------------------------------
[[ -f $BACKUP_DIR/$MARKER ]] \
  || die "$BACKUP_DIR is not the backup stick (no $MARKER marker); is it plugged in and mounted? Nothing was written."

umask 077
mkdir -p "$DAILY" "$WEEKLY" "$MONTHLY" "$PRE_DEPLOY"
stamp=$(date -d "$BACKUP_DATE" +%Y%m%d-%H%M%S)
today=${stamp:0:8}
if [[ $mode == nightly ]]; then
  target="$DAILY"
  name="$DB_NAME-$stamp.dump"
else
  target="$PRE_DEPLOY"
  name="$DB_NAME-before-$release_tag-$stamp.dump"
fi

# --- 2. Make room ----------------------------------------------------------------------------------------------------
last_kb=0
for folder in "$DAILY" "$WEEKLY" "$MONTHLY"; do   # the newest copy is in the first of these that has any
  last=$(copies_oldest_first "$folder" | tail -n 1)
  if [[ -n $last ]]; then
    last_kb=$(($(wc -c <"$folder/$last") / 1024))
    break
  fi
done
needed_kb=$((MIN_FREE_MB * 1024 + last_kb))
while (($(free_kb) < needed_kb)); do
  mapfile -t dailies < <(copies_oldest_first "$DAILY")
  ((${#dailies[@]} > 1)) \
    || die "not enough free space on $BACKUP_DIR ($(free_kb) KB free, $needed_kb KB needed) even after removing old copies"
  remove_copy "$DAILY" "${dailies[0]}"
  log "low on space: removed the oldest daily copy ${dailies[0]}"
done

# --- 3. Dump, check, keep ---------------------------------------------------------------------------------------------
partial="$target/.$name.partial"
trap 'rm -f -- "$partial"' EXIT
"${pg_dump_cmd[@]}" -Fc "$DB_NAME" >"$partial" || die "pg_dump failed for $DB_NAME; no new copy was written"
"${pg_restore_cmd[@]}" --list "$partial" >/dev/null 2>&1 \
  || die "the new dump of $DB_NAME does not pass pg_restore --list; it was deleted"
mv -- "$partial" "$target/$name"
(cd "$target" && sha256sum -- "$name" >"$name.sha256")
log "backed up $DB_NAME to $target/$name ($(($(wc -c <"$target/$name") / 1024)) KB)"

if [[ $mode == pre-deploy ]]; then
  keep_newest_by_age "$PRE_DEPLOY" "$KEEP_PRE_DEPLOY"
  exit 0
fi

# --- 4. Roll up into weekly and monthly copies, and collect pre-deploy copies -----------------------------------------
# Older copies are only deleted once the new one, already checked above, is in its final folder.
last_sunday=$(date -d "$today -$(date -d "$today" +%w) days" +%Y%m%d)
month_start=$(first_sunday_of "${today:0:4}-${today:4:2}")
if ((today < month_start)); then   # before this month's first Sunday the previous month's still counts
  month_start=$(first_sunday_of "$(date -d "${today:0:6}01 -1 month" +%Y-%m)")
fi

if ! has_copy_since "$MONTHLY" "$month_start"; then
  mv -- "$DAILY/$name" "$DAILY/$name.sha256" "$MONTHLY/"
  log "kept $name as the monthly copy"
  remove_all_copies "$WEEKLY"
  remove_all_copies "$DAILY"
elif ! has_copy_since "$WEEKLY" "$last_sunday" && ! has_copy_since "$MONTHLY" "$last_sunday"; then
  mv -- "$DAILY/$name" "$DAILY/$name.sha256" "$WEEKLY/"
  log "kept $name as the weekly copy"
  remove_all_copies "$DAILY"
fi

if [[ -d $DEPLOY_BACKUPS_DIR ]]; then
  while read -r file; do
    [[ -e $PRE_DEPLOY/$file ]] && continue
    cp -p -- "$DEPLOY_BACKUPS_DIR/$file" "$PRE_DEPLOY/$file"
    (cd "$PRE_DEPLOY" && sha256sum -- "$file" >"$file.sha256")
    log "copied pre-deploy backup $file"
  done < <(find "$DEPLOY_BACKUPS_DIR" -maxdepth 1 -type f -name '*.dump' -printf '%f\n')
fi

# --- 5. Retention ---------------------------------------------------------------------------------------------------
while read -r copy; do
  if (($(month_number "$today") - $(month_number "$(day_of "$copy")") > KEEP_MONTHS)); then
    remove_copy "$MONTHLY" "$copy"
    log "removed old monthly copy $copy"
  fi
done < <(copies_oldest_first "$MONTHLY")
keep_newest_by_age "$PRE_DEPLOY" "$KEEP_PRE_DEPLOY"
log "done: $(free_kb) KB free on $BACKUP_DIR"

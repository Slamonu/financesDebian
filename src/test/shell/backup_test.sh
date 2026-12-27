#!/usr/bin/env bash
# Tests for deploy/backup.sh (#19), run by scripts/verify.sh as the "scripts" suite.
#
# Each test runs the real script in a fresh temporary folder that stands in for the USB stick, with fake pg_dump,
# pg_restore and free-space commands, so it needs no PostgreSQL, no stick and no root. Each test checks one
# behaviour; a test that expects a failure also checks the message, so it can't pass just because the script broke.
#
# Usage:  bash src/test/shell/backup_test.sh
set -uo pipefail

ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)
SCRIPT="$ROOT/deploy/backup.sh"
NOW="2026-12-12 03:17:02"          # a Saturday; the run's file is mywallet-20261212-031702.dump

passed=0
failures=()

# --- fixtures ----------------------------------------------------------------------------------------------------

setup() {
  T=$(mktemp -d)
  STICK="$T/stick"
  PRE="$T/opt-backups"
  mkdir -p "$STICK" "$PRE" "$T/bin"
  touch "$STICK/.my-wallet-backups"
  seed_copy monthly 20261206-031700   # the first Sunday of December, so an ordinary run is just a daily one

  # pg_dump: a "dump" that starts like a real custom-format one. FAKE_DUMP=fail fails halfway; =corrupt writes junk.
  cat >"$T/bin/pg_dump" <<'FAKE'
#!/usr/bin/env bash
case "${FAKE_DUMP:-ok}" in
  fail)    printf 'PGDMP partial'; exit 1 ;;
  corrupt) printf 'not a dump' ;;
  *)       printf 'PGDMP fake dump of %s\n' "${@: -1}" ;;
esac
FAKE
  # pg_restore --list <file>: succeeds only for files that look like a dump.
  cat >"$T/bin/pg_restore" <<'FAKE'
#!/usr/bin/env bash
[ "$1" = "--list" ] && [ "$(head -c 5 "$2")" = "PGDMP" ]
FAKE
  # free space in KB on the stick: FAKE_FREE_BASE_KB minus FAKE_FREE_PER_DUMP_KB for every daily dump on it.
  cat >"$T/bin/free-kb" <<'FAKE'
#!/usr/bin/env bash
n=$(find "$1/daily" -maxdepth 1 -name '*.dump' 2>/dev/null | wc -l)
echo $(( ${FAKE_FREE_BASE_KB:-104857600} - ${FAKE_FREE_PER_DUMP_KB:-0} * n ))
FAKE
  chmod +x "$T/bin/"*
}

teardown() { rm -rf "$T"; }

# Runs the script with test settings: [VAR=value ...] -- [script arguments ...]. VAR=value overrides a setting.
run_script() {
  local vars=()
  while [ $# -gt 0 ] && [ "$1" != "--" ]; do vars+=("$1"); shift; done
  [ $# -gt 0 ] && shift
  env BACKUP_CONFIG=/nonexistent \
      BACKUP_DIR="$STICK" \
      DEPLOY_BACKUPS_DIR="$PRE" \
      DB_NAME=mywallet \
      PG_DUMP_CMD="$T/bin/pg_dump" \
      PG_RESTORE_CMD="$T/bin/pg_restore" \
      FREE_KB_CMD="$T/bin/free-kb" \
      LOCK_FILE="$T/backup.lock" \
      BACKUP_DATE="$NOW" \
      "${vars[@]}" \
      bash "$SCRIPT" "$@" >>"$T/output.log" 2>&1
}

# The nightly backup, as the timer runs it.
run_backup() { run_script "$@" --; }

# The backup deploy.sh takes before a release: <tag> [VAR=value ...]
run_pre_deploy() {
  local tag=$1
  shift
  run_script "$@" -- --pre-deploy "$tag"
}

# A finished daily, weekly or monthly copy with its checksum, as an earlier run would have left it.
seed_copy() { # <folder> <timestamp YYYYMMDD-HHMMSS>
  mkdir -p "$STICK/$1"
  printf 'PGDMP old\n' >"$STICK/$1/mywallet-$2.dump"
  (cd "$STICK/$1" && sha256sum "mywallet-$2.dump" >"mywallet-$2.dump.sha256")
}

# A pre-deploy backup on the card, with a given modification time.
seed_pre_deploy() { # <file name> <date for touch -d>
  printf 'PGDMP pre-deploy\n' >"$PRE/$1"
  touch -d "$2" "$PRE/$1"
}

# A pre-deploy copy already on the stick, with a given modification time.
seed_stick_pre_deploy() { # <file name> <date for touch -d>
  mkdir -p "$STICK/pre-deploy"
  printf 'PGDMP old pre-deploy\n' >"$STICK/pre-deploy/$1"
  touch -d "$2" "$STICK/pre-deploy/$1"
}

dumps_in() { # <folder>: the .dump file names in it, one per line, sorted
  find "$STICK/$1" -maxdepth 1 -name '*.dump' -printf '%f\n' 2>/dev/null | sort
}

# --- tests -------------------------------------------------------------------------------------------------------

test_refuses_to_run_when_the_stick_marker_is_missing() {
  rm "$STICK/.my-wallet-backups"
  ! run_backup && grep -q 'is not the backup stick' "$T/output.log"
}

test_writes_nothing_when_the_stick_marker_is_missing() {
  rm "$STICK/.my-wallet-backups"
  run_backup
  [ "$(ls -A "$STICK")" = "monthly" ]
}

test_writes_the_daily_dump_named_after_the_run_time() {
  run_backup
  grep -q '^PGDMP fake dump of mywallet$' "$STICK/daily/mywallet-20261212-031702.dump"
}

test_writes_a_checksum_that_matches_the_daily_dump() {
  run_backup
  (cd "$STICK/daily" && sha256sum --check --status mywallet-20261212-031702.dump.sha256)
}

test_keeps_every_daily_copy_until_sunday() {
  for day in 07 08 09 10 11; do seed_copy daily "202612$day-031700"; done
  run_backup
  [ "$(dumps_in daily | wc -l)" -eq 6 ]
}

test_sunday_keeps_its_copy_as_the_weekly_one() {
  run_backup BACKUP_DATE="2026-12-13 03:17:00"
  [ "$(dumps_in weekly)" = "mywallet-20261213-031700.dump" ]
}

test_sunday_deletes_the_daily_copies() {
  for day in 07 08 09 10 11 12; do seed_copy daily "202612$day-031700"; done
  run_backup BACKUP_DATE="2026-12-13 03:17:00"
  [ -z "$(find "$STICK/daily" -type f)" ]
}

test_sunday_keeps_the_earlier_weekly_copies() {
  seed_copy weekly 20261213-031700
  run_backup BACKUP_DATE="2026-12-20 03:17:00"
  [ "$(dumps_in weekly)" = "$(printf '%s\n' mywallet-20261213-031700.dump mywallet-20261220-031700.dump)" ]
}

test_weekly_copy_keeps_a_checksum_that_matches() {
  run_backup BACKUP_DATE="2026-12-13 03:17:00"
  (cd "$STICK/weekly" && sha256sum --check --status mywallet-20261213-031700.dump.sha256)
}

test_monday_makes_the_weekly_copy_when_the_pi_was_off_on_sunday() {
  seed_copy daily 20261212-031700
  run_backup BACKUP_DATE="2026-12-14 09:00:00"
  [ "$(dumps_in weekly)" = "mywallet-20261214-090000.dump" ]
}

test_a_second_backup_on_sunday_is_a_daily_copy() {
  seed_copy weekly 20261213-031700
  run_backup BACKUP_DATE="2026-12-13 12:00:00"
  [ "$(dumps_in daily)" = "mywallet-20261213-120000.dump" ]
}

test_first_sunday_of_the_month_keeps_its_copy_as_the_monthly_one() {
  run_backup BACKUP_DATE="2027-01-03 03:17:00"
  [ "$(dumps_in monthly)" = "$(printf '%s\n' mywallet-20261206-031700.dump mywallet-20270103-031700.dump)" ]
}

test_first_sunday_of_the_month_deletes_the_weekly_copies() {
  for day in 13 20 27; do seed_copy weekly "202612$day-031700"; done
  run_backup BACKUP_DATE="2027-01-03 03:17:00"
  [ -z "$(find "$STICK/weekly" -type f)" ]
}

test_first_sunday_of_the_month_deletes_the_daily_copies() {
  seed_copy weekly 20261227-031700
  for day in 28 29 30 31; do seed_copy daily "202612$day-031700"; done
  run_backup BACKUP_DATE="2027-01-03 03:17:00"
  [ -z "$(find "$STICK/daily" -type f)" ]
}

test_days_before_the_first_sunday_stay_daily() {
  seed_copy weekly 20261227-031700
  run_backup BACKUP_DATE="2027-01-02 03:17:00"
  [ "$(dumps_in daily)" = "mywallet-20270102-031700.dump" ]
}

test_the_first_backup_ever_is_the_monthly_one() {
  rm -r "$STICK/monthly"
  run_backup
  [ "$(dumps_in monthly)" = "mywallet-20261212-031702.dump" ]
}

test_a_failed_first_sunday_backup_deletes_nothing() {
  seed_copy weekly 20261227-031700
  run_backup BACKUP_DATE="2027-01-03 03:17:00" FAKE_DUMP=fail
  [ "$(dumps_in weekly)" = "mywallet-20261227-031700.dump" ]
}

test_deletes_monthly_copies_13_months_old() {
  seed_copy monthly 20251102-031700
  run_backup
  [ "$(dumps_in monthly)" = "mywallet-20261206-031700.dump" ]
}

test_keeps_monthly_copies_12_months_old() {
  seed_copy monthly 20251207-031700
  run_backup
  [ "$(dumps_in monthly)" = "$(printf '%s\n' mywallet-20251207-031700.dump mywallet-20261206-031700.dump)" ]
}

test_copies_the_pre_deploy_backups_to_the_stick() {
  seed_pre_deploy mywallet-before-build-10-20261205-180600.dump "2026-12-05 18:06"
  seed_pre_deploy mywallet-before-build-11-20261206-115000.dump "2026-12-06 11:50"
  run_backup
  [ "$(dumps_in pre-deploy)" = "$(dumps_in ../opt-backups)" ]
}

test_keeps_only_the_newest_pre_deploy_copies_on_the_stick() {
  seed_pre_deploy mywallet-before-build-9-a.dump "2026-12-04 10:00"
  seed_pre_deploy mywallet-before-build-10-b.dump "2026-12-05 10:00"
  seed_pre_deploy mywallet-before-build-11-c.dump "2026-12-06 10:00"
  run_backup KEEP_PRE_DEPLOY=2
  [ "$(dumps_in pre-deploy)" = "$(printf '%s\n' mywallet-before-build-10-b.dump mywallet-before-build-11-c.dump)" ]
}

test_still_backs_up_when_there_are_no_pre_deploy_backups() {
  rmdir "$PRE"
  run_backup
}

test_fails_when_pg_dump_fails() {
  ! run_backup FAKE_DUMP=fail && grep -q 'pg_dump failed' "$T/output.log"
}

test_leaves_no_partial_file_when_pg_dump_fails() {
  run_backup FAKE_DUMP=fail
  [ -z "$(find "$STICK/daily" -type f)" ]
}

test_fails_when_the_dump_does_not_pass_pg_restore_list() {
  ! run_backup FAKE_DUMP=corrupt && grep -q 'does not pass pg_restore --list' "$T/output.log"
}

test_deletes_a_dump_that_does_not_pass_pg_restore_list() {
  run_backup FAKE_DUMP=corrupt
  [ -z "$(find "$STICK/daily" -type f)" ]
}

test_deletes_the_oldest_daily_copies_until_there_is_room() {
  # 6 copies: 1000 - 6*100 = 400 MB free, 600 MB needed -> the two oldest go (600 MB free), then the new dump.
  for day in 07 08 09 10 11; do seed_copy daily "202612$day-031700"; done
  seed_copy daily 20261211-120000
  run_backup MIN_FREE_MB=600 FAKE_FREE_BASE_KB=$((1000 * 1024)) FAKE_FREE_PER_DUMP_KB=$((100 * 1024))
  [ "$(dumps_in daily)" = "$(printf '%s\n' mywallet-20261209-031700.dump mywallet-20261210-031700.dump \
      mywallet-20261211-031700.dump mywallet-20261211-120000.dump mywallet-20261212-031702.dump)" ]
}

test_fails_without_a_new_dump_when_even_pruning_leaves_too_little_room() {
  # 300 MB minus 100 MB per copy can never reach 600 MB; the newest old copy must survive.
  for day in 07 08 09; do seed_copy daily "202612$day-031700"; done
  run_backup MIN_FREE_MB=600 FAKE_FREE_BASE_KB=$((300 * 1024)) FAKE_FREE_PER_DUMP_KB=$((100 * 1024))
  [ "$(dumps_in daily)" = "mywallet-20261209-031700.dump" ]
}

# --- pre-deploy mode (deploy.sh, before a release starts) ----------------------------------------------------------

test_pre_deploy_writes_a_dump_named_after_the_release_into_pre_deploy() {
  run_pre_deploy build-12
  grep -q '^PGDMP fake dump of mywallet$' "$STICK/pre-deploy/mywallet-before-build-12-20261212-031702.dump"
}

test_pre_deploy_writes_a_checksum_that_matches_the_dump() {
  run_pre_deploy build-12
  (cd "$STICK/pre-deploy" && sha256sum --check --status mywallet-before-build-12-20261212-031702.dump.sha256)
}

test_pre_deploy_makes_no_daily_copy() {
  run_pre_deploy build-12
  [ -z "$(dumps_in daily)" ]
}

test_pre_deploy_keeps_only_the_newest_pre_deploy_copies() {
  seed_stick_pre_deploy mywallet-before-build-10-20261204-100000.dump "2026-12-04 10:00"
  seed_stick_pre_deploy mywallet-before-build-11-20261205-100000.dump "2026-12-05 10:00"
  run_pre_deploy build-12 KEEP_PRE_DEPLOY=2
  [ "$(dumps_in pre-deploy)" = "$(printf '%s\n' mywallet-before-build-11-20261205-100000.dump \
      mywallet-before-build-12-20261212-031702.dump)" ]
}

test_pre_deploy_refuses_to_run_when_the_stick_marker_is_missing() {
  # deploy.sh relies on this failure to fall back to the microSD card.
  rm "$STICK/.my-wallet-backups"
  ! run_pre_deploy build-12 && grep -q 'is not the backup stick' "$T/output.log"
}

test_pre_deploy_fails_when_pg_dump_fails() {
  ! run_pre_deploy build-12 FAKE_DUMP=fail && grep -q 'pg_dump failed' "$T/output.log"
}

test_pre_deploy_rejects_a_release_tag_that_is_not_a_plain_name() {
  ! run_pre_deploy ../build-12 && grep -q 'invalid release tag' "$T/output.log"
}

test_pre_deploy_waits_for_a_running_backup_instead_of_skipping() {
  # Skipping would let a release start without its backup. Needs flock (the Pi and CI have it; Git Bash does not).
  command -v flock >/dev/null 2>&1 || return 0
  (exec 9>"$T/backup.lock"; flock 9; sleep 2) &
  sleep 0.5
  run_pre_deploy build-12 && [ -f "$STICK/pre-deploy/mywallet-before-build-12-20261212-031702.dump" ]
}

# --- runner ------------------------------------------------------------------------------------------------------

if [ ! -f "$SCRIPT" ]; then
  echo "deploy/backup.sh does not exist yet"
fi

for test in $(declare -F | awk '{print $3}' | grep '^test_'); do
  setup
  if ( "$test" ) >>"$T/test.log" 2>&1; then
    passed=$((passed + 1))
    printf '  ok    %s\n' "$test"
  else
    failures+=("$test")
    printf '  FAIL  %s\n' "$test"
    sed 's/^/        /' "$T/output.log" 2>/dev/null | tail -n 15
  fi
  teardown
done

printf '\n%d passed, %d failed\n' "$passed" "${#failures[@]}"
[ "${#failures[@]}" -eq 0 ]

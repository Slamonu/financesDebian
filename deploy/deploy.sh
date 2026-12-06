#!/usr/bin/env bash
# FinancesDebian pull-based deploy.
#
# Runs on the Raspberry Pi (as root, from my-wallet-deploy.timer).
# 1. Asks GitHub for the latest release.
# 2. If it's newer than what's installed: downloads the JAR, verifies its SHA-256,
#    backs up the database (to the USB stick through my-wallet-backup, or to the microSD card if the stick is
#    missing), switches to the new JAR and restarts the service.
# 3. Health-checks the app; if it doesn't come up, switches back to the previous JAR.
#
# Settings live in /etc/my-wallet/deploy.env (see deploy.env.example).
set -euo pipefail

CONFIG=/etc/my-wallet/deploy.env
if [[ -r $CONFIG ]]; then
  # shellcheck source=/dev/null
  source "$CONFIG"
fi

: "${GITHUB_REPO:?Set GITHUB_REPO=owner/name in $CONFIG}"
GITHUB_TOKEN="${GITHUB_TOKEN:-}"
APP_DIR="${APP_DIR:-/opt/my-wallet}"
SERVICE="${SERVICE:-my-wallet}"
APP_GROUP="${APP_GROUP:-mywallet}"
DB_NAME="${DB_NAME:-mywallet}"
HEALTH_URL="${HEALTH_URL:-http://127.0.0.1:8080/actuator/health}"
HEALTH_TIMEOUT="${HEALTH_TIMEOUT:-180}"
KEEP_RELEASES="${KEEP_RELEASES:-5}"
KEEP_BACKUPS="${KEEP_BACKUPS:-10}"
BACKUP_CMD="${BACKUP_CMD:-/usr/local/bin/my-wallet-backup}"
ASSET_NAME="my-wallet.jar"

RELEASES="$APP_DIR/releases"
BACKUPS="$APP_DIR/backups"
CURRENT_LINK="$APP_DIR/current.jar"
CURRENT_TAG_FILE="$APP_DIR/current.tag"

log() { echo "[deploy] $*"; }
die() { echo "[deploy] ERROR: $*" >&2; exit 1; }

# Only one deploy at a time.
exec 9>/run/my-wallet-deploy.lock
flock -n 9 || { log "another deploy is running, skipping"; exit 0; }

github_api() {
  local args=(-fsSL --max-time 30 -H "Accept: application/vnd.github+json")
  [[ -n $GITHUB_TOKEN ]] && args+=(-H "Authorization: Bearer $GITHUB_TOKEN")
  curl "${args[@]}" "$1"
}

download_asset() { # <asset API url> <destination>
  local args=(-fsSL --max-time 300 -H "Accept: application/octet-stream")
  [[ -n $GITHUB_TOKEN ]] && args+=(-H "Authorization: Bearer $GITHUB_TOKEN")
  curl "${args[@]}" -o "$2" "$1"
}

switch_to() { # <jar path>
  ln -sfn "$1" "$CURRENT_LINK.new"
  mv -Tf "$CURRENT_LINK.new" "$CURRENT_LINK"
}

wait_healthy() {
  local deadline=$((SECONDS + HEALTH_TIMEOUT))
  while (( SECONDS < deadline )); do
    if curl -fsS --max-time 5 "$HEALTH_URL" >/dev/null 2>&1; then
      return 0
    fi
    sleep 5
  done
  return 1
}

# --- 1. What's the latest release? -----------------------------------------
release_json=$(github_api "https://api.github.com/repos/$GITHUB_REPO/releases/latest") \
  || die "could not read the latest release of $GITHUB_REPO (no releases yet, wrong name, or private repo without token?)"

tag=$(jq -r '.tag_name // empty' <<<"$release_json")
[[ $tag =~ ^[A-Za-z0-9._-]+$ ]] || die "unexpected release tag '$tag'"

current_tag=$(cat "$CURRENT_TAG_FILE" 2>/dev/null || true)
failed_tag=$(cat "$APP_DIR/failed.tag" 2>/dev/null || true)
if [[ $tag == "$current_tag" || $tag == "$failed_tag" ]]; then
  exit 0   # up to date, or this release already failed; stay quiet so the journal isn't flooded
fi
log "new release $tag (installed: ${current_tag:-none})"

jar_url=$(jq -r --arg n "$ASSET_NAME" '.assets[] | select(.name == $n) | .url' <<<"$release_json")
sum_url=$(jq -r --arg n "$ASSET_NAME.sha256" '.assets[] | select(.name == $n) | .url' <<<"$release_json")
[[ -n $jar_url && -n $sum_url ]] || die "release $tag is missing $ASSET_NAME or its .sha256"

# --- 2. Download and verify ---------------------------------------------------
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
download_asset "$jar_url" "$tmp/$ASSET_NAME"
download_asset "$sum_url" "$tmp/$ASSET_NAME.sha256"
(cd "$tmp" && sha256sum --check --status "$ASSET_NAME.sha256") || die "checksum mismatch for $tag"

new_dir="$RELEASES/$tag"
mkdir -p "$new_dir"
install -o root -g "$APP_GROUP" -m 0640 "$tmp/$ASSET_NAME" "$new_dir/$ASSET_NAME"

# --- 3. Back up the database (Flyway may migrate it on startup) ---------------
# Straight to the USB stick (docs/backup-and-restore.md), so the microSD card isn't worn by a full dump per
# release. Only if that fails (stick missing, my-wallet-backup not installed) does the dump go to the card.
if [[ -x $BACKUP_CMD ]] && "$BACKUP_CMD" --pre-deploy "$tag"; then
  backup="the USB stick (pre-deploy/$DB_NAME-before-$tag-*.dump)"
else
  log "WARNING: could not back up to the USB stick; backing up to the microSD card instead"
  mkdir -p "$BACKUPS"
  chmod 0700 "$BACKUPS"
  backup="$BACKUPS/$DB_NAME-before-$tag-$(date +%Y%m%d-%H%M%S).dump"
  if runuser -u postgres -- pg_dump -Fc "$DB_NAME" >"$backup"; then
    chmod 0600 "$backup"
    log "database backed up to $backup"
  else
    rm -f "$backup"
    die "database backup failed; not deploying $tag"
  fi
  # Keep only the newest backups on the card.
  find "$BACKUPS" -maxdepth 1 -name '*.dump' -printf '%T@ %p\n' | sort -rn \
    | tail -n +"$((KEEP_BACKUPS + 1))" | cut -d' ' -f2- | xargs -r rm -f --
fi

# --- 4. Switch and restart -----------------------------------------------------
previous_jar=$(readlink -f "$CURRENT_LINK" 2>/dev/null || true)
switch_to "$new_dir/$ASSET_NAME"
systemctl restart "$SERVICE"

if wait_healthy; then
  echo "$tag" >"$CURRENT_TAG_FILE"
  log "deployed $tag successfully"
else
  log "$tag did not become healthy within ${HEALTH_TIMEOUT}s"
  if [[ -n $previous_jar && -f $previous_jar ]]; then
    switch_to "$previous_jar"
    systemctl restart "$SERVICE"
    log "rolled back to $previous_jar"
    log "NOTE: database migrations are not rolled back automatically; backup is $backup"
    rm -rf -- "$new_dir"
  fi
  # Remember the failed tag so the timer doesn't retry it every few minutes.
  # Push a fix to main to produce a new release, or delete failed.tag to retry this one.
  echo "$tag" >"$APP_DIR/failed.tag"
  die "deploy of $tag failed (check: journalctl -u $SERVICE -n 200)"
fi

# --- 5. Keep only the newest releases -------------------------------------------
current_target=$(readlink -f "$CURRENT_LINK")
find "$RELEASES" -mindepth 1 -maxdepth 1 -type d -printf '%T@ %p\n' | sort -rn \
  | tail -n +"$((KEEP_RELEASES + 1))" | cut -d' ' -f2- \
  | while read -r dir; do
      [[ $current_target == "$dir"/* ]] || rm -rf -- "$dir"
    done

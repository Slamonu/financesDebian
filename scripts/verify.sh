#!/usr/bin/env bash
# Runs every test suite that decides whether a commit is deployable.
# The pre-push hook (.githooks/pre-push) and CI (.github/workflows/ci.yml) both run this script,
# so "green" means the same thing on your machine and on GitHub.
#
#   1. Build the app once (compile + package, tests skipped).
#   2. Run the suites in parallel:
#        backend   ./mvnw verify: unit + integration tests, JaCoCo report
#        browser   Playwright page tests against the built JAR on a spare port (API mocked)
#        scripts   bash tests for the Raspberry Pi scripts in deploy/ (fake pg_dump, temporary folders)
#   3. Fail if any suite failed, printing the end of its log.
#
# Usage:  bash scripts/verify.sh         (from anywhere inside the repo)
# Env:    VERIFY_PORT   port for the app the browser tests use (default 18080)
# Logs:   target/verify/<suite>.log
set -uo pipefail

ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
cd "$ROOT"
OUT="$ROOT/target/verify"
PORT="${VERIFY_PORT:-18080}"
E2E_DIR="$ROOT/src/test/e2e"
MVN=(./mvnw -B --no-transfer-progress)

say()  { printf '\n\033[1m%s\033[0m\n' "$*"; }
ok()   { printf '  \033[32m✓\033[0m %s\n' "$*"; }
bad()  { printf '  \033[31m✗\033[0m %s\n' "$*"; }

rm -rf "$OUT"
mkdir -p "$OUT"
started=$SECONDS

if ! docker info >/dev/null 2>&1; then
  echo "Note: Docker isn't running, so the PostgreSQL/Flyway Testcontainers test will be skipped here (CI still runs it)."
fi

# --- 1. Build once ------------------------------------------------------------------------------
say "Building the app"
rm -f target/*.jar target/*.jar.original   # JARs from older versions would make the next step ambiguous
if ! "${MVN[@]}" -q -DskipTests package >"$OUT/build.log" 2>&1; then
  bad "build failed"
  tail -n 60 "$OUT/build.log"
  exit 1
fi
shopt -s nullglob
jars=(target/*.jar)
if [ "${#jars[@]}" -ne 1 ]; then
  bad "expected exactly one JAR in target/, found: ${jars[*]:-none}"
  exit 1
fi
cp "${jars[0]}" "$OUT/app.jar"   # the browser suite runs this copy, so the backend suite can rebuild target/ freely
ok "built in $((SECONDS - started))s"

# --- 2. Suites ---------------------------------------------------------------------------------
run_backend() {
  "${MVN[@]}" verify
}

run_browser() {
  cd "$E2E_DIR" || return 1
  [ -d node_modules ] || npm ci || return 1
  npx playwright install chromium || return 1

  java -jar "$OUT/app.jar" --server.port="$PORT" --server.address=127.0.0.1 >"$OUT/browser-app.log" 2>&1 &
  APP_PID=$!
  trap 'kill "${APP_PID:-}" 2>/dev/null' EXIT   # stop the app however this suite ends

  local health="http://127.0.0.1:$PORT/actuator/health"
  for _ in $(seq 1 180); do
    curl -fsS "$health" >/dev/null 2>&1 && break
    if ! kill -0 "$APP_PID" 2>/dev/null; then
      echo "The app exited before it was ready; see target/verify/browser-app.log"
      return 1
    fi
    sleep 1
  done
  curl -fsS "$health" >/dev/null 2>&1 || { echo "The app wasn't ready after 180s"; return 1; }

  E2E_BASE_URL="http://127.0.0.1:$PORT" npx playwright test --reporter=line
}

run_scripts() {
  bash "$ROOT/src/test/shell/backup_test.sh"
}

names=(backend browser scripts)
pids=()
say "Running ${#names[@]} suites in parallel: ${names[*]}"
for name in "${names[@]}"; do
  (
    begin=$SECONDS
    "run_$name"
    status=$?
    echo "$((SECONDS - begin))" >"$OUT/$name.seconds"
    exit "$status"
  ) >"$OUT/$name.log" 2>&1 &
  pids+=("$!")
done

failed=()
for i in "${!names[@]}"; do
  name=${names[$i]}
  if wait "${pids[$i]}"; then
    ok "$name passed in $(cat "$OUT/$name.seconds" 2>/dev/null || echo '?')s"
  else
    bad "$name failed after $(cat "$OUT/$name.seconds" 2>/dev/null || echo '?')s  (log: target/verify/$name.log)"
    failed+=("$name")
  fi
done

# --- 3. Result ---------------------------------------------------------------------------------
for name in "${failed[@]}"; do
  say "Last lines of $name.log"
  tail -n 60 "$OUT/$name.log"
done

if [ "${#failed[@]}" -gt 0 ]; then
  say "NOT deployable: ${failed[*]} failed (total $((SECONDS - started))s)"
  exit 1
fi
say "All suites passed in $((SECONDS - started))s"

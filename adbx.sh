#!/usr/bin/env bash
# Retry wrapper for flaky USB adb connections.
# Usage: SERIAL=<device> ./adbx.sh <shell command...>
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
export PATH="$PATH:$SDK/platform-tools"
SERIAL="${SERIAL:-$(adb devices | awk 'NR>1 && $2=="device" {print $1; exit}')}"

have_device() {
  [ -n "$SERIAL" ] && adb devices 2>/dev/null | grep -qE "^${SERIAL}[[:space:]]+device$"
}

revive() {
  adb reconnect offline >/dev/null 2>&1
  for _ in 1 2 3; do
    have_device && return 0
    sleep 1
  done
  adb kill-server >/dev/null 2>&1
  sleep 1
  adb start-server >/dev/null 2>&1
  for _ in 1 2 3 4 5 6; do
    have_device && return 0
    sleep 1
  done
  return 1
}

run() {
  local attempt out rc
  for attempt in 1 2 3 4; do
    have_device || revive || { sleep 2; continue; }
    out=$(adb -s "$SERIAL" shell "$@" 2>&1); rc=$?
    if [ $rc -eq 0 ] && ! printf '%s' "$out" | grep -q 'device .* not found\|no devices/emulators'; then
      printf '%s\n' "$out"
      return 0
    fi
    sleep 2
  done
  echo "FAILED after retries: $*" >&2
  return 1
}

run "$@"

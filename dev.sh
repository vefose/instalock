#!/usr/bin/env bash
# Build, install, and inspect Instalock on a connected Android device.
#
#   ./dev.sh build     assemble debug APK, install, grant perms, restart service
#   ./dev.sh release   assemble R8-minified release APK, install, restart service
#   ./dev.sh test      run JVM unit tests
#   ./dev.sh state     show overlay, service, audio, and foreground status
#   ./dev.sh log       tail Instalock logs
#   ./dev.sh learn on|off
set -uo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
export PATH="$PATH:$SDK/platform-tools:$HOME/.local/bin"
if [ -z "${JAVA_HOME:-}" ] && [ -d "$HOME/.jdks" ]; then
  JAVA_HOME="$(find "$HOME/.jdks" -maxdepth 1 -mindepth 1 -type d | sort | tail -1)"
  export JAVA_HOME
fi
GRADLE="${GRADLE:-$(command -v gradle || echo gradle)}"
PKG=com.instalock
SVC="$PKG/com.instalock.InstalockService"
APK="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
REL="$ROOT/app/build/outputs/apk/release/app-release.apk"

pick_dev() {
  if [ -n "${IGDEV:-}" ]; then
    echo "$IGDEV"
    return
  fi
  adb devices | awk 'NR>1 && $2=="device" {print $1; exit}'
}

DEV="$(pick_dev)"
a() {
  if [ -n "$DEV" ]; then adb -s "$DEV" "$@"; else adb "$@"; fi
}

other_services() {
  local cur
  cur=$(a shell settings get secure enabled_accessibility_services 2>/dev/null | tr -d '\r')
  [ "$cur" = "null" ] && cur=""
  printf '%s' "$cur" | tr ':' '\n' | grep -v "^${PKG}/" | grep -v '^$' | paste -sd: -
}

restart_service() {
  local others
  others=$(other_services)
  a shell settings put secure enabled_accessibility_services "$others"
  sleep 2
  a shell am force-stop "$PKG"
  sleep 1
  if [ -n "$others" ]; then
    a shell settings put secure enabled_accessibility_services "${others}:${SVC}"
  else
    a shell settings put secure enabled_accessibility_services "$SVC"
  fi
  a shell settings put secure accessibility_enabled 1
  sleep 3
}

install_apk() {
  local apk_path="$1"
  a install -r "$apk_path" | tail -2 || exit 1
  a shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1 || true
  a shell dumpsys deviceidle whitelist +"$PKG" >/dev/null 2>&1 || true
  a shell dpm set-active-admin "$PKG/.InstalockAdminReceiver" >/dev/null 2>&1 || true
  restart_service
  echo "device:  ${DEV:-default}"
  echo "apk:     $(ls -lh "$apk_path" | awk '{print $5}')"
  echo "service: $(a shell dumpsys accessibility | grep -o 'id=com.instalock[^,]*' | head -1)"
}

case "${1:-build}" in
  build)
    ( cd "$ROOT" && "$GRADLE" --no-daemon :app:assembleDebug ) | tail -8 || exit 1
    install_apk "$APK"
    ;;
  release)
    ( cd "$ROOT" && "$GRADLE" --no-daemon :app:assembleRelease ) | tail -8 || exit 1
    install_apk "$REL"
    ;;
  test)
    ( cd "$ROOT" && "$GRADLE" --no-daemon :app:testDebugUnitTest )
    ;;
  restart) restart_service ;;
  learn)
    v="${2:-on}"; [ "$v" = "on" ] && v=true || v=false
    a shell "run-as $PKG sh -c 'mkdir -p /data/data/$PKG/shared_prefs && cat > /data/data/$PKG/shared_prefs/instalock.xml'" <<EOF
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <boolean name="allow_shared_comments" value="true" />
    <boolean name="mute_blocked" value="true" />
    <boolean name="learn_mode" value="$v" />
</map>
EOF
    restart_service
    echo "learn_mode=$v"
    ;;
  log)     a logcat -s InstalockLearn:I Instalock:I ;;
  capture)
    secs="${2:-60}"
    a logcat -c
    echo "Recording ${secs}s..."
    timeout "$secs" a logcat -s InstalockLearn:I Instalock:I \
      | grep -E 'surface=|ids:|scroll |bounced|blocked'
    ;;
  surfaces) a logcat -d -s InstalockLearn:I Instalock:I | grep -E 'surface=|bounced|scroll |blocked' ;;
  ig)      a shell monkey -p com.instagram.android -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; echo launched ;;
  state)
    echo "device:          ${DEV:-default}"
    echo "overlay windows: $(a shell dumpsys window windows | grep -ci instalock)"
    echo "service bound:   $(a shell dumpsys accessibility | grep -c 'id=com.instalock')"
    echo "audio held:      $(a shell dumpsys audio | grep -c -- '-- pack: com.instalock .*-- gain:')"
    echo "foreground:      $(a shell dumpsys activity activities | grep -m1 topResumedActivity | sed 's/.*u0 //;s/ t[0-9]*}.*//')"
    ;;
  clear) a logcat -c ;;
  *) echo "unknown command: $1"; exit 2 ;;
esac

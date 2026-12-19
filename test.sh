#!/usr/bin/env bash
# End-to-end checks against a connected 1080x2340 Android device over adb.
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
export PATH="$PATH:$SDK/platform-tools"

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

OUR_Y=2230; OUR_HOME=178; OUR_DM=419; OUR_SEARCH=660; OUR_PROFILE=901
SCREEN_BOT=2340
pass=0; fail=0

window_spans() {
  a shell dumpsys window | grep -oE 'com\.instalock, frame=\[Rect\([0-9]+, [0-9]+ - [0-9]+, [0-9]+\)\]' \
    | sed -E 's/.*Rect\([0-9]+, ([0-9]+) - [0-9]+, ([0-9]+)\).*/\1,\2/' | sort -u
}

has_pill() {
  window_spans | awk -F, '$1 >= 2050 && $2 == 2340 && ($2 - $1) <= 280 { found=1 } END { print found ? "yes" : "no" }'
}

pill_top() {
  window_spans | awk -F, '$1 >= 2050 && $2 == 2340 && ($2 - $1) <= 280 { print $1; exit }'
}

has_cover() {
  window_spans | awk -F, '($2 - $1) > 300 { found=1 } END { print found ? "yes" : "no" }'
}

cover_top() {
  window_spans | awk -F, '($2 - $1) > 300 { print $1; exit }'
}

cover_bot() {
  window_spans | awk -F, '($2 - $1) > 300 { print $2; exit }'
}

audio_held() {
  if a shell dumpsys audio | grep -q -- '-- pack: com.instalock .*-- gain:'
  then echo yes; else echo no; fi
}

music_muted() {
  if a shell dumpsys audio | awk '/^- STREAM_MUSIC:/{f=1} f && /Muted: true/{print "yes"; exit} f && /^- STREAM_/{if (!/STREAM_MUSIC/) exit}' | grep -q yes
  then echo yes; else echo no; fi
}

foreground() { a shell dumpsys activity activities | grep -m1 topResumedActivity; }

ensure_ig() {
  for _ in 1 2 3; do
    case "$(foreground)" in *com.instagram.android*) return 0 ;; esac
    a shell input keyevent KEYCODE_HOME; sleep 1
    a shell monkey -p com.instagram.android -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
    sleep 4
  done
  echo "  SKIP  Instagram did not stay in foreground"
  return 1
}

check() {
  if [ "$2" = "$3" ]; then echo "  PASS  $1"; pass=$((pass+1))
  else echo "  FAIL  $1 (expected '$2', got '$3')"; fail=$((fail+1)); fi
}

expect_audio() {
  for _ in 1 2 3 4 5 6 7 8; do [ "$(audio_held)" = "$1" ] && break; sleep 0.5; done
  check "$2" "$1" "$(audio_held)"
}

expect_muted() {
  for _ in 1 2 3 4 5 6 7 8; do [ "$(music_muted)" = "$1" ] && break; sleep 0.5; done
  check "$2" "$1" "$(music_muted)"
}

expect_cover() {
  for _ in 1 2 3 4 5 6 7 8; do [ "$(has_cover)" = "$1" ] && break; sleep 0.5; done
  check "$2" "$1" "$(has_cover)"
}

expect_pill() {
  for _ in 1 2 3 4 5 6 7 8; do [ "$(has_pill)" = "$1" ] && break; sleep 0.5; done
  check "$2" "$1" "$(has_pill)"
}

echo "=== Instalock e2e (device=${DEV:-default}) ==="
a shell input keyevent KEYCODE_HOME; sleep 2
ensure_ig || exit 1

echo "[1] home feed: cover above fixed pill, stories visible, audio muted"
a shell input tap $OUR_HOME $OUR_Y; sleep 1.5
a shell input tap $OUR_HOME $OUR_Y; sleep 1.5
expect_cover yes "Home feed covered"
expect_pill yes "Bottom pill visible"
PTOP=$(pill_top); CTOP=$(cover_top); CBOT=$(cover_bot)
if [ -n "$PTOP" ] && [ -n "$CBOT" ] && [ "$CBOT" -eq "$PTOP" ]; then
  echo "  PASS  cover flush with pill (cover=$CTOP..$CBOT, pill=$PTOP..$SCREEN_BOT)"; pass=$((pass+1))
else
  echo "  FAIL  cover/pill seam mismatch: cover=$CTOP..$CBOT pill=$PTOP..$SCREEN_BOT"; fail=$((fail+1))
fi
if [ -n "$CTOP" ] && [ "$CTOP" -gt 400 ]; then
  echo "  PASS  stories rail visible (top=$CTOP)"; pass=$((pass+1))
else
  echo "  FAIL  stories rail covered (top='$CTOP')"; fail=$((fail+1))
fi
expect_audio yes "audio focus held on home feed"
expect_muted yes "STREAM_MUSIC muted on home feed"

echo "[1b] vertical scroll on Home snaps back to top; horizontal stories scroll stays open"
a shell input swipe 900 420 200 420 250; sleep 0.8
a shell input swipe 200 420 900 420 250; sleep 0.8
HTOP=$(cover_top)
if [ -n "$HTOP" ] && [ "$HTOP" -gt 400 ]; then
  echo "  PASS  horizontal stories swipe keeps stories rail visible (top=$HTOP)"; pass=$((pass+1))
else
  echo "  FAIL  horizontal swipe broke stories rail (top='$HTOP')"; fail=$((fail+1))
fi
a shell input swipe 540 550 540 120 120; sleep 1.5
VTOP=$(cover_top)
if [ -n "$VTOP" ] && [ "$VTOP" -gt 400 ]; then
  echo "  PASS  fast vertical swipe on Home snapped back to top (top=$VTOP)"; pass=$((pass+1))
else
  echo "  FAIL  fast vertical swipe left stories rail covered (top='$VTOP')"; fail=$((fail+1))
fi
a shell input swipe 540 550 540 120 600; sleep 1.5
SVTOP=$(cover_top)
if [ -n "$SVTOP" ] && [ "$SVTOP" -gt 400 ]; then
  echo "  PASS  slow vertical drag on Home snapped back to top (top=$SVTOP)"; pass=$((pass+1))
else
  echo "  FAIL  slow vertical drag left stories rail covered (top='$SVTOP')"; fail=$((fail+1))
fi

echo "[1c] Instagram logo tap keeps cover + pill intact, dismisses menu, blocks scroll"
a shell input tap 540 168; sleep 0.25
expect_cover yes "cover stays up immediately after tapping Instagram logo"
expect_pill yes "pill stays up immediately after tapping Instagram logo"
expect_audio yes "audio focus stays held after tapping Instagram logo"
sleep 0.7
POP=$(a shell dumpsys window windows | grep -c 'PopupWindow' || true)
check "logo dropdown dismissed" "0" "$POP"
a shell input swipe 540 550 540 120 120; sleep 1.2
LTOP=$(cover_top)
if [ -n "$LTOP" ] && [ "$LTOP" -gt 400 ]; then
  echo "  PASS  stories rail visible and scroll blocked after logo tap (top=$LTOP)"; pass=$((pass+1))
else
  echo "  FAIL  logo tap broke Home cover (top='$LTOP')"; fail=$((fail+1))
fi

echo "[2] Messages tab via custom pill"
a shell input tap $OUR_DM $OUR_Y; sleep 2
expect_cover no "cover hidden in Messages"
expect_pill yes "pill visible in Messages"
DM_PTOP=$(pill_top)
check "pill Y unchanged ($DM_PTOP == $PTOP)" "$PTOP" "$DM_PTOP"
expect_audio no "audio focus released in Messages"
expect_muted no "STREAM_MUSIC unmuted in Messages"

echo "[3] Profile tab via custom pill"
a shell input tap $OUR_PROFILE $OUR_Y; sleep 2
expect_cover no "cover hidden on Profile"
expect_pill yes "pill visible on Profile"
PR_PTOP=$(pill_top)
check "pill Y unchanged ($PR_PTOP == $PTOP)" "$PTOP" "$PR_PTOP"
expect_audio no "audio focus released on Profile"

echo "[4] Search tab via custom pill"
a shell input tap $OUR_SEARCH $OUR_Y; sleep 2.5
expect_cover no "Search screen uncovered"
expect_pill no "pill hidden during Search"
expect_audio no "audio focus released during Search"
a shell input keyevent KEYCODE_BACK; sleep 1
a shell input keyevent KEYCODE_BACK; sleep 2
expect_cover yes "Explore grid covered after leaving Search"
expect_pill yes "pill visible on Explore"
ETOP=$(cover_top); EBOT=$(cover_bot); EPTOP=$(pill_top)
if [ -n "$ETOP" ] && [ "$ETOP" -gt 120 ] && [ "$ETOP" -lt 400 ]; then
  echo "  PASS  Explore search bar visible (top=$ETOP)"; pass=$((pass+1))
else
  echo "  FAIL  Explore top='$ETOP'"; fail=$((fail+1))
fi
check "Explore cover flush with pill ($EBOT == $EPTOP)" "$EPTOP" "$EBOT"
a shell input tap $OUR_HOME $OUR_Y; sleep 2
expect_cover yes "returned to covered Home feed"

echo "[5] TamperGuard blocks App Info"
a logcat -c
a shell am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:com.instalock >/dev/null 2>&1
sleep 2.5
if [ "$(a logcat -d | grep -c 'bounced (tamper lock)')" -gt 0 ]; then
  echo "  PASS  App Info bounced"; pass=$((pass+1))
else
  echo "  FAIL  App Info not bounced"; fail=$((fail+1))
fi

echo "[6] cold start covered during launch"
a shell am force-stop com.instagram.android; sleep 2
a shell input keyevent KEYCODE_HOME; sleep 2
SAMPLES=$(a shell 'monkey -p com.instagram.android -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
  for i in $(seq 1 20); do printf "%s" $(dumpsys window | grep -c "com.instalock, frame" | head -c1); sleep 0.1; done')
FIRST=$(printf '%s' "$SAMPLES" | grep -bo '[1-9]' | head -1 | cut -d: -f1)
if [ -n "$FIRST" ]; then
  echo "  PASS  covered $FIRST samples into launch (of 20)"; pass=$((pass+1))
else
  echo "  FAIL  not covered during launch: '$SAMPLES'"; fail=$((fail+1))
fi
sleep 3
expect_cover yes "still covered after load"

echo "[7] Chrome web instagram.com blocking"
a shell am start -a android.intent.action.VIEW -d "https://www.instagram.com/reels/" com.android.chrome >/dev/null 2>&1
sleep 4
expect_cover yes "web instagram.com/reels covered"
expect_audio yes "audio focus held on web Reels"
a shell am start -a android.intent.action.VIEW -d "https://www.instagram.com/direct/inbox/" com.android.chrome >/dev/null 2>&1
sleep 3
expect_cover no "web instagram.com/direct allowed"
expect_audio no "audio focus released on web Direct"

echo "[8] teardown on leaving Instagram"
ensure_ig && {
  expect_cover yes "feed covered before leaving"
  a shell input keyevent KEYCODE_HOME; sleep 2
  expect_cover no "cover removed on home screen"
  expect_pill no "pill removed on home screen"
  expect_audio no "audio focus released"
  expect_muted no "STREAM_MUSIC unmuted"
}

echo
echo "=== $pass passed, $fail failed ==="
[ "$fail" -eq 0 ]

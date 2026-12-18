#!/usr/bin/env bash
# The fix on the two entries that matter: «أبب» must draw its four bayts, «مرض» keeps its card.
set -u
PKG=com.temzit.maajim
SHOT=/tmp/shots; mkdir -p $SHOT
shot() { adb exec-out screencap -p > $SHOT/$1.png 2>/dev/null; echo "   shot $1"; }

adb install -r app.apk || exit 1
adb logcat -c
adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 22

open_hw() {
  local hw="$1" tag="$2" b64
  b64=$(printf '%s' "$hw" | base64 -w0)
  adb shell am force-stop $PKG; sleep 2
  adb shell am start -n $PKG/.MainActivity --es tab SEARCH --es qb64 "$b64" >/dev/null; sleep 9
  adb shell input tap 540 1150
  sleep 7
  shot "$tag-0"
  for k in 1 2 3 4 5; do
    adb shell input swipe 540 1400 540 800 400; sleep 2
    shot "$tag-$k"
  done
}

open_hw أبب abb
open_hw مرض marad
echo "== Citations (should be empty)"
adb logcat -d -s Citations | head -10
echo DONE

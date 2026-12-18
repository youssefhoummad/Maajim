#!/usr/bin/env bash
# 0.1.36 proofs: a printed bare half that is exactly a marked half now draws, in 283 «قوا» and in
# 2591 «آ»; marked bayts on the same pages unchanged; a prose line near one stays prose.
set -u
PKG=com.temzit.maajim
SHOT=/tmp/shots; mkdir -p $SHOT
shot() { adb exec-out screencap -p > $SHOT/$1.png 2>/dev/null; echo "   shot $1"; }

adb install -r app.apk || exit 1
adb logcat -c
adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 20

open_hw() {
  local hw="$1" tag="$2" n="$3" b64
  b64=$(printf '%s' "$hw" | base64 -w0)
  adb shell am force-stop $PKG; sleep 2
  adb shell am start -n $PKG/.MainActivity --es tab SEARCH --es qb64 "$b64" >/dev/null; sleep 8
  adb shell input tap 540 1150
  sleep 6
  shot "$tag-0"
  local k=1
  while [ "$k" -le "$n" ]; do
    adb shell input swipe 540 1400 540 850 400; sleep 1.5
    shot "$tag-$k"
    k=$((k+1))
  done
}

open_hw قوا qwa 9
open_hw آ ayn 13
open_hw مرض marad 6
echo "== Citations (should be empty)"
adb logcat -d -s Citations | head -8
echo DONE

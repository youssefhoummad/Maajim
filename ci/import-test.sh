#!/usr/bin/env bash
# The five proofs Main named, from the shipping rules: printed bayt, attribution cut, verse colon,
# a refused long-tail colon, a formerly-failing entry, and a prose line that stays prose.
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
  for k in 1 2 3 4 5 6 7 8; do
    adb shell input swipe 540 1400 540 800 400; sleep 2
    shot "$tag-$k"
  done
}

open_hw أبب abb      # his fourth bayt, and the three marked ones
open_hw آ ayn        # entry 2591: the verse colon case
open_hw مرض marad    # formerly failing entry, and prose with «...»
open_hw ضحا daha     # a colon with a long tail, still refused
echo "== Citations (should be empty)"
adb logcat -d -s Citations | head -8
echo DONE

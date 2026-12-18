#!/usr/bin/env bash
# Rev-7 marks drawn: search a headword, open its entry, and screenshot the marking.
set -u
PKG=com.temzit.maajim
SHOT=/tmp/shots; mkdir -p $SHOT
say() { echo "== $*"; }
shot() { adb exec-out screencap -p > $SHOT/$1.png 2>/dev/null; echo "   shot $1"; }
ui() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml 2>/dev/null; }

# tap the first clickable node below the search field
tap_first_hit() {
  local b x1 y1 x2 y2
  b=$(ui | tr '>' '\n' | grep 'clickable="true"' | grep -o 'bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' | while read -r line; do
        y=$(echo "$line" | sed -E 's/.*\[[0-9]+,([0-9]+)\]\[[0-9]+,[0-9]+\]/\1/')
        [ "$y" -gt 320 ] && echo "$line"
      done | head -1)
  if [ -z "$b" ]; then echo "   no hit row found"; return 1; fi
  x1=$(echo "$b" | sed -E 's/.*\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\].*/\1/')
  y1=$(echo "$b" | sed -E 's/.*\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\].*/\2/')
  x2=$(echo "$b" | sed -E 's/.*\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\].*/\3/')
  y2=$(echo "$b" | sed -E 's/.*\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\].*/\4/')
  adb shell input tap $(( (x1+x2)/2 )) $(( (y1+y2)/2 ))
  echo "   tapped the first hit at $(( (x1+x2)/2 )),$(( (y1+y2)/2 ))"
}

adb install -r app.apk || exit 1
adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 30
shot 01-first-run
adb shell "cat /data/data/$PKG/files/import.log 2>/dev/null" || true

for hw in ثدن بصع غسق; do
  b64=$(printf '%s' "$hw" | base64 -w0)
  adb shell am force-stop $PKG; sleep 2
  adb shell am start -n $PKG/.MainActivity --es tab SEARCH --es qb64 "$b64" >/dev/null; sleep 9
  shot "q-$hw-1"
  tap_first_hit || true
  sleep 7
  shot "q-$hw-2"
  adb shell input swipe 540 1500 540 1000 400; sleep 2
  shot "q-$hw-3"
  adb shell input swipe 540 1500 540 1000 400; sleep 2
  shot "q-$hw-4"
done
echo DONE

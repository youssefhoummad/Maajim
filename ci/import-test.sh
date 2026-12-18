#!/usr/bin/env bash
# Import route test: does a .maj picked from storage replace the installed pack, keep saved state, and
# show the new marking - on the same build and the same path the user will use.
set -u
PKG=com.temzit.maajim
SHOT=/tmp/shots; mkdir -p $SHOT
say() { echo "== $*"; }

shot() { adb exec-out screencap -p > $SHOT/$1.png 2>/dev/null; echo "   shot $1"; }

# tap the first node whose text or content-desc contains $1; fall back to coordinates $2 $3
tap_text() {
  local want="$1" fx="${2:-}" fy="${3:-}"
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  local line
  line=$(adb shell cat /sdcard/ui.xml 2>/dev/null | tr '>' '\n' | grep -F "$want" | head -1)
  if [ -n "$line" ]; then
    local b
    b=$(echo "$line" | grep -o 'bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' | head -1)
    if [ -n "$b" ]; then
      local x1 y1 x2 y2
      x1=$(echo "$b" | sed -E 's/.*\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\].*/\1/')
      y1=$(echo "$b" | sed -E 's/.*\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\].*/\2/')
      x2=$(echo "$b" | sed -E 's/.*\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\].*/\3/')
      y2=$(echo "$b" | sed -E 's/.*\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\].*/\4/')
      adb shell input tap $(( (x1+x2)/2 )) $(( (y1+y2)/2 ))
      echo "   tapped '$want' at $(( (x1+x2)/2 )),$(( (y1+y2)/2 ))"
      return 0
    fi
  fi
  if [ -n "$fx" ]; then adb shell input tap "$fx" "$fy"; echo "   tapped fallback $fx,$fy for '$want'"; return 0; fi
  echo "   NOT FOUND: $want"
  return 1
}

packs_state() {
  adb root >/dev/null 2>&1; sleep 2
  echo "--- packs on disk"
  adb shell "ls -l /data/data/$PKG/files/ 2>/dev/null | grep -E 'lisan|packs' ; ls -l /data/data/$PKG/files/*.db 2>/dev/null"
  echo "--- lisan manifest"
  adb shell "cat /data/data/$PKG/files/lisan.json 2>/dev/null | head -c 300"
  echo
  echo "--- user.db rows"
  adb shell "sqlite3 /data/data/$PKG/databases/user.db 'select \"fav\", count(*) from favorite; select \"hist\", count(*) from history;' 2>/dev/null || echo 'no sqlite3 on device'"
  echo "--- citation rows in the installed lisan pack"
  adb shell "sqlite3 /data/data/$PKG/files/lisan.db 'select kind, count(*) from citation group by kind;' 2>/dev/null || true"
}

say "install 0.1.34"
adb install -r app.apk || exit 1
say "launch, first run imports the bundled packs"
adb shell am start -n $PKG/.MainActivity >/dev/null
sleep 25
packs_state
shot 01-first-run

say "seed a favourite and a history entry through the app"
B64=$(printf '%s' 'بلدم' | base64 -w0)
adb shell am start -n $PKG/.MainActivity --es qb64 "$B64" >/dev/null
sleep 6
shot 02-search
# open the first result: the entry list starts under the header
tap_text 'بلدم' 540 420 || true
sleep 5
shot 03-entry
# favourite star sits in the entry header
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
adb shell cat /sdcard/ui.xml 2>/dev/null | tr '>' '\n' | grep -i 'favorite\|مفضلة' | head -3
tap_text 'إضافة إلى المفضلة' 990 120 || tap_text 'المفضلة' 990 120 || true
sleep 3
shot 04-favourite
packs_state

say "push the rev-6 pack where the picker can see it"
adb push lisan.maj /sdcard/Download/lisan.maj
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/lisan.maj >/dev/null 2>&1

say "walk the route: المزيد -> المعاجم -> تثبيت حزمة من ملف"
adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 4
tap_text 'المزيد' 890 1830 || true
sleep 3
shot 05-more
tap_text 'المعاجم' 540 700 || true
sleep 3
shot 06-packs
tap_text 'تثبيت حزمة من ملف' 540 1600 || true
sleep 6
shot 07-picker
say "picker: go to Downloads, pick the file"
tap_text 'التنزيلات' 300 600 || tap_text 'Downloads' 300 600 || true
sleep 3
shot 08-downloads
tap_text 'lisan.maj' 540 700 || true
sleep 8
shot 09-after-pick
packs_state

say "does the new marking show: an ayah the rev-6 rules now mark"
B64=$(printf '%s' 'هبل' | base64 -w0)
adb shell am start -n $PKG/.MainActivity --es qb64 "$B64" >/dev/null
sleep 6
shot 10-ayah-entry

say "restart the app and check it still opens with the imported pack"
adb shell am force-stop $PKG; sleep 2
adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 12
shot 11-relaunch
packs_state
echo DONE

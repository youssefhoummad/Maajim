#!/usr/bin/env bash
# Import route test: does a .maj picked from storage replace the installed pack, keep saved state, and
# show the new marking - on the same build and the same path the user will use.
set -u
PKG=com.temzit.maajim
SHOT=/tmp/shots; mkdir -p $SHOT
say() { echo "== $*"; }
shot() { adb exec-out screencap -p > $SHOT/$1.png 2>/dev/null; echo "   shot $1"; }

ui() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml 2>/dev/null; }

# tap the first node whose text or content-desc contains the string; echo whether it was found
tap_text() {
  local want="$1" x1 y1 x2 y2 b
  # the label itself first: a tile's content-desc spans the icon, its text sits on the file name
  b=$(ui | tr '>' '\n' | grep -F "text=\"$want\"" | grep -o 'bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' | head -1)
  [ -z "$b" ] && b=$(ui | tr '>' '\n' | grep -F "$want" | grep -o 'bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' | head -1)
  if [ -n "$b" ]; then
    x1=$(echo "$b" | sed -E 's/.*\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\].*/\1/')
    y1=$(echo "$b" | sed -E 's/.*\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\].*/\2/')
    x2=$(echo "$b" | sed -E 's/.*\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\].*/\3/')
    y2=$(echo "$b" | sed -E 's/.*\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\].*/\4/')
    adb shell input tap $(( (x1+x2)/2 )) $(( (y1+y2)/2 ))
    echo "   tapped '$want' at $(( (x1+x2)/2 )),$(( (y1+y2)/2 ))"
    return 0
  fi
  echo "   not on screen: $want"
  return 1
}

# tap a label, scrolling down a few screens if it is not visible yet
scroll_to() {
  local want="$1" i
  for i in 1 2 3 4 5 6; do
    if tap_text "$want"; then sleep 2; return 0; fi
    adb shell input swipe 540 1500 540 700 300; sleep 2
  done
  return 1
}

dump_state() {
  adb root >/dev/null 2>&1; adb wait-for-device; sleep 3
  echo "--- files dir"
  adb shell "ls -l /data/data/$PKG/files/ | head -20"
  echo "--- packs dir"
  adb shell "ls -l /data/data/$PKG/files/packs/ 2>/dev/null | head -20"
  echo "--- lisan manifest head"
  adb shell "cat /data/data/$PKG/files/packs/lisan.json 2>/dev/null | head -c 200" ; echo
  echo "--- user.db pulled and read locally"
  adb pull /data/data/$PKG/databases/user.db /tmp/user.db >/dev/null 2>&1 && sqlite3 /tmp/user.db "select 'favorite', count(*) from favorite; select 'history', count(*) from history;" 2>/dev/null || echo "   user.db not readable"
  echo "--- lisan pack pulled and read locally"
  adb pull /data/data/$PKG/files/packs/lisan.db /tmp/lisan_installed.db >/dev/null 2>&1 && sqlite3 /tmp/lisan_installed.db "select kind, count(*) from citation group by kind; select value from meta where key='rev';" 2>/dev/null || echo "   pack not readable"
}

say "install 0.1.34"
adb install -r app.apk || exit 1
say "launch, first run imports the bundled packs"
adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 30
dump_state; shot 01-first-run

say "seed a favourite and a history entry"
B64=$(printf '%s' 'بلدم' | base64 -w0)
adb shell am force-stop $PKG; sleep 2
adb shell am start -n $PKG/.MainActivity --es qb64 "$B64" >/dev/null; sleep 12
shot 02-search
tap_text 'بلدم' || true; sleep 5
shot 03-entry
tap_text 'إضافة إلى المفضلة' || tap_text 'المفضلة' || true; sleep 4
shot 04-favourite
dump_state

say "push the rev-6 pack where the picker can see it"
adb push lisan.maj /sdcard/Download/lisan.maj
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/lisan.maj >/dev/null 2>&1
adb shell ls -l /sdcard/Download/lisan.maj

say "route: المزيد -> المعاجم -> تثبيت حزمة من ملف"
adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 5
tap_text 'المزيد' || true; sleep 3
shot 05-more
if ! scroll_to 'المعاجم'; then echo "!! packs screen not reachable from المزيد"; shot 05b-more-scrolled; fi
shot 06-packs
scroll_to 'تثبيت حزمة من ملف' || echo "!! install button not found"
sleep 6
shot 07-picker

say "picker: find the file"
if ! tap_text 'lisan.maj'; then
  tap_text 'التنزيلات' || tap_text 'Downloads' || tap_text 'Show roots' || true
  sleep 3
  tap_text 'التنزيلات' || tap_text 'Downloads' || true
  sleep 3
  shot 08-downloads
  tap_text 'lisan.maj' || echo "!! file not found in the picker"
fi
sleep 6
tap_text 'فتح' || tap_text 'Open' || tap_text 'تحديد' || tap_text 'SELECT' || echo "   no confirm button seen"
sleep 25
if ui | grep -q 'FILES IN DOWNLOADS'; then
  echo "   picker still open, tapping the file name and confirming again"
  tap_text 'lisan.maj' || true; sleep 4
  tap_text 'فتح' || tap_text 'Open' || tap_text 'تحديد' || true
  sleep 25
fi
shot 09-after-pick
dump_state

say "restart and check the app opens with the imported pack"
adb shell am force-stop $PKG; sleep 2
adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 15
shot 10-relaunch
dump_state

say "does the new marking show: an ayah the rev-6 rules now mark (هبل, Bukhari 3874)"
B64=$(printf '%s' 'هبل' | base64 -w0)
adb shell am start -n $PKG/.MainActivity --es qb64 "$B64" >/dev/null; sleep 7
tap_text 'هبل' || true; sleep 6
shot 11-ayah-entry
echo DONE

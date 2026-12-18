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
  adb shell "run-as $PKG cat files/packs/lisan.json 2>/dev/null | head -c 200" ; echo
  echo "--- user.db pulled and read locally"
  adb pull /data/data/$PKG/databases/user.db /tmp/user.db >/dev/null 2>&1 && sqlite3 /tmp/user.db "select 'favorite', count(*) from favorite; select 'history', count(*) from history;" 2>/dev/null || echo "   user.db not readable"
  echo "--- lisan pack pulled and read locally"
  adb shell "run-as $PKG cat files/packs/lisan.db" > /tmp/lisan_installed.db 2>/dev/null && sqlite3 /tmp/lisan_installed.db "select kind, count(*) from citation group by kind; select value from meta where key='rev';" 2>/dev/null || echo "   pack not readable"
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
adb shell chmod 666 /sdcard/Download/lisan.maj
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

say "picker: the file is listed in it (route evidence only; the tap is a human step)"
tap_text 'Show roots' || true; sleep 3
tap_text 'Downloads' || tap_text 'التنزيلات' || true; sleep 3
shot 08-downloads
ui | grep -c 'lisan.maj' || true
adb shell input keyevent KEYCODE_BACK; sleep 3
shot 09-back-from-picker

say "seed a favourite row in user.db so its survival can be counted"
adb root >/dev/null 2>&1; adb wait-for-device; sleep 3
adb pull /data/data/$PKG/databases/user.db /tmp/user_before.db >/dev/null 2>&1 && sqlite3 /tmp/user_before.db ".tables" && sqlite3 /tmp/user_before.db "select count(*) from favorite; select count(*) from history;" || echo "   user.db not readable before"
sqlite3 /tmp/user_before.db "insert or ignore into favorite(pack_id, entry_id, headword, pack_title, ts) values('lisan', 1, 'اختبار', 'لسان العرب', 1);" 2>/dev/null || echo "   favourite insert not possible"
sqlite3 /tmp/user_before.db "select 'favorite', count(*) from favorite; select 'history', count(*) from history;" 2>/dev/null
adb push /tmp/user_before.db /data/data/$PKG/databases/user.db >/dev/null 2>&1 && echo "   user.db seeded and pushed back"

say "picker: select the file and confirm with the toolbar action"
adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 5
tap_text 'المزيد' || true; sleep 3
scroll_to 'المعاجم' || true; sleep 2
scroll_to 'تثبيت حزمة من ملف' || true; sleep 6
tap_text 'Show roots' || true; sleep 3
tap_text 'Downloads' || tap_text 'التنزيلات' || true; sleep 3
# OpenMultipleDocuments: the tap toggles selection, then a toolbar action confirms
tap_text 'lisan.maj' || true
sleep 3
shot 12-selected
ui | tr '>' '\n' | grep -E 'checked="true"|selected="true"' | head -5 || true
CONFIRMED=0
for label in 'Select' 'Open' 'فتح' 'تحديد' 'تم' 'إضافة' 'Done'; do
  if tap_text "$label"; then CONFIRMED=1; break; fi
done
if [ "$CONFIRMED" = "0" ]; then echo "   no confirm label found; tapping the toolbar action at the top right"; adb shell input tap 1000 130; fi
sleep 20
shot 13-confirmed
adb shell "cat /data/data/$PKG/files/pick.log 2>/dev/null" || true
adb shell "cat /data/data/$PKG/files/import.log 2>/dev/null" || true
adb logcat -d -s PackImport | tail -8
if adb shell "cat /data/data/$PKG/files/pick.log 2>/dev/null" | grep -q '^ok '; then
  echo "   PICKER IMPORT LANDED"
  PICKED=1
else
  echo "   picker import did not land"
  PICKED=0
  adb shell input keyevent KEYCODE_BACK; sleep 5
  shot 13-back
fi

if [ "$PICKED" = "1" ]; then
  say "picker import landed; skipping the folder-walk fallback"
else
say "fallback: write the file as the app's own uid into its external packs dir, then let the launch walk install it"
# adb push leaves a shell-owned file the app cannot read on FUSE (chmod is a no-op there), so the bytes
# are piped through run-as stdin: the file is created by the app uid, which is what a real download looks like
timeout 180 adb shell "run-as $PKG sh -c 'cat > /storage/emulated/0/Android/data/$PKG/files/packs/lisan.maj'" < lisan.maj || echo "   stdin write through run-as failed"
adb shell run-as $PKG ls -l /storage/emulated/0/Android/data/$PKG/files/packs/
adb shell am force-stop $PKG; sleep 2
adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 45
shot 09-after-import
dump_state
fi

say "what the app itself said about the import"
adb shell "cat /data/data/$PKG/files/import.log 2>/dev/null" || echo "   no import.log"
adb logcat -d -s PackImport | tail -20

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

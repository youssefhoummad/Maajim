#!/usr/bin/env bash
# Rev-7 proof: the app installs the shipped rev-7 pack itself, reads it back, and draws the new marks.
set -u
PKG=com.temzit.maajim
SHOT=/tmp/shots; mkdir -p $SHOT
say() { echo "== $*"; }
shot() { adb exec-out screencap -p > $SHOT/$1.png 2>/dev/null; echo "   shot $1"; }
ui() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml 2>/dev/null; }

dump_state() {
  adb root >/dev/null 2>&1; adb wait-for-device; sleep 2
  echo "--- files dir"
  adb shell "ls -l /data/data/$PKG/files/ | head -20"
  echo "--- packs dir"
  adb shell "ls -l /data/data/$PKG/files/packs/ 2>/dev/null | head -20"
  echo "--- lisan manifest"
  adb shell "run-as $PKG cat files/packs/lisan.json 2>/dev/null" ; echo
  echo "--- installed pack read back"
  adb shell "run-as $PKG cat files/packs/lisan.db" > /tmp/lisan_installed.db 2>/dev/null && sqlite3 /tmp/lisan_installed.db "select kind, count(*) from citation group by kind; select value from meta where key='rev'; select value from meta where key='entries'; select value from meta where key='forms';" || echo "   pack not readable"
}

say "install the test build"
adb install -r app.apk || exit 1
say "launch: the app installs its bundled rev-7 pack itself"
adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 35
shot 01-first-run
dump_state

say "what the app itself said"
adb shell "cat /data/data/$PKG/files/import.log 2>/dev/null" || echo "   no import.log"
adb logcat -d -s PackImport | tail -10

say "relaunch twice, and check the header"
for n in 1 2; do
  adb shell am force-stop $PKG; sleep 2
  adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 14
  shot 0$((n+1))-relaunch
  adb shell "pidof $PKG" >/dev/null && echo "   relaunch $n: process up" || echo "   relaunch $n: PROCESS GONE"
  ui | tr '>' '\n' | grep -o 'text="[^"]*مادة[^"]*"' | head -2
done

say "open entries that carry the new marks"
for pair in "77:entry-77-batch4-and-ayah" "33:entry-33-ayah"; do
  eid=${pair%%:*}; name=${pair##*:}
  adb shell am force-stop $PKG; sleep 2
  adb shell am start -n $PKG/.MainActivity --es browse lisan --el from $eid >/dev/null; sleep 12
  shot $name-0
  for k in 1 2 3 4; do
    adb shell input swipe 540 1600 540 900 400; sleep 2
    shot $name-$k
  done
done

say "final state"
dump_state
adb logcat -d -s PackImport | tail -10
echo DONE

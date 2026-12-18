#!/usr/bin/env bash
# The real import path on a device that has rev 7: open the PACKS screen, tap «تثبيت حزمة من ملف»,
# pick lisan-rev8.maj out of Downloads in the system picker, and read what the app says.
set -u
PKG=com.temzit.maajim
SHOT=/tmp/shots; mkdir -p $SHOT
shot() { adb exec-out screencap -p > $SHOT/$1.png 2>/dev/null; echo "   shot $1"; }
dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml; }

# the exact build he has: the published 0.1.35
curl -sL -o /tmp/rel.apk "https://github.com/youssefhoummad/Maajim-assets/releases/download/v0.1.35/Maajim-0.1.35.apk" || exit 1
ls -l /tmp/rel.apk
adb install -r /tmp/rel.apk || exit 1
# the published rev 8, fresh from its release
curl -sL -o /tmp/rel8.maj "https://github.com/youssefhoummad/Maajim-assets/releases/download/lisan-rev8/lisan-rev8.maj" || exit 1
sha256sum /tmp/rel8.maj
adb shell mkdir -p /sdcard/Download
adb push /tmp/rel8.maj /sdcard/Download/lisan-rev8.maj >/dev/null || exit 1
adb shell ls -l /sdcard/Download/lisan-rev8.maj
adb logcat -c
adb shell am force-stop $PKG; sleep 2
adb shell am start -n $PKG/.MainActivity --es tab PACKS >/dev/null; sleep 12
shot 01-packs
# the install button sits under the pack list: scroll to the bottom of it
for n in 1 2 3 4 5; do adb shell input swipe 360 1200 360 400 300; sleep 1; done
sleep 2
shot 01b-bottom

# the install button, found by its label
tap_text() {
  local label="$1"
  local xml; xml=$(dump)
  local bounds
  bounds=$(printf '%s' "$xml" | python3 -c "
import re,sys
x=sys.stdin.read()
m=[n for n in re.findall(r'<node[^>]*>', x) if '$label' in n]
if not m: sys.exit(1)
b=re.search(r'bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"', m[0])
print((int(b.group(1))+int(b.group(3)))//2, (int(b.group(2))+int(b.group(4)))//2)
")
  [ -z "$bounds" ] && return 1
  adb shell input tap $bounds
  return 0
}

tap_text "تثبيت حزمة من ملف" || { echo "install button not found"; shot 02-nobutton; exit 1; }
sleep 5
shot 02-picker

# in the system picker: open the file by its name, falling back to the hamburger then Downloads
if ! tap_text "lisan-rev8.maj"; then
  tap_text "Downloads" || tap_text "التنزيلات" || echo "no Downloads entry"
  sleep 3
  shot 03-downloads
  tap_text "lisan-rev8.maj" || { echo "file not visible in picker"; shot 04-nofile; }
fi
sleep 12
shot 05-after
echo "== app log"
adb logcat -d -s PackImport:* Maajim:* AndroidRuntime:E | tail -25
echo "== packs dir"
adb shell "run-as $PKG ls -l files/packs 2>/dev/null || echo (release build, run-as unavailable)"
echo DONE

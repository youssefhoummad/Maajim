#!/usr/bin/env bash
# The released 0.1.36 APK, not the debug proof build, with the published rev-8 pack: does the bare
# half draw here too? If it does, the difference is on his device or in his pack, not in the build.
set -u
PKG=com.temzit.maajim
SHOT=/tmp/shots; mkdir -p $SHOT
shot() { adb exec-out screencap -p > $SHOT/$1.png 2>/dev/null; echo "   shot $1"; }

curl -sL -o /tmp/rel136.apk "https://github.com/youssefhoummad/Maajim-assets/releases/download/v0.1.36/Maajim-0.1.36.apk" || exit 1
sha256sum /tmp/rel136.apk
adb install -r /tmp/rel136.apk || exit 1
adb shell dumpsys package $PKG | grep -E "versionName|versionCode" | head -3
adb root >/dev/null 2>&1; sleep 3
adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 18
UID_APP=$(adb shell stat -c %u /data/data/$PKG | tr -d '\r')
echo "app uid $UID_APP"

curl -sL -o /tmp/rev8.maj "https://github.com/youssefhoummad/Maajim-assets/releases/download/lisan-rev8/lisan-rev8.maj" || exit 1
sha256sum /tmp/rev8.maj
rm -rf /tmp/p8x && mkdir /tmp/p8x && cd /tmp/p8x && unzip -o -q /tmp/rev8.maj && cd - >/dev/null
adb shell am force-stop $PKG
adb push /tmp/p8x/pack.db /data/local/tmp/lisan.db >/dev/null || exit 1
adb push /tmp/p8x/manifest.json /data/local/tmp/lisan.json >/dev/null || exit 1
adb shell "cp /data/local/tmp/lisan.db /data/data/$PKG/files/packs/lisan.db && cp /data/local/tmp/lisan.json /data/data/$PKG/files/packs/lisan.json && chown $UID_APP:$UID_APP /data/data/$PKG/files/packs/lisan.* && chmod 600 /data/data/$PKG/files/packs/lisan.*"
adb shell "cat /data/data/$PKG/files/packs/lisan.json"
adb shell "sqlite3 /data/data/$PKG/files/packs/lisan.db \"select count(*) from citation where entry_id=2591\" 2>/dev/null || echo (no sqlite3 on device)"

b64=$(printf '%s' "آ" | base64 -w0)
adb shell am force-stop $PKG; sleep 2
adb shell am start -n $PKG/.MainActivity --es tab SEARCH --es qb64 "$b64" >/dev/null; sleep 8
adb shell input tap 540 1150
sleep 6
k=0
while [ "$k" -le 12 ]; do
  shot "ayn-$k"
  adb shell input swipe 540 1300 540 900 300
  sleep 1.2
  k=$((k+1))
done
echo "== Citations log"
adb logcat -d -s Citations PackImport | tail -15
echo DONE

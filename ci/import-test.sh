#!/usr/bin/env bash
# The 283 «قوا» proof with the rev-8 pack in place: «قفا نبك من ذكرى حبيب ومنزل» at line 61 of a long
# entry, so the page is scrolled far enough to reach it.
set -u
PKG=com.temzit.maajim
SHOT=/tmp/shots; mkdir -p $SHOT
shot() { adb exec-out screencap -p > $SHOT/$1.png 2>/dev/null; echo "   shot $1"; }

adb install -r app.apk || exit 1
adb root >/dev/null 2>&1; sleep 3
adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 18
UID_APP=$(adb shell stat -c %u /data/data/$PKG | tr -d '\r')
echo "app uid $UID_APP"
curl -sL -o /tmp/lisan-rev8.maj "https://github.com/youssefhoummad/Maajim-assets/releases/download/lisan-rev8/lisan-rev8.maj" || exit 1
sha256sum /tmp/lisan-rev8.maj
rm -rf /tmp/p8x && mkdir /tmp/p8x && cd /tmp/p8x && unzip -o -q /tmp/lisan-rev8.maj && cd - >/dev/null
adb shell am force-stop $PKG
adb push /tmp/p8x/pack.db /data/local/tmp/lisan.db >/dev/null || exit 1
adb push /tmp/p8x/manifest.json /data/local/tmp/lisan.json >/dev/null || exit 1
adb shell "cp /data/local/tmp/lisan.db /data/data/$PKG/files/packs/lisan.db && cp /data/local/tmp/lisan.json /data/data/$PKG/files/packs/lisan.json && chown $UID_APP:$UID_APP /data/data/$PKG/files/packs/lisan.* && chmod 600 /data/data/$PKG/files/packs/lisan.*"
adb shell "cat /data/data/$PKG/files/packs/lisan.json"

b64=$(printf '%s' "قوا" | base64 -w0)
adb shell am force-stop $PKG; sleep 2
adb shell am start -n $PKG/.MainActivity --es tab SEARCH --es qb64 "$b64" >/dev/null; sleep 8
adb shell input tap 540 1150
sleep 6
k=0
while [ "$k" -le 45 ]; do
  shot "qwa-$k"
  adb shell input swipe 540 1300 540 900 300
  sleep 1.2
  k=$((k+1))
done
echo DONE

#!/usr/bin/env bash
# 0.1.36 proofs with the rev-8 pack in place: a printed bare half that exactly equals a half of a
# marked bayt draws. The bundled pack is rev 5, so the rev-8 pack is fetched from its release and
# written into files/packs as the app's own uid, exactly as an import would leave it.
set -u
PKG=com.temzit.maajim
SHOT=/tmp/shots; mkdir -p $SHOT
shot() { adb exec-out screencap -p > $SHOT/$1.png 2>/dev/null; echo "   shot $1"; }

adb install -r app.apk || exit 1
adb root >/dev/null 2>&1; sleep 3
adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 18
UID_APP=$(adb shell stat -c %u /data/data/$PKG | tr -d '\r')
echo "app uid $UID_APP"

echo "== put the rev-8 pack where an import leaves it"
curl -sL -o /tmp/lisan-rev8.maj "https://github.com/youssefhoummad/Maajim-assets/releases/download/lisan-rev8/lisan-rev8.maj" || exit 1
ls -l /tmp/lisan-rev8.maj
rm -rf /tmp/p8x && mkdir /tmp/p8x && cd /tmp/p8x && unzip -o -q /tmp/lisan-rev8.maj && cd - >/dev/null
adb shell am force-stop $PKG
adb push /tmp/p8x/pack.db /data/local/tmp/lisan.db >/dev/null || exit 1
adb push /tmp/p8x/manifest.json /data/local/tmp/lisan.json >/dev/null || exit 1
adb shell "cp /data/local/tmp/lisan.db /data/data/$PKG/files/packs/lisan.db && cp /data/local/tmp/lisan.json /data/data/$PKG/files/packs/lisan.json && chown $UID_APP:$UID_APP /data/data/$PKG/files/packs/lisan.* && chmod 600 /data/data/$PKG/files/packs/lisan.*"
adb shell "cat /data/data/$PKG/files/packs/lisan.json"
adb shell "ls -l /data/data/$PKG/files/packs/ | grep lisan"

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

open_hw قوا qwa 11
open_hw آ ayn 13
echo DONE

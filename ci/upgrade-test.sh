#!/usr/bin/env bash
# Does v0.1.35 install over v0.1.34 in place and keep the pack the user imported and his saved state?
set -u
PKG=com.temzit.maajim
SHOT=/tmp/shots; mkdir -p $SHOT
say() { echo "== $*"; }
shot() { adb exec-out screencap -p > $SHOT/$1.png 2>/dev/null; echo "   shot $1"; }

state() {
  echo "--- packs dir"
  adb shell "run-as $PKG ls -l files/packs/ 2>/dev/null"
  echo "--- lisan.json"
  adb shell "run-as $PKG cat files/packs/lisan.json 2>/dev/null" | head -c 220; echo
  echo "--- user.db"
  adb shell "run-as $PKG cat databases/user.db" > /tmp/user.db 2>/dev/null && \
    sqlite3 /tmp/user.db "select 'favorite', count(*) from favorite; select 'history', count(*) from history; select 'queries', count(*) from queries;" || echo "   user.db not readable"
}

say "install the shipped 0.1.34"
adb install old.apk || exit 1
adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 30
state

say "put the rev-7 pack where an import would leave it, as the app's own uid"
python3 - <<'PY'
import zipfile
z = zipfile.ZipFile('lisan.maj')
open('/tmp/pack.db', 'wb').write(z.read('pack.db'))
open('/tmp/manifest.json', 'wb').write(z.read('manifest.json'))
print('extracted', len(open('/tmp/pack.db','rb').read()), 'bytes of pack.db')
PY
adb shell "run-as $PKG mkdir -p files/packs"
adb shell "run-as $PKG sh -c 'cat > files/packs/lisan.db'" < /tmp/pack.db
adb shell "run-as $PKG sh -c 'cat > files/packs/lisan.json'" < /tmp/manifest.json
state

say "seed a favourite and a history row"
adb shell "run-as $PKG cat databases/user.db" > /tmp/u0.db 2>/dev/null
if [ -s /tmp/u0.db ]; then
  sqlite3 /tmp/u0.db ".tables"
  sqlite3 /tmp/u0.db "insert or ignore into favorite(pack_id, entry_id, headword, pack_title, ts) values('lisan', 1, 'اختبار', 'لسان العرب', 1);" 2>/dev/null || echo "   insert failed"
  sqlite3 /tmp/u0.db "select 'favorite', count(*) from favorite;" 2>/dev/null
  adb shell "run-as $PKG sh -c 'cat > databases/user.db'" < /tmp/u0.db
else
  echo "   no user.db yet"
fi
state

say "the state the upgrade must not lose is above; now install 0.1.35 over it"
adb install -r new.apk || { echo "!! in-place install FAILED"; exit 1; }
say "after the upgrade"
state
adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 20
shot 01-after-upgrade
adb shell "dumpsys package $PKG | grep -E 'versionName|versionCode'" | head -3

say "entry أبب must still draw its cards"
b64=$(printf '%s' 'أبب' | base64 -w0)
adb shell am force-stop $PKG; sleep 2
adb shell am start -n $PKG/.MainActivity --es tab SEARCH --es qb64 "$b64" >/dev/null; sleep 9
adb shell input tap 540 1150; sleep 7
shot abb-0
for k in 1 2 3 4; do adb shell input swipe 540 1400 540 800 400; sleep 2; shot abb-$k; done

say "an entry that used to fall back: 30"
b64=$(printf '%s' 'مرض' | base64 -w0)
adb shell am force-stop $PKG; sleep 2
adb shell am start -n $PKG/.MainActivity --es tab SEARCH --es qb64 "$b64" >/dev/null; sleep 9
adb shell input tap 540 1150; sleep 7
shot marad-0
for k in 1 2 3; do adb shell input swipe 540 1400 540 800 400; sleep 2; shot marad-$k; done

say "what the app said about parsing"
adb logcat -d -s Citations | head -10
echo DONE

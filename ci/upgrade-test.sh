#!/usr/bin/env bash
# Does v0.1.35 install over v0.1.34 in place and keep the pack the user imported and his saved state?
set -u
PKG=com.temzit.maajim
SHOT=/tmp/shots; mkdir -p $SHOT
say() { echo "== $*"; }
shot() { adb exec-out screencap -p > $SHOT/$1.png 2>/dev/null; echo "   shot $1"; }

UID_APP=$(adb shell dumpsys package $PKG | sed -n 's/.*userId=\([0-9]*\).*/\1/p' | head -1 | tr -d '\r')
echo "app uid $UID_APP"
state() {
  echo "--- packs dir"
  adb shell "ls -l /data/data/$PKG/files/packs/ 2>/dev/null"
  echo "--- lisan.json"
  adb shell "cat /data/data/$PKG/files/packs/lisan.json 2>/dev/null" | head -c 220; echo
  echo "--- user.db"
  adb shell "cat /data/data/$PKG/databases/user.db" > /tmp/user.db 2>/dev/null && \
    sqlite3 /tmp/user.db "select 'fav', count(*) from fav; select 'hist', count(*) from hist; select 'queries', count(*) from queries;" || echo "   user.db not readable"
}

say "root the emulator so the app's data dir can be seeded"
adb root >/dev/null 2>&1; adb wait-for-device; sleep 3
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
adb shell "mkdir -p /data/data/$PKG/files/packs"
adb shell "cat > /data/data/$PKG/files/packs/lisan.db" < /tmp/pack.db
adb shell "cat > /data/data/$PKG/files/packs/lisan.json" < /tmp/manifest.json
adb shell "chmod 600 /data/data/$PKG/files/packs/lisan.db /data/data/$PKG/files/packs/lisan.json; chown $UID_APP:$UID_APP /data/data/$PKG/files/packs/lisan.db /data/data/$PKG/files/packs/lisan.json"
state

say "seed a favourite and a history row"
adb shell "cat /data/data/$PKG/databases/user.db" > /tmp/u0.db 2>/dev/null
if [ -s /tmp/u0.db ]; then
  sqlite3 /tmp/u0.db ".tables"
  sqlite3 /tmp/u0.db "insert or ignore into fav(pack_id, entry_id, headword, pack_title, ts) values('lisan', 1, 'اختبار', 'لسان العرب', 1);" || echo "   fav insert failed"
  sqlite3 /tmp/u0.db "insert or ignore into hist(pack_id, entry_id, headword, pack_title, ts) values('lisan', 2, 'اختبار', 'لسان العرب', 2);" || echo "   hist insert failed"
  sqlite3 /tmp/u0.db "insert or ignore into queries(q, ts) values('اختبار', 3);" || echo "   queries insert failed"
  sqlite3 /tmp/u0.db "select 'fav', count(*) from fav; select 'hist', count(*) from hist; select 'queries', count(*) from queries;" || echo "   counts failed"
  adb shell "cat > /data/data/$PKG/databases/user.db" < /tmp/u0.db
  adb shell "chown $UID_APP:$UID_APP /data/data/$PKG/databases/user.db; chmod 600 /data/data/$PKG/databases/user.db"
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

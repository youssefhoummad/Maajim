#!/usr/bin/env bash
# Why does entry «أبب» draw no cards at all? Read what the parser says.
set -u
PKG=com.temzit.maajim
SHOT=/tmp/shots; mkdir -p $SHOT
shot() { adb exec-out screencap -p > $SHOT/$1.png 2>/dev/null; echo "   shot $1"; }

adb install -r app.apk || exit 1
adb logcat -c
adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 22
b64=$(printf '%s' 'أبب' | base64 -w0)
adb shell am start -n $PKG/.MainActivity --es tab SEARCH --es qb64 "$b64" >/dev/null; sleep 9
adb shell input tap 540 1150
sleep 8
shot abb-0
echo "== Citations log"
adb logcat -d -s Citations | head -40
echo "== any exception"
adb logcat -d | grep -iE "Citations|AndroidRuntime|FATAL|Exception" | head -60
echo DONE

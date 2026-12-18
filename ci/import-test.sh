#!/usr/bin/env bash
# How many entries throw in the Citations parse? One scan, one log line per message.
set -u
PKG=com.temzit.maajim
adb install -r app.apk || exit 1
adb logcat -c
adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 20
adb shell am start -n $PKG/.MainActivity --es scan 1 >/dev/null
sleep 90
echo "== ParseScan"
adb logcat -d -s ParseScan | head -40
echo "== Citations"
adb logcat -d -s Citations | head -25
echo DONE

#!/usr/bin/env python3
# The empty build: the same app with no dictionaries inside.
#
# A change that does not touch a pack should not cost a 52 MB download. The empty build is the same
# app, package, version and key, so it installs over the full one and keeps favourites and history;
# it also has to work as a fresh install, so this wipes the app, installs it, and reads the screen to
# see it say plainly that it holds no dictionaries. It runs as its own script because the file most
# downloads will be must be checked even when an older check in the main script fails.
import subprocess, time, os, xml.etree.ElementTree as ET

PKG = 'com.temzit.maajim'
def adb(*a): return subprocess.check_output(['adb', *a], text=True).strip()
def sh(*a): return adb('shell', *a)
def ui():
    adb('shell', 'uiautomator', 'dump', '/sdcard/w.xml')
    return ET.fromstring(adb('exec-out', 'cat', '/sdcard/w.xml'))
def texts(): return [n.get('text') or '' for n in ui().iter('node')]
def shot(name):
    os.makedirs('screenshots', exist_ok=True)
    with open('screenshots/%s.png' % name, 'wb') as f:
        subprocess.run(['adb', 'exec-out', 'screencap', '-p'], stdout=f, check=True)
def wait(cond, secs=120, what='condition'):
    end = time.time() + secs
    while time.time() < end:
        if cond(): return
        time.sleep(2)
    shot('timeout-' + what.replace(' ', '-'))
    raise AssertionError('timeout: ' + what)

empty = sorted(p for p in os.listdir('.') if p.endswith('no-packs.apk'))
assert empty, 'the empty build is in the artifact'
subprocess.run(['adb', 'uninstall', PKG], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
adb('install', empty[0])
perms = sh('dumpsys', 'package', PKG)
assert 'android.permission.INTERNET' not in perms, 'INTERNET granted in the empty build'
sh('am', 'start', '-W', '-n', PKG + '/.MainActivity'); time.sleep(3)
wait(lambda: any('لتثبيت معجم' in t or 'لا توجد معاجم' in t for t in texts()), 180, 'the empty build says it holds no dictionaries')
shot('60-empty-build-no-dictionaries')
print('the empty build installs as a fresh app and says it holds no dictionaries: %s' % empty[0])

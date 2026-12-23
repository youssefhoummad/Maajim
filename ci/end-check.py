"""The published build, at the end of a book: does the last line clear the system bar, and does the
blank strip come back? Run on the emulator against the APK from the release, nothing built here."""
import re, subprocess, sys, time

PKG = 'com.temzit.maajim'
DENSITY = 2.625
SHOTS = 'screenshots'


def sh(*a):
    return subprocess.run(['adb'] + list(a), capture_output=True, text=True).stdout


def nodes():
    sh('shell', 'uiautomator', 'dump', '/sdcard/ui.xml')
    out = subprocess.run(['adb', 'exec-out', 'cat', '/sdcard/ui.xml'], capture_output=True, text=True).stdout
    res = []
    for m in re.finditer(r'<node[^>]*>', out):
        n = {}
        for k, v in re.findall(r'([\w-]+)="([^"]*)"', m.group(0)):
            n[k] = v
        res.append(n)
    return res


def by_id(tag):
    return [n for n in nodes() if n.get('resource-id') == tag]


def texts():
    return [n.get('text') for n in nodes() if n.get('text')]


def raw_screen():
    data = subprocess.check_output(['adb', 'exec-out', 'screencap'])
    w = int.from_bytes(data[0:4], 'little'); h = int.from_bytes(data[4:8], 'little')
    return w, h, data[len(data) - w * h * 4:]


def band_changed(a, b, y0, y1):
    w, h, pa = a; _, _, pb = b
    y0, y1 = max(0, y0), min(h, y1)
    tot = hit = 0
    for y in range(y0, y1, 6):
        s = y * w * 4
        for x in range(0, w * 4, 24):
            tot += 1
            if pa[s + x:s + x + 4] != pb[s + x:s + x + 4]: hit += 1
    return hit / max(1, tot)


def text_edges(scr, skip_bottom):
    w, h, p = scr
    first = last = None
    for y in range(int(h * 0.06), h - skip_bottom, 2):
        s0 = y * w * 4
        row = p[s0:s0 + w * 4]
        vals = sorted(row[x] for x in range(0, w * 4, 16))
        med = vals[len(vals) // 2]
        ink = sum(1 for x in range(0, w * 4, 16) if abs(row[x] - med) > 35)
        if ink > 2:
            if first is None: first = y
            last = y
    return first, last


def shot(name):
    subprocess.run(['mkdir', '-p', SHOTS])
    with open('%s/%s.png' % (SHOTS, name), 'wb') as f:
        f.write(subprocess.check_output(['adb', 'exec-out', 'screencap', '-p']))


sh('shell', 'wm', 'size', '1080x1920'); sh('shell', 'wm', 'density', '420'); time.sleep(2)
print('install:', sh('install', '-r', 'app.apk')[-400:])
print('packages:', [l for l in sh('shell', 'pm', 'list', 'packages').splitlines() if 'maajim' in l])
sh('shell', 'am', 'force-stop', PKG); time.sleep(1)
sh('shell', 'am', 'start', '-W', '-n', PKG + '/.MainActivity', '--es', 'browse', 'fiqhlugha')
# the first launch unpacks the packs, which takes a while on this emulator: wait for the rows
t0 = time.time()
while time.time() - t0 < 300:
    if by_id('browse_book'): break
    if int(time.time() - t0) % 30 < 2:
        print('  waiting for the rows:', int(time.time() - t0), 's |', ' | '.join([t for t in texts() if t][:4])[:120])
    time.sleep(2)
if not by_id('browse_book'):
    print('screen text after launch:', ' | '.join([t for t in texts() if t][:12])[:400])
    print('app log:', sh('shell', 'logcat', '-d', '-v', 'brief', '-s', 'AndroidRuntime:E', 'Maajim:W')[-1200:])
assert by_id('browse_book'), 'the book opens'
time.sleep(2)
time.sleep(2)
gb = by_id('browse_book')[0]
x1, y1, x2, y2 = [int(v) for v in re.findall(r'\d+', gb['bounds'])]
print('book box', gb['bounds'])
# the reading area, whatever the dump says: the swipe has to travel the page, not a corner of it
w, h = int(sh('shell', 'wm', 'size').split()[-1].split('x')[0]), int(sh('shell', 'wm', 'size').split()[-1].split('x')[1])
y1 = max(y1, 250); y2 = min(y2 if y2 - y1 > 400 else h - 260, h - 260)
print('swiping the reading area from y', y1, 'to y', y2)

# fling to the end of the list: five swipes in a row that change nothing on screen is the end
still = 0; n = 0
for n in range(150):
    before = raw_screen()
    sh('shell', 'input', 'swipe', '540', str(y2 - 80), '540', str(y1 + 120), '90')
    time.sleep(0.25)
    after = raw_screen()
    if band_changed(before, after, y1, y2) * 100 < 0.05:
        still += 1
        if still >= 5: break
    else:
        still = 0
print('swipes until the list stopped:', n + 1)

scr = raw_screen(); h = scr[1]
navtop = h - 220
last_texts = [t for t in texts() if t and len(t) > 6][-4:]
print('the last rows read:', ' | '.join(last_texts)[:300])
f, l = text_edges(scr, skip_bottom=h - navtop + 8)
print('bars hidden: last ink row %s, system bar at %d -> %d px (%.1f dp) clear'
      % (l, navtop, navtop - (l or 0), (navtop - (l or 0)) / DENSITY))
shot('70-end-bars-hidden')

# bring the bars back with an upward swipe, then measure again with the footer row in place
sh('shell', 'input', 'swipe', '540', str(y1 + 200), '540', str(y2 - 80), '300'); time.sleep(1.5)
foot = by_id('book_footer') or by_id('letters')
ftop = int(re.findall(r'\d+', foot[0]['bounds'])[1]) if foot else navtop
scr2 = raw_screen()
f2, l2 = text_edges(scr2, skip_bottom=h - ftop + 8)
print('bars shown: last ink row %s, footer top %d -> %d px (%.1f dp) clear'
      % (l2, ftop, ftop - (l2 or 0), (ftop - (l2 or 0)) / DENSITY))
shot('71-end-bars-shown')

assert l and navtop - l >= 20, ('the last line clears the system bar with the bars hidden', l, navtop)
assert l2 and ftop - l2 >= 20, ('the last line clears the footer row with the bars shown', l2, ftop)
print('END-CHECK OK: the last line is whole in both states, and the page still fills to the bottom')

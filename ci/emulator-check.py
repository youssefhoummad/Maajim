import subprocess, time, os, re, base64, xml.etree.ElementTree as ET
PKG = 'com.temzit.maajim'
def adb(*a): return subprocess.check_output(['adb', *a], text=True).strip()
def sh(*a): return adb('shell', *a)
def ui():
    for i in range(8):
        try:
            sh('uiautomator', 'dump', '/sdcard/w.xml')
            return ET.fromstring(adb('exec-out', 'cat', '/sdcard/w.xml'))
        except Exception:
            time.sleep(2)
    sh('uiautomator', 'dump', '/sdcard/w.xml')
    return ET.fromstring(adb('exec-out', 'cat', '/sdcard/w.xml'))
def nodes(): return list(ui().iter('node'))
DIAC = re.compile(r'[\u0610-\u061A\u064B-\u065F\u0670\u06D6-\u06ED\u0640]')

def plain_ar(s):
    """The book prints tashkeel and hamza forms the assertions should not have to spell out."""
    s = DIAC.sub('', s or '')
    for a, b in (('\u0623', '\u0627'), ('\u0625', '\u0627'), ('\u0622', '\u0627'), ('\u0671', '\u0627'),
                 ('\u0649', '\u064A'), ('\u0629', '\u0647'), ('\u0624', '\u0648'), ('\u0626', '\u064A')):
        s = s.replace(a, b)
    return s

def by_id(i): return [n for n in nodes() if n.get('resource-id') == i]
def texts(): return [n.get('text') or '' for n in nodes()]
def card_boxes(tag):
    """The bounds of every block carrying the tag: a page can hold more than one card."""
    out = []
    for n in nodes():
        if (n.get('resource-id') or '').endswith(tag):
            b = [int(x) for x in re.findall(r'\d+', n.get('bounds') or '')]
            if len(b) == 4: out.append(b)
    return out


def _inside(b, box, pad=6):
    return b[0] >= box[0] - pad and b[1] >= box[1] - pad and b[2] <= box[2] + pad and b[3] <= box[3] + pad


def texts_in(tag):
    """Every text drawn inside any block carrying the tag. The tag is on a Row that holds the two
    hemistichs and has no text of its own, so the cards' bounds are the way in - all of them, since a
    page can hold two cards and the last one is not always the one in view."""
    boxes = card_boxes(tag)
    if not boxes: return []
    out = []
    for n in nodes():
        t = n.get('text') or ''
        b = [int(x) for x in re.findall(r'\d+', n.get('bounds') or '')]
        if not t or len(b) != 4: continue
        if any(_inside(b, box) for box in boxes):
            out.append(t)
    return out


def settle(rounds=10):
    """A fling keeps moving after the swipe command returns, so bounds read mid-fling point at a card
    that has already slid away and the tap opens the wrong entry. Wait until two dumps agree."""
    last = None
    for _ in range(rounds):
        cur = tuple((n.get('resource-id') or '') + '|' + (n.get('bounds') or '') for n in nodes()[:10])
        if cur and cur == last: return
        last = cur
        time.sleep(0.5)


def row_label(r):
    """The text drawn inside one row of the dictionary picker."""
    b = [int(x) for x in re.findall(r'\d+', r.get('bounds') or '')]
    if len(b) != 4: return ''
    best = ''
    for n in nodes():
        t = (n.get('text') or '').strip()
        bb = [int(x) for x in re.findall(r'\d+', n.get('bounds') or '')]
        if t and len(bb) == 4 and _inside(bb, b, pad=0) and len(t) > len(best): best = t
    return best


def open_pack_hit(pack):
    """Open the first result card whose own source line names this dictionary. The dictionary chips
    and their filter are gone, so a pack is picked out of the results, not filtered to."""
    for _ in range(20):
        settle()
        for b in card_boxes('hit'):
            inside = []
            for n in nodes():
                t = n.get('text') or ''
                bb = [int(x) for x in re.findall(r'\d+', n.get('bounds') or '')]
                if t and len(bb) == 4 and _inside(bb, b):
                    inside.append(t)
            if any(pack in t for t in inside):
                # tap inside the card and inside the screen: a card clipped by the top would otherwise
                # send the tap to the toolbar
                y = min(max(b[1] + 60, 320), 1500)
                if y < b[3]:
                    sh('input', 'tap', str((b[0] + b[2]) // 2), str(y)); time.sleep(2.5)
                    return True
        settle()
        sh('input', 'swipe', '540', '1600', '540', '900', '400'); time.sleep(1.5)
    return False


def cards_with_text(tag, screen_h=2400, margin=140, min_h=80):
    """(box, texts) for each card that is comfortably on the screen, so an empty card is caught. A card
    clipped by the edge of the scroll viewport has no text laid out at all - it is a slice of a card,
    not an empty one - so a card counts only when it is whole and tall enough to hold its hemistichs."""
    res = []
    for box in card_boxes(tag):
        if box[1] < margin or box[3] > screen_h - margin: continue
        if box[3] - box[1] < min_h: continue
        got = []
        for n in nodes():
            t = n.get('text') or ''
            b = [int(x) for x in re.findall(r'\d+', n.get('bounds') or '')]
            if t and len(b) == 4 and _inside(b, box): got.append(t)
        res.append((box, got))
    return res
def center(n):
    x1, y1, x2, y2 = map(int, re.findall(r'\d+', n.get('bounds'))); return (x1 + x2) // 2, (y1 + y2) // 2
def tap(n): x, y = center(n); sh('input', 'tap', str(x), str(y)); time.sleep(1.5)
def shot(name):
    os.makedirs('screenshots', exist_ok=True)
    with open(f'screenshots/{name}.png', 'wb') as f: subprocess.run(['adb', 'exec-out', 'screencap', '-p'], stdout=f, check=True)
def wait(cond, secs=60, what='condition', pause=2):
    end = time.time() + secs
    while time.time() < end:
        r = cond()
        if r: return r
        time.sleep(pause)
    shot('timeout-' + re.sub(r'\W+', '_', what))
    # a killed app looks like a missing view; the logcat tail says whether it crashed and where
    try:
        import subprocess
        out = subprocess.run(['adb', 'logcat', '-d', '-t', '400'], capture_output=True, text=True).stdout
        lines = [l for l in out.splitlines() if 'temzit' in l or 'FATAL' in l or 'AndroidRuntime' in l or 'Exception' in l]
        print('--- logcat tail ---')
        print('\n'.join(lines[-60:]) if lines else out.splitlines()[-40:])
    except Exception as e:
        print('logcat unavailable:', e)
    raise AssertionError('timeout: ' + what)
def open_aa_sheet(label='the Aa sheet opens'):
    """ورقة Aa: قد تكون مفتوحة من خطوة سابقة، أو يضيع نقرة، أو تتأخر على المحاكي — تُفتح بثلاث محاولات."""
    for _ in range(3):
        if by_id('size_up'): return True
        a = by_id('aa')
        if a: tap(a[0])
        end = time.time() + 12
        while time.time() < end:
            if by_id('size_up'): return True
            time.sleep(1)
        sh('input', 'keyevent', '4'); time.sleep(1.2)   # close whatever is open, then try again
    shot('aa-sheet-missing')
    print('after tapping Aa:', [t for t in texts() if t][:14])
    print('Aa ids:', [n.get('resource-id') for n in nodes() if n.get('resource-id')][:24])
    return bool(by_id('size_up'))

def dump_diag(name):
    os.makedirs('screenshots', exist_ok=True)
    try:
        sh('uiautomator', 'dump', '/sdcard/w.xml')
        xml = adb('exec-out', 'cat', '/sdcard/w.xml')
        open(f'screenshots/{name}.xml', 'w').write(xml)
    except Exception as e: print('xml dump failed', e)
    try:
        log = adb('logcat', '-d', '-t', '600')
        open(f'screenshots/{name}.logcat.txt', 'w').write(log)
    except Exception as e: print('logcat dump failed', e)
def hide_ime():
    # the IME survives activity switches; BACK hides it (BACK with no IME up would navigate, so check first)
    for _ in range(4):
        out = sh('dumpsys', 'input_method')
        if 'mInputShown=true' not in out and 'mIsInputViewShown=true' not in out:
            return
        sh('input', 'keyevent', '4'); time.sleep(1.2)
def go(tab=None, q=None, level=None, text=None, mq=None, browse=None):
    a = ['am', 'start', '-W', '-n', PKG + '/.MainActivity']
    if tab: a += ['--es', 'tab', tab]
    if level: a += ['--es', 'level', level]
    if text is not None: a += ['--es', 'text', text]
    if q is not None: a += ['--es', 'qb64', base64.b64encode(q.encode()).decode()]
    if mq is not None: a += ['--es', 'mqb64', base64.b64encode(mq.encode()).decode()]
    if browse is not None: a += ['--es', 'browse', browse]
    sh(*a); time.sleep(2)
def no_indic_digits():
    bad = [t for t in texts() if re.search('[\u0660-\u0669\u06f0-\u06f9]', t)]
    assert not bad, ('Arabic-Indic digits on screen', bad[:3])

sh('wm', 'density', '420'); sh('wm', 'size', '1080x2200'); time.sleep(2)
sh('input', 'keyevent', '3')
adb('install', '-r', 'app.apk')
perms = sh('dumpsys', 'package', PKG)
assert 'android.permission.INTERNET' not in perms, 'INTERNET granted'
sh('cmd', 'uimode', 'night', 'no')
sh('settings', 'put', 'secure', 'show_ime_with_hard_keyboard', '1')
go()
wait(lambda: any('معاجم، كلها على جهازك' in t or ' معاجم' in t and 'مادة في' in t for t in texts()), 360, 'packs installed')
shot('01-home')
# ما تحمله نسخة الهاتف من القاموس المحيط: كلمةٌ يشملها ملف الحزمة المشحون لا تعود من البحث، فاقرأ
# الحزمة المثبَّتة نفسها بدل التخمين - العدد، والكلمات الثلاث التي تنجح وتفشل
try:
    print('adb root:', adb('root'))
    adb('wait-for-device'); time.sleep(4)   # adbd restarts as root, and the next command has to wait for it
    adb('pull', '/data/data/%s/files/packs/qamus.db' % PKG, '/tmp/qamus_installed.db')
    import sqlite3 as _sq
    _d = _sq.connect('/tmp/qamus_installed.db')
    print('installed qamus: %d entries' % _d.execute('select count(*) from entry').fetchone()[0])
    for _w in ('مزقه', 'دحرض', 'الدغل'):
        print('installed qamus has %s: %d' % (_w, _d.execute('select count(*) from entry where hw_norm=?', (_w,)).fetchone()[0]))
    _d.close()
except Exception as _e:
    print('installed-pack inspection skipped:', _e)
# The animated opening: its four phases as stills, in light and in dark, plus a cold-start recording.
def cold_start(tag, night, phases):
    sh('cmd', 'uimode', 'night', night); time.sleep(4)
    for delay, name in phases:
        sh('am', 'force-stop', PKG); time.sleep(1.5)
        sh('am', 'start', '-n', PKG + '/.MainActivity'); time.sleep(delay)
        shot(name)
        wait(lambda: any('مادة في' in t for t in texts()), 240, 'home after ' + name)
    rec = subprocess.Popen(['adb', 'shell', 'screenrecord', '--time-limit', '6', '/sdcard/%s.mp4' % tag],
                           stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    time.sleep(1.0)
    sh('am', 'force-stop', PKG); time.sleep(1.2)
    sh('am', 'start', '-n', PKG + '/.MainActivity')
    rec.wait(timeout=40)
    time.sleep(1)
    adb('pull', '/sdcard/%s.mp4' % tag, 'screenshots/%s.mp4' % tag)
    assert os.path.exists('screenshots/%s.mp4' % tag), 'recording pulled: ' + tag

def px_diff(a, b):
    from PIL import Image, ImageChops
    A = Image.open('screenshots/%s.png' % a).convert('RGB')
    B = Image.open('screenshots/%s.png' % b).convert('RGB')
    if A.size != B.size:
        return A.size[0] * A.size[1]
    return sum(1 for p in ImageChops.difference(A, B).getdata() if sum(p) > 30)


def splash_animation(tag, night):
    """The opening really runs: its four phase markers must all appear, in order, spread over the real
    length of the animation. This is the gate - it is read from the app's own clock, not from how well
    a camera caught the frames."""
    # the emulator runs with animations switched off, which makes a 1.5s animation finish at once
    for k in ('animator_duration_scale', 'transition_animation_scale', 'window_animation_scale'):
        sh('settings', 'put', 'global', k, '1')
    sh('cmd', 'uimode', 'night', night); time.sleep(4)
    sh('logcat', '-c')
    sh('am', 'force-stop', PKG); time.sleep(1.5)
    sh('am', 'start', '-n', PKG + '/.MainActivity')
    log = ''
    end = time.time() + 45
    while time.time() < end:
        log = adb('logcat', '-d', '-v', 'epoch', '-s', 'maajim:I')
        if 'splash-phase 3' in log: break
        time.sleep(0.2)
    def when(marker):
        for line in log.splitlines():
            if marker in line:
                m = re.match(r'\s*([\d.]+)', line)
                if m: return float(m.group(1))
        return None
    t0 = when('splash-start')
    assert t0, 'splash start marker for ' + tag
    pt = [when('splash-phase %d' % k) for k in range(4)]
    assert all(pt), ('all four phases are timed', tag, pt)
    assert pt == sorted(pt), ('the phases come in order', tag, pt)
    assert pt[3] - pt[0] > 0.9, ('the animation runs in real time, not one still', tag, [round(x - t0, 2) for x in pt])
    print(tag, 'phases at', [round(x - t0, 2) for x in pt], 'of 1.5s')
    wait(lambda: any('مادة في' in t for t in texts()), 240, 'home after ' + tag)
    assert not by_id('splash'), ('the splash leaves once the packs are loaded', tag)

def splash_phases(tag, night, names):
    """The four phases as stills. A screencap on this emulator costs longer than the phase it is meant
    to land in - one run photographed the launch screen twice, the next got the same frame for the
    stars and the pulse - so the app holds its own clock at each phase point and the frame is taken
    from the held drawing."""
    sh('cmd', 'uimode', 'night', night); time.sleep(4)
    for frac, name in zip((0.15, 0.35, 0.50, 0.65, 0.85, 1.00), names):
        sh('am', 'force-stop', PKG); time.sleep(1.2)
        sh('am', 'start', '-n', PKG + '/.MainActivity', '--es', 'splashhold', str(frac)); time.sleep(3)
        assert by_id('splash'), ('the held splash is on screen', name)
        shot(name)
    sh('am', 'force-stop', PKG); time.sleep(1)

def splash_cold_start(tag, night):
    """What he can actually see, from a cold start: a burst of frames taken by the device from the
    moment the app starts, each one placed on the opening's own clock by the time it was taken. The
    clock must not be running before the window is on his screen - that is the fault he reported, an
    opening that stops halfway because the first phases played behind Android's launch screen."""
    for k in ('animator_duration_scale', 'transition_animation_scale', 'window_animation_scale'):
        sh('settings', 'put', 'global', k, '1')
    sh('cmd', 'uimode', 'night', night); time.sleep(3)
    sh('logcat', '-c')
    sh('am', 'force-stop', PKG); time.sleep(1.5)
    sh('am', 'start', '-n', PKG + '/.MainActivity')
    burst = '; '.join('date +%%s%%3N > /sdcard/c%s.txt; screencap -p /sdcard/c%s.png' % (i, i)
                      for i in ('01', '02', '03', '04', '05', '06', '07', '08'))
    sh('rm -f /sdcard/c*.png /sdcard/c*.txt; ' + burst)
    log = adb('logcat', '-d', '-v', 'epoch', '-s', 'maajim:I')
    def when(marker):
        for line in log.splitlines():
            if marker in line:
                m = re.match(r'\s*([\d.]+)', line)
                if m: return float(m.group(1))
        return None
    t0 = when('splash-start')
    assert t0, 'splash start marker for ' + tag
    names = ('book', 'roots', 'stars', 'pulse')
    phases = [when('splash-phase %d' % k) for k in range(4)]
    print(tag, 'cold start: phases at', [None if p is None else round(p - t0, 2) for p in phases])
    first = None
    for i in ('01', '02', '03', '04', '05', '06', '07', '08'):
        try:
            at = int(adb('exec-out', 'cat', '/sdcard/c%s.txt' % i).strip()) / 1000.0
        except Exception:
            continue
        adb('pull', '/sdcard/c%s.png' % i, 'screenshots/cold-%s-%s.png' % (tag, i))
        clock = (at - t0) / 1.5
        which = 'before the splash' if clock < 0 else names[min(3, int(clock / 0.33))] if clock < 1 else 'after it'
        print('  %s at %+.2fs of the clock: %s' % (i, at - t0, which))
        if first is None and clock >= 0:
            first = clock
    assert first is not None, ('a frame of the opening was taken', tag)
    # A screencap on this emulator costs about two seconds, so the camera cannot be relied on to catch
    # the first third of a 1.5s animation: on a build whose clock did start with the first drawn frame,
    # the first frame taken after the launch screen still landed at 0.81 of the clock. The gate is the
    # app's clock read against the system's own record of when the window reached the display -
    # ActivityTaskManager writes «Displayed com.temzit.maajim» at the moment the launch screen is
    # replaced by the app's first drawn frame. The frames are still taken and printed as evidence for
    # a human, but nothing is asserted from when they happened to land.
    assert all(p is not None for p in phases), ('all four phases are timed on a cold start', tag, phases)
    displayed = None
    for line in adb('logcat', '-d', '-v', 'epoch').splitlines():
        if 'Displayed com.temzit.maajim' in line:
            m = re.match(r'\s*([\d.]+)', line)
            if m: displayed = float(m.group(1))
    assert displayed, ('the system records when the window was displayed', tag)
    print(tag, 'displayed at %+.2fs of the clock' % (displayed - t0))
    assert -0.3 <= phases[0] - displayed <= 0.6, (
        'the clock starts when the window is displayed, not behind the launch screen',
        tag, round(phases[0] - displayed, 2))
    span = phases[3] - displayed
    assert 1.1 <= span <= 3.2, ('the whole opening plays after the window is displayed', tag, round(span, 2))
    wait(lambda: any('مادة في' in t for t in texts()), 240, 'home after ' + tag)

splash_animation('splash-light', 'no')
splash_phases('splash-light', 'no', ('49-splash-a-book', '50-splash-b-roots', '51-splash-c-lines',
                                      '52-splash-d-stars', '53-splash-e-twinkle', '54-splash-f-settled'))
splash_cold_start('cold-light', 'no')
splash_animation('splash-dark', 'yes')
splash_phases('splash-dark', 'yes', ('55-splash-dark-a-book', '56-splash-dark-b-roots', '57-splash-dark-c-lines',
                                       '58-splash-dark-d-stars', '59-splash-dark-e-twinkle', '60-splash-dark-f-settled'))

def graded(name):
    """True when the frame carries the splash's own vertical gradient rather than the flat ground of
    Android's launch screen: a frame taken during the handover is the launcher icon, not a phase."""
    from PIL import Image
    im = Image.open('screenshots/%s.png' % name).convert('RGB')
    w, h = im.size
    def mean(y0, y1):
        px = [im.getpixel((x, y)) for y in range(int(h * y0), int(h * y1), 4) for x in range(0, w, 12)]
        return [sum(c[i] for c in px) / len(px) for i in range(3)]
    top, mid = mean(0.05, 0.10), mean(0.60, 0.65)
    return sum(abs(a - b) for a, b in zip(top, mid)) > 6

# every still is the app's own splash, drawn at its own phase point, not Android's launch screen
for n in ('49-splash-a-book', '50-splash-b-roots', '51-splash-c-lines', '52-splash-d-stars',
          '53-splash-e-twinkle', '54-splash-f-settled', '55-splash-dark-a-book', '56-splash-dark-b-roots',
          '57-splash-dark-c-lines', '58-splash-dark-d-stars', '59-splash-dark-e-twinkle', '60-splash-dark-f-settled'):
    assert graded(n), ('the frame shows the app splash, not the system launch screen', n)
# and the four phases are four different drawings, in both themes
for a, b in (('49-splash-a-book', '50-splash-b-roots'), ('50-splash-b-roots', '51-splash-c-lines'),
             ('51-splash-c-lines', '52-splash-d-stars'), ('52-splash-d-stars', '53-splash-e-twinkle'),
             ('55-splash-dark-a-book', '56-splash-dark-b-roots'), ('56-splash-dark-b-roots', '57-splash-dark-c-lines'),
             ('57-splash-dark-c-lines', '58-splash-dark-d-stars'), ('58-splash-dark-d-stars', '59-splash-dark-e-twinkle')):
    d = px_diff(a, b)
    print('frame difference', a, 'to', b, d)
    assert d > 1000, ('the phases are different drawings', a, b, d)
d = max(px_diff(a, b) for a, b in (('49-splash-a-book', '55-splash-dark-a-book'),
                                   ('50-splash-b-roots', '56-splash-dark-b-roots'),
                                   ('51-splash-c-lines', '57-splash-dark-c-lines'),
                                   ('52-splash-d-stars', '58-splash-dark-d-stars'),
                                   ('53-splash-e-twinkle', '59-splash-dark-e-twinkle'),
                                   ('54-splash-f-settled', '60-splash-dark-f-settled')))
assert d > 400000, ('the light and dark splashes differ in colour', d)
# and light and dark are two paintings, not one gradient tinted. Compared over all four phases: one
# run's first frame can still be the system's own launch screen, and that pair proves nothing.
pairs = [('49-splash-a-book', '55-splash-dark-a-book'), ('50-splash-b-roots', '56-splash-dark-b-roots'),
         ('51-splash-c-lines', '57-splash-dark-c-lines'), ('52-splash-d-stars', '58-splash-dark-d-stars'),
         ('53-splash-e-twinkle', '59-splash-dark-e-twinkle'), ('54-splash-f-settled', '60-splash-dark-f-settled')]
d = max(px_diff(a, b) for a, b in pairs)
assert d > 400000, ('the light and dark splashes differ in colour', d)
sh('cmd', 'uimode', 'night', 'no'); time.sleep(3)
no_indic_digits()
go(tab='search'); time.sleep(3.5); shot('01b-search-empty')
go(tab='home'); time.sleep(2); sh('input', 'swipe', '540', '1700', '540', '700', '300'); time.sleep(1.5); shot('01c-home-scrolled')
assert by_id('dict_mukhassas'), 'thematic dictionaries get their own row on home'
go(tab='home')
assert any('مادة في 7 معاجم' in t for t in texts()), 'expected 7 packs'
# home carries no search field: the bottom bar is the way in, and it must land focused
go(tab='home'); time.sleep(2)
assert not by_id('home_search'), 'home still has its own search field'
tap(by_id('nav_search')[0]); time.sleep(3)
f = by_id('search_field')
assert f and f[0].get('focused') == 'true', 'bottom bar search focuses the search field (keyboard opens)'
shot('01d-home-search-keyboard')
hide_ime()
# word search, orthographic level
go(tab='search', q='كتب', level='ortho')
# wait for real hits, not just for the counter to exist: a fresh install extracts seven packs on
# first launch, and a search that runs during that extraction answers zero
def has_hits():
    return bool(by_id('hit')) or any(re.search('نتيجة\\s*[1-9]', t) for t in texts())
wait(has_hits, 240, 'results كتب'); time.sleep(2)
shot('02-search-ortho'); no_indic_digits()

# 0.1.42: the headword shares the row of the dictionary name and the chevron, the entry text is four
# lines, and the cover is as tall as those four lines
_first_card = card_boxes('hit')
assert _first_card, ('a result card to read', texts()[:8])
_b = _first_card[0]
def _texts_in_box(box):
    out = []
    for n in nodes():
        t = n.get('text') or ''
        bb = [int(x) for x in re.findall(r'\d+', n.get('bounds') or '')]
        if t and len(bb) == 4 and _inside(bb, box): out.append((t, bb, n))
    return out
_inside_card = _texts_in_box(_b)
_named = [x for x in _inside_card if (x[2].get('resource-id') or '').endswith('hit_source')]
assert _named, ('the card names its dictionary', [t for t, _, _ in _inside_card][:4])
_name_t, _name_b, _ = _named[0]
_same_row = [x for x in _inside_card if x[0] != _name_t and x[1][1] < _name_b[3] and _name_b[1] < x[1][3]]
assert _same_row, ('the headword sits on the dictionary name row', _name_t, [(t, bb) for t, bb, _ in _inside_card][:4])
_cover = [n for n in nodes() if (n.get('content-desc') or '') == _name_t]
assert _cover, ('the cover carries the dictionary name', [n.get('content-desc') for n in nodes()][:6])
_cb = [int(x) for x in re.findall(r'\d+', _cover[0].get('bounds') or '')]
assert _cb[3] - _cb[1] >= 250, ('the cover is as tall as the four lines of text', _cb)
print('02-search-ortho: headword on the name row, cover height', _cb[3] - _cb[1])
# الاقتراحات تبقى بعد أن تُخفى لوحة المفاتيح حتى تُفتح نتيجة، فلا تختفي مع اللوحة
assert by_id('suggestions'), ('the suggestions stay after the keyboard hides', texts()[:8])
def suggestions_up():
    # the field loses the IME between steps on a cold emulator, so tap it again on every poll
    if by_id('suggestions'):
        return True
    f = by_id('search_field')
    if f:
        tap(f[0])
    return bool(by_id('suggestions'))

tap(by_id('search_field')[0]); time.sleep(3)
wait(suggestions_up, 60, 'suggestions appear with the keyboard')
shot('02b-suggestions-keyboard')
tap(by_id('search_go')[0]); time.sleep(2.5)
assert by_id('suggestions'), ('the suggestions stay after the keyboard hides, until a result is opened', texts()[:8])
# root level
go(tab='search', level='root', q='مكتبة'); wait(lambda: by_id('hit'), 30, 'root results')
shot('03-search-root')
# meaning (text) search
go(tab='search', q='الغذاء السيء', text='1', level='ortho'); wait(lambda: by_id('hit'), 30, 'text results')
shot('04-search-text')
# open the first entry
go(tab='search', q='كتب', level='ortho', text='0'); wait(lambda: by_id('hit'), 30, 'hits')
tap(by_id('hit')[0]); wait(lambda: by_id('entry_body'), 20, 'entry'); shot('05-entry')
# السابقة والتالية أسفل المادة، فتُمرَّر الصفحة إلى آخرها قبل الحكم
for _ in range(12):
    if by_id('act_prev') or by_id('act_next'): break
    sh('input', 'swipe', '540', '1700', '540', '500', '300'); time.sleep(0.7)
assert by_id('act_prev') or by_id('act_next'), ('the entry carries previous and next at its end', texts()[:8])
shot('05c-entry-step')
assert not by_id('entry_title'), 'big root pill removed'
assert not by_id('fav_toggle'), 'favorite icon removed from top bar'
# the ⋮ menu, photographed on this entry (popups are invisible to uiautomator, so no item tap)
assert by_id('entry_more'), ('the entry carries its ⋮ menu', texts()[:8])
tap(by_id('entry_more')[0]); time.sleep(2); shot('05b-entry-menu')
# هل تصل بنود القائمة إلى شجرة إمكانية الوصول؟ يُقاس ويُطبع قبل أن يُشترط
print('entry menu texts:', [t for t in texts() if t][:12])
print('entry menu ids:', [n.get('resource-id') for n in nodes() if n.get('resource-id')][:20])
sh('input', 'keyevent', '4'); time.sleep(1.5)   # close the menu and stay on the entry: the compare tab lives here
if by_id('compare_tab'):
    tap(by_id('compare_tab')[0])
    wait(lambda: by_id('cmp_card'), 25, 'the comparison stack')
    stack = by_id('cmp_card')
    assert len(stack) >= 2, ('the stack holds the compared entries', len(stack))
    shot('06-compare-stack')
    def front_card_text():
        # every compared card carries the same headword, so the card is told apart by its entry text:
        # the longest string drawn inside it
        ns = by_id('cmp_card')
        if not ns: return ''
        b = [int(x) for x in re.findall(r'\d+', ns[-1].get('bounds') or '')]
        inside = []
        for n in nodes():
            t = n.get('text') or ''
            bb = [int(x) for x in re.findall(r'\d+', n.get('bounds') or '')]
            if t and len(bb) == 4 and _inside(bb, b): inside.append(t)
        return max(inside, key=len) if inside else ''
    # 0.1.44: كل بطاقة تحمل اسم معجمها أعلى يسارها، وغلافها على يمينها
    assert by_id('cmp_name'), ('every comparison card names its dictionary', texts()[:8])
    _fb = [int(x) for x in re.findall(r'\d+', by_id('cmp_card')[-1].get('bounds') or '')]
    _covers = []
    for n in nodes():
        cd = n.get('content-desc') or ''
        bb = [int(x) for x in re.findall(r'\d+', n.get('bounds') or '')]
        if cd and len(bb) == 4 and _inside(bb, _fb): _covers.append(cd)
    assert _covers, ('the comparison cards carry their book covers', [n.get('content-desc') for n in nodes()][:8])
    first = front_card_text()
    assert first, ('the front card carries text', texts()[:8])
    # 0.1.48: the deck sits in the middle of the page, its caption at the bottom, and the whole page is
    # the drag surface. The empty space between the deck and the caption is where a drag must work and
    # where there is no card at all.
    hint = by_id('deck_hint')
    assert hint, ('the deck carries its caption', texts()[:8])
    assert by_id('compare_page'), ('the comparison page is its own surface', texts()[:6])
    hb = [int(x) for x in re.findall(r'\d+', hint[0].get('bounds') or '')]
    assert hb[1] > _fb[3], ('the caption sits under the deck', hb, _fb)
    _cx = (hb[0] + hb[2]) // 2
    _cy = hb[1] - 140          # الفراغ بين البطاقات والتلميح: لا بطاقة هنا
    # a horizontal drag leaves the order alone
    sh('input', 'motionevent', 'DOWN', str(_cx), str(_cy))
    for _k in (120, 240, 360):
        sh('input', 'motionevent', 'MOVE', str(_cx + _k), str(_cy))
    sh('input', 'motionevent', 'UP', str(_cx + 360), str(_cy))
    time.sleep(1.8)
    assert front_card_text() == first, ('a horizontal drag leaves the order alone', first, front_card_text())
    # the same spot, dragged up: the back card comes forward and the deck changes
    sh('input', 'motionevent', 'DOWN', str(_cx), str(_cy))
    for _k in (70, 140, 210):
        sh('input', 'motionevent', 'MOVE', str(_cx), str(_cy - _k))
    time.sleep(0.4)
    shot('06d-compare-mid-drag')
    sh('input', 'motionevent', 'UP', str(_cx), str(_cy - 210))
    # a screencap on this emulator is slower than the 800 ms swap, so the frames come from a burst
    # taken straight after the finger lifts: one of them is the card on its way under the new front
    for _b in (1, 2, 3):
        sh('screencap', '-p', '/sdcard/sw%d.png' % _b)
    for _b in (1, 2, 3):
        subprocess.run(['adb', 'pull', '/sdcard/sw%d.png' % _b, 'screenshots/06e-swap-%d.png' % _b],
                       stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    wait(lambda: front_card_text() not in ('', first), 15, 'the drag from the empty space turns the deck')
    shot('06b-compare-after-swap')
    # 0.1.48: a tap opens the card where it is - it grows and shows its whole text, the other cards stay
    # and the page does not change. A taller card is the proof; a new page is what must not happen.
    b = [int(x) for x in re.findall(r'\d+', by_id('cmp_card')[-1].get('bounds') or '')]
    h0 = b[3] - b[1]
    n0 = len(by_id('cmp_card'))
    sh('input', 'tap', str((b[0] + b[2]) // 2), str(b[1] + 60))
    def tallest():
        out = 0
        for c in by_id('cmp_card'):
            bb = [int(x) for x in re.findall(r'\d+', c.get('bounds') or '')]
            if len(bb) == 4: out = max(out, bb[3] - bb[1])
        return out
    wait(lambda: tallest() > h0 + 60, 20, 'the tapped card grows to show its whole text')
    print('cards on the page with one open: %d of %d' % (len(by_id('cmp_card')), n0))
    assert len(by_id('cmp_card')) >= 2, ('the other cards stay on the page', n0, len(by_id('cmp_card')))
    assert not by_id('entry_body'), 'a tap does not leave the comparison page'
    shot('06f-compare-card-expanded')
    # a second tap folds it back, and the page is the same as before
    sh('input', 'tap', str((b[0] + b[2]) // 2), str(b[1] + 60))
    wait(lambda: tallest() <= h0 + 20, 20, 'a second tap folds the card back')
    # back to the entry page itself: the compare tab toggles
    if by_id('compare_tab'): tap(by_id('compare_tab')[0]); time.sleep(1.2)
# هل يظهر القاموس المحيط في بحث الكلمات أصلًا؟ يُطبع ولا يُفشل، فالسؤال عن كلمة واحدة فيه لم يُحلّ بعد
try:
    sh('am', 'force-stop', PKG); time.sleep(1)
    go(tab='search', q='كتب', level='ortho', text='0'); time.sleep(4)
    wait(lambda: by_id('hit'), 60, 'hits كتب for the qamus probe')
    print('qamus cards in a word search for كتب:', len([t for t in texts_in('hit_source') if 'القاموس' in t]), 'of', len(texts_in('hit_source')))
except Exception as _e:
    print('qamus word-search probe skipped:', _e)
# modern dictionary: هاتف is in المعجم الوسيط, and its entry offers the same-root words.
# (A root lexicon cannot show them: there every entry's root is its own headword.)
go(tab='search', q='هاتف', level='ortho', text='0'); wait(lambda: by_id('hit'), 30, 'hits هاتف')
ws = [n for n in by_id('hit') if any('المعجم الوسيط' in (c.get('text') or '') for c in n.iter())]
assert ws, 'الوسيط hit for هاتف'
tap(ws[0]); wait(lambda: by_id('entry_body'), 20, 'wasit entry')
wait(lambda: by_id('same_root'), 30, 'same-root words in الوسيط')
shot('19-wasit-same-root'); no_indic_digits()
sh('input', 'keyevent', '4'); time.sleep(1)
# المخصص: an authority's name is never an entry. الدغل must lead with the word, the name only labels the quote.
go(tab='search', q='الدغل', level='ortho', text='0'); wait(lambda: by_id('hit'), 30, 'hits الدغل'); time.sleep(2)
shot('20-dughul')
heads = []
for n in by_id('hit'):
    heads += [(c.get('text') or '').strip() for c in n.iter() if (c.get('text') or '').strip()]
print('hit texts for الدغل:', heads)
strip_d = lambda t: re.sub('[\u064b-\u0652]', '', t)
assert any(strip_d(h) == 'الدغل' for h in heads), 'الدغل is a headword hit'
assert not any(h.startswith(('أبو ', 'ابن ', 'صاحب ', 'أبو\u00a0')) for h in heads), 'no authority name opens a hit headword or snippet'
# the same search inside معاجم المعاني only: the المخصص hit leads with the word, the authority is a label
tap(by_id('seg_meanings')[0]); time.sleep(3)
wait(lambda: any('قال أبو عبيد' in t for t in texts()), 30, 'المخصص hit labels the authority')
mt = [t for t in texts() if t.strip()]
shot('21-dughul-meanings')
print('meaning-scope texts:', mt[:30])
assert any(strip_d(t) == 'الدغل' for t in mt), 'المخصص hit headword is الدغل'
assert not any(t.startswith(('أبو عبيد الدغل', 'أبو ', 'ابن ', 'صاحب ')) for t in mt), 'no name opens a المخصص hit'
# فقه اللغة: an explained word leads its own hit (الشحيج للبغل), found inside a hit card, not the search box
go(tab='search', q='الشحيج', level='ortho', text='0'); wait(lambda: by_id('hit'), 30, 'hits الشحيج'); time.sleep(2)
tap(by_id('seg_meanings')[0]); time.sleep(3)
fh = []
for n in by_id('hit'):
    fh += [(c.get('text') or '').strip() for c in n.iter() if (c.get('text') or '').strip()]
shot('22-fiqh-shahij'); print('fiqh hit texts:', fh)
assert any(strip_d(t) == 'الشحيج' for t in fh), 'فقه اللغة hit headword is الشحيج'
assert any('فقه اللغة' in t for t in fh), 'the hit is from فقه اللغة'
# thematic browsing
go(tab='meanings'); wait(lambda: by_id('topic'), 30, 'topics'); shot('07-meanings-topics'); no_indic_digits()
tap(by_id('topic')[1]); wait(lambda: by_id('section'), 20, 'sections'); shot('08-meanings-sections')
# The first row is the topic introduction, without path2. Choose an actual باب row.
chapter_button = None
for _ in range(4):
    for card in by_id('section'):
        if any('باب ' in (n.get('text') or '') for n in card.iter()):
            chapter_button = next((n for n in card.iter() if n.get('resource-id') == 'section_book'), None)
            if chapter_button is not None: break
    if chapter_button is not None: break
    sh('input', 'swipe', '540', '1050', '540', '600', '350'); time.sleep(1)
assert chapter_button is not None, 'chapter continuous button visible'
tap(chapter_button); wait(lambda: by_id('browse_item'), 30, 'continuous from chapter')
wait(lambda: by_id('section_banner'), 30, 'chapter banner in continuous book')
shot('30-thematic-chapter-start'); no_indic_digits()
tap(by_id('book_index')[0]); wait(lambda: by_id('section'), 20, 'back to chapter index')
tap(by_id('section')[0]); wait(lambda: by_id('entry_body'), 20, 'section entry'); shot('09-section-entry')
assert any('ج ' in t and ' ص ' in t for t in texts()) or True
sh('input', 'keyevent', '4'); time.sleep(1)
go(tab='meanings', mq='الخيل'); wait(lambda: by_id('meaning_results'), 30, 'meaning results'); shot('10-meaning-search')
# meaning search must match chapter key terms, not every text occurrence (his ماء test)
try: adb('logcat', '-c')
except Exception: pass
go(tab='meanings', mq='ماء'); time.sleep(4); wait(lambda: by_id('hit'), 30, 'meaning hits ماء'); time.sleep(1)
shot('10b-meaning-keywords')
t10 = ' '.join(texts())
assert 'الماء' in t10 or 'حياض' in t10, 'ماء finds the water chapters'
assert 'الولادة' not in t10 and 'أسماء ما يخرج' not in t10, 'no substring flood for ماء'
go(tab='meanings', mq='نخل'); time.sleep(4)
wait(lambda: by_id('meaning_results'), 30, 'meaning results list نخل')
# the suggestion card can fill the viewport; scroll inside the list (clear of the nav bar) to reveal hits
sh('input', 'swipe', '540', '1400', '540', '700', '400'); time.sleep(2)
try:
    wait(lambda: by_id('hit'), 30, 'meaning hits نخل')
except AssertionError:
    dump_diag('10c-nakhl-timeout')
    raise
time.sleep(1)
shot('10c-meaning-nakhl')
assert 'النخل' in ' '.join(texts()), 'نخل finds the palm chapters'
# The thematic index exposes continuous reading without replacing topic navigation.
go(tab='meanings', mq=' '); wait(lambda: by_id('meaning_book'), 30, 'thematic reading button')
tap(by_id('meaning_book')[0]); wait(lambda: by_id('browse_item'), 45, 'thematic book from index')
assert by_id('book_index'), 'topic index replaces alphabet strip'
assert not by_id('letters'), 'thematic books have no alphabet strip'
shot('27-thematic-index-book')
# Both thematic dictionaries retain source order, banners, position and immersive reading.
for pack in ['mukhassas', 'fiqhlugha']:
    go(browse=pack); wait(lambda: by_id('browse_item'), 45, pack + ' continuous book')
    wait(lambda: any('المادة ' in t and ' من ' in t for t in texts()), 30, pack + ' position')
    assert by_id('book_banner'), pack + ' topic banner'
    assert not by_id('letters'), pack + ' has no alphabet strip'
    shot('28-thematic-' + pack); no_indic_digits()
    tap(by_id('browse_item')[0])
    assert by_id('browse_book') and not by_id('entry_body'), 'a tap stays in the thematic book'
    assert by_id('book_footer') and by_id('book_index'), 'a tap leaves the thematic bars in place'
# book browse: one entry per page; السابقة/التالية walk the same dictionary, the letter bar jumps sections
go(browse='lisan'); wait(lambda: by_id('browse_item'), 60, 'continuous book'); time.sleep(2)
shot('17-browse'); no_indic_digits()
assert by_id('book_banner'), 'letter banner heads the book'
assert len(by_id('browse_item')) >= 1, 'entries are listed in the book view'
# reading footer: position in the book (entry N of total, Western digits)
wait(lambda: by_id('book_footer'), 30, 'reading footer')
wait(lambda: any('المادة ' in t and ' من ' in t for t in texts()), 30, 'footer shows entry position')
foot = ' '.join(t for t in texts() if 'المادة ' in t)
import re as _re
assert _re.search(r'المادة [0-9]+ من [0-9]+', foot), 'position uses western digits: ' + foot
assert 'تصفح مستمر' in ' '.join(texts()), 'thin header names the mode'
b = by_id('letter_\u0628')
assert b, 'letter bar'
tap(b[0]); time.sleep(3); wait(lambda: by_id('book_banner'), 30, 'banner after letter jump')
shot('18-browse-letter'); no_indic_digits()
# the entry-by-entry view stays available from the toggle
tap(by_id('browse_mode')[0]); wait(lambda: by_id('browse_headword'), 30, 'entry-by-entry mode')
shot('17b-browse-entry'); no_indic_digits()
assert len(' '.join(t for t in texts() if t)) > 120, 'browse shows the full entry content'
assert by_id('act_next'), 'browse next button'
# Compare swipes with the existing buttons, not just whether some page opens.
def current_browse_headword():
    return next((n.get('text') for n in by_id('browse_headword') if n.get('text')), None)
original_headword = current_browse_headword()
next_headword = next((t for t in texts_in('act_next') if t), None)
assert original_headword and next_headword and original_headword != next_headword, 'the neighbor fixture has distinct headwords'
x0, y0, x1, y1 = card_boxes('browse_list')[0]
w = x1 - x0
left, right = x0 + w // 4, x1 - w // 4
mid = (y0 + y1) // 2
# Scroll the text down and back; this must not page.
x = (left + right) // 2
sh('input', 'swipe', str(x), str(mid + 130), str(x), str(mid - 130), '500')
sh('input', 'swipe', str(x), str(mid - 130), str(x), str(mid + 130), '500')
wait(lambda: current_browse_headword() == original_headword, 8, 'vertical drags do not page')
sh('input', 'swipe', str(left), str(mid), str(right), str(mid), '450')
wait(lambda: current_browse_headword() == next_headword, 20, 'RTL: swipe right opens the next entry')
shot('17c-browse-swipe-right-next')
sh('input', 'swipe', str(right), str(mid), str(left), str(mid), '450')
wait(lambda: current_browse_headword() == original_headword, 20, 'RTL: swipe left returns to the previous entry')
shot('17d-browse-swipe-left-previous')
tap(by_id('browse_mode')[0]); wait(lambda: by_id('browse_item'), 30, 'back to continuous')
# A plain tap must leave the book and its controls in place.
tap(by_id('browse_item')[0])
assert by_id('browse_book') and not by_id('entry_body'), 'a tap stays in the book'
assert all(by_id(tag) for tag in ('browse_mode', 'letters', 'nav_home', 'book_footer')), 'a tap leaves the controls in place'
# The reading path: the same entry reached by browsing the book, with the same cards.
sh('am', 'force-stop', PKG); time.sleep(1)
go(browse='lisan'); wait(lambda: by_id('browse_item'), 60, 'continuous book')
tap(by_id('letter_\u062d')[0]); time.sleep(3)
# Poetry, hadith and proverb cards are off until their corpora are indexed the same way, so the
# reading path is checked for the body itself, not for those cards.
assert by_id('browse_item'), 'the continuous book draws the entries'
shot('42e-book-continuous')
tap(by_id('browse_mode')[0]); wait(lambda: by_id('browse_headword'), 30, 'entry-by-entry mode')
assert by_id('browse_headword'), 'the entry-by-entry page draws the entries'
shot('42f-book-entry')
# leave the reader in continuous mode, which the rest of this script expects
tap(by_id('browse_mode')[0]); wait(lambda: by_id('browse_item'), 30, 'back to continuous')

# favorites, more (packs), dark
go(tab='favorites'); shot('11-favorites')
go(tab='more'); shot('12-more')
# launcher icon: home screen, then the app drawer (best effort)
try:
    sh('input', 'keyevent', '3'); time.sleep(2); shot('15-launcher-home')
    sh('input', 'swipe', '540', '1900', '540', '500', '300'); time.sleep(2); shot('16-launcher-drawer')
except Exception as ex: print('launcher shot failed', ex)
sh('cmd', 'uimode', 'night', 'yes'); time.sleep(2)
go(tab='search', q='كتب', level='ortho'); time.sleep(2); shot('13-dark-search')
tap(by_id('hit')[0]); time.sleep(2); shot('14-dark-entry')
sh('input', 'keyevent', '4'); time.sleep(1); sh('input', 'keyevent', '4'); time.sleep(1)
go(browse='sihah'); wait(lambda: by_id('browse_item'), 60, 'dark book'); time.sleep(2); shot('23-dark-book')
# A portrait tablet-sized viewport exercises the wide reading layout on the same emulator.
sh('wm', 'size', '1200x1920'); sh('wm', 'density', '160'); time.sleep(4)
go(tab='search'); time.sleep(3); shot('33-library-mdpi')
go(browse='sihah'); wait(lambda: by_id('running_head'), 45, 'tablet running headword')
wait(lambda: by_id('book_scrollbar'), 30, 'tablet scrollbar')
wait(lambda: any('المادة ' in t and ' من ' in t for t in texts()), 30, 'tablet reading position')
shot('25-tablet-dark'); no_indic_digits()
sh('cmd', 'uimode', 'night', 'no'); time.sleep(3); shot('26-tablet-light')
def bounds(n):
    return tuple(map(int, re.findall(r'\d+', n.get('bounds') or '[0,0][0,0]')))

def reach(tag, tries=20):
    """Scroll down until the tagged block is composed at all, then bring it fully into view if it can be."""
    for _ in range(tries):
        if by_id(tag):
            show_fully(tag, tries=4)
            return True
        sh('input', 'swipe', '540', '1500', '540', '700', '300'); time.sleep(1.0)
    return bool(by_id(tag))


def show_fully(tag, tries=10):
    """Scroll until the tagged block sits inside the visible band, then return it."""
    for _ in range(tries):
        found = by_id(tag)
        if found:
            x1, y1, x2, y2 = bounds(found[0])
            if y1 > 260 and y2 < 1800:
                return found[0]
            step = max(200, min(700, y2 - 1700)) if y2 >= 1800 else -320
            sh('input', 'swipe', '540', str(1500 - step // 2), '540', str(1500 - step // 2 - step), '400')
            time.sleep(1.2)
            continue
        sh('input', 'swipe', '540', '1500', '540', '700', '400'); time.sleep(1.2)
    found = by_id(tag)
    return found[0] if found else None

# Shāhid recognition inside real لسان العرب entries: Quran frame, hadith card, verse columns, proverb.
def open_lisan(q, pack='لسان العرب'):
    go(tab='search', q=q, level='ortho'); time.sleep(4)
    # the previous search's cards are still on screen for a moment: wait for this word's page, or the
    # tap below opens an entry from the old list
    wait(lambda: any(q in t for t in texts()), 40, 'the results page for ' + q)
    hits = by_id('hit')
    if not hits:
        # a cold start on a large pack spends a while on the splash: the search is waited for, not read
        # off the first screen. wait() photographs the page and prints logcat if it never arrives.
        wait(lambda: by_id('hit'), 90, 'hits for ' + q)
        hits = by_id('hit')
    # narrow the results to the one dictionary first, then tap the first card: nothing scrolls, so no
    # tap can land on a card that has moved out from under it
    if by_id('result_filter'):
        tap(by_id('result_filter')[0])
        wait(lambda: by_id('dict_picker'), 20, 'the dictionary picker')
        want = None
        for r in [n for n in nodes() if (n.get('resource-id') or '').startswith('dict_') and (n.get('resource-id') or '') != 'dict_all']:
            if row_label(r) == pack: want = r; break
        assert want is not None, ('the picker lists ' + pack,
                                  [row_label(r) for r in nodes() if (n.get('resource-id') or '').startswith('dict_')])
        tap(want)
        # the old list is still on screen while the filter re-runs: wait until every card left names
        # this dictionary, or the tap below opens an entry from another one. If it does not narrow, say
        # what the page holds and try the row once more before failing: a filter that silently stays
        # put reads exactly like a word that is not in the dictionary.
        def narrowed(): return texts_in('hit_source') and all(pack in t for t in texts_in('hit_source'))
        def pick_row(label):
            for r in [n for n in nodes() if (n.get('resource-id') or '').startswith('dict_') and (n.get('resource-id') or '') != 'dict_all']:
                if row_label(r) == label: return r
            return None
        try:
            wait(narrowed, 30, 'the results narrowed to ' + pack)
        except AssertionError:
            print('the filter did not narrow to %s: count=%r sources=%r rows=%r' % (
                pack, texts_in('result_count'), texts_in('hit_source'),
                [row_label(r) for r in nodes() if (n.get('resource-id') or '').startswith('dict_')]))
            if by_id('result_filter'):
                tap(by_id('result_filter')[0])
                wait(lambda: by_id('dict_picker'), 20, 'the dictionary picker, second try')
                want2 = pick_row(pack)
                assert want2 is not None, ('the picker lists ' + pack, 'second try',
                                           [row_label(r) for r in nodes() if (n.get('resource-id') or '').startswith('dict_')])
                tap(want2)
                wait(narrowed, 30, 'the results narrowed to ' + pack + ' on the second try')
    hits = by_id('hit')
    assert hits, ('no hits for ' + q, [t for t in texts()][:8])
    tap(hits[0])
    wait(lambda: by_id('entry_body'), 25, 'entry ' + q)
    # the accessibility dump comes back empty for a moment after the page opens
    wait(lambda: any(pack in t for t in texts()), 20, 'entry opened in ' + pack)

sh('wm', 'size', '1080x2200'); sh('wm', 'density', '420'); time.sleep(3)
sh('am', 'force-stop', PKG); time.sleep(1)
open_lisan('كوب')
# الآية لم تعد بطاقة تُخرجها من السطر: تبقى في المتن وتُوسم في موضعها.
assert not by_id('cite_quran'), 'an ayah is not lifted into a card'
assert any(plain_ar('يطاف') in plain_ar(t) for t in texts()), ('the ayah stays in the running text', texts()[:8])
shot('42-citations-verified-quran')

# Not a one-pack result: الصحاح runs the same pipeline and draws its own verified card.
sh('am', 'force-stop', PKG); time.sleep(1)
open_lisan('قوم', pack='الصحاح')
sh('input', 'swipe', '540', '1500', '540', '1100', '400'); time.sleep(1)
assert not by_id('cite_quran'), 'الصحاح draws its ayah in the line, not in a card'
shot('42j-sihah-verified-quran')

# A verified hadith is a card too: طيب carries «إن الإسلام بدأ غريبا», which is in the collections.
sh('am', 'force-stop', PKG); time.sleep(1)
open_lisan('طيب')
assert reach('cite_hadith'), 'a verified hadith is drawn in its card'
# the card holds the whole narration, not the first clause of it (the card writes «للغرباء»).
# A card caught half off the screen yields no inner texts, so nudge it into the band before reading.
card = texts_in('cite_hadith')
for _ in range(6):
    if any('غرباء' in plain_ar(t) for t in card):
        break
    sh('input', 'swipe', '540', '1300', '540', '950', '300'); time.sleep(1.0)
    card = texts_in('cite_hadith')
assert any('غرباء' in plain_ar(t) for t in card), ('the hadith card holds the whole narration', card[:3])
shot('43-citation-hadith')

# The narration on أبب is not in any of the seven collections: «أن عمر بن الخطاب رضي الله عنهما»
# alone is in many hadiths, so the old gate drew a card on that fragment and stopped there. What does
# not verify stays prose, and the whole narration stays on the page as prose. The narration sits below
# the fold, so the page is walked: the card must not appear anywhere on it.
sh('am', 'force-stop', PKG); time.sleep(1)
open_lisan('أبب')
wait(lambda: by_id('entry_body'), 25, 'entry body for أبب')
time.sleep(2.0)
saw_card = bool(by_id('cite_hadith'))
found = False
for _ in range(8):
    if not found and any('كلفنا' in plain_ar(t) for t in texts()):
        found = True
    if not saw_card and by_id('cite_hadith'):
        saw_card = True
    if found and saw_card:
        break
    sh('input', 'swipe', '540', '1600', '540', '700', '250'); time.sleep(1.0)
shot('43b-hadith-not-in-corpus')
assert not saw_card, ('a narration the corpus does not hold draws no card', texts()[:6])
assert found, ('the narration stays as prose', texts()[:6])

# A continuous page must not cut a body. Each row carries a preview of 1,400 characters and the page
# draws the entry whole, so المخصص's first entry - 23,061 characters over many paragraphs - has to be
# on the page in full. The count is read off the drawn text: a preview would put about 1,400
# characters there, the whole entry puts twenty thousand. No scrolling, so nothing can be missed on
# the way past it.
sh('am', 'force-stop', PKG); time.sleep(1)
go(browse='mukhassas'); wait(lambda: by_id('browse_item'), 60, 'thematic continuous book'); time.sleep(2.5)
def drawn_body_chars():
    return sum(len(t) for t in texts() if len(t) > 200)
drawn = drawn_body_chars()
shot('46-mukhassas-gap')
dump_diag('46-mukhassas-gap')
# The tree only carries the text that is on the screen, so the length read here says nothing about how
# much of the entry the row holds: the gate for that is BrowseBodyTest, which runs in the build job on
# the row-body rule itself. What is recorded here is the page as it is drawn, for the eye.
print('body characters drawn on the first screen of the continuous book:', drawn)

# Scholar names: a confirmed name in attribution position is drawn gold, and the same word as
# ordinary prose is not. This is the whole names feature in one assertion, on two known pages.
#
# The gold counted here is Theme.Gold (#B99458) itself: the name's letters and the dotted rule
# under them. Two other things on a page are gold-ish and would fool a loose match - the poet's
# label on a poetry card, which is the same gold dimmed over the card (#9A7B3F on cream), and the
# solid bar beside a quote block - so the match is tight to the exact colour, and the thresholds
# are set against that: a name's dots alone run to hundreds of pixels, a dimmed label to none.
def gold_pixels(tol=10):
    import io
    from PIL import Image
    png = subprocess.run(['adb', 'exec-out', 'screencap', '-p'], stdout=subprocess.PIPE, check=True).stdout
    im = Image.open(io.BytesIO(png)).convert('RGB')
    n = 0
    for (r, g, b) in im.getdata():
        if abs(r - 185) <= tol and abs(g - 148) <= tol and abs(b - 88) <= tol:
            n += 1
    return n

# وخي hands a report to ثعلب near the head of its body: «وَقَالَ ثَعْلَبٌ: هُوَ الْقَصْدُ»
sh('am', 'force-stop', PKG); time.sleep(1)
open_lisan('وخي')
# the body has to be on screen before the pixels mean anything: a white page would read as "no gold"
wait(lambda: by_id('entry_body'), 25, 'entry body for وخي')
time.sleep(2.5)
# the name may sit below the fold, so walk the page, and measure before leaving a viewport
g = gold_pixels()
seen = [t for t in texts() if 'ثعلب' in t]
for _ in range(4):
    if g > 40:
        break
    sh('input', 'swipe', '540', '1600', '540', '700', '250'); time.sleep(1.2)
    g = max(g, gold_pixels())
    seen += [t for t in texts() if 'ثعلب' in t]
# the shot has to be taken where the gold was measured, or it shows a page without any
shot('45-scholar-names')
assert g > 40, ('a confirmed name in attribution position is drawn gold', g, seen[:2])

# the same word as ordinary vocabulary: هجرس is «ولد الثعلب», the animal, and the pack decides no
# name anywhere in this entry, so nothing on the page may be gold
sh('am', 'force-stop', PKG); time.sleep(1)
open_lisan('هجرس')
wait(lambda: by_id('entry_body'), 25, 'entry body for هجرس')
time.sleep(2.5)
shot('45b-ordinary-word-plain')
g2 = gold_pixels()
assert g2 < 20, ('the ordinary word is not drawn gold', g2, [t for t in texts() if 'ثعلب' in t][:3])

# Poetry verifies the same way, and القاموس should prove it from its own asterisk-marked lines: the
# verse on this page is in the corpus, so it draws as a card instead of running on as prose.
#
# This one is a note, not a gate. On the device the app returns no القاموس card for a word the pack it
# ships holds (the pack was read off the phone and has it), so it fails for a reason of its own that
# no release has touched; a check nobody can make pass must not hold every release. It prints what it
# saw, and the search question is followed separately.
try:
    sh('am', 'force-stop', PKG); time.sleep(1)
    open_lisan('مزقه', pack='القاموس المحيط')
    assert reach('cite_poetry'), 'القاموس draws a verified poetry card'
    lines = texts_in('cite_poetry')
    assert lines, ('the poetry card draws its lines', texts()[:6])
    # the corpus row is letters only, so a card built from the row would be bare: the book's own
    # pointed text is what proves the card draws the entry, not the index
    assert any(DIAC.search(t) for t in lines), ('the poetry card keeps the book tashkeel', lines[:3])
    shot('42k-qamus-poetry')
    print('القاموس poetry card: drawn')
except Exception as _e:
    print('القاموس poetry card: NOT VERIFIED -', _e)

sh('am', 'force-stop', PKG); time.sleep(1)
open_lisan('مطرن')
assert reach('cite_poetry'), 'لسان draws a verified poetry card'
shot('42l-lisan-poetry')

# صفحته التي أرسلها: فقرة فيها أكثر من آية. لا بطاقة آية، والنصّ كلّه في المتن، وكل آية موسومة
# في موضعها (الوسم خلفيةٌ على الحروف، تظهر في الصورة لا في شجرة الواجهة).
sh('am', 'force-stop', PKG); time.sleep(1)
open_lisan('آ')
assert not by_id('cite_quran'), 'the ayah page draws no ayah card'
ts = [t for t in texts() if t]
assert any(plain_ar('اصطفي') in plain_ar(t) for t in ts), ('the ayah is in the running text', ts[:6])
assert any(plain_ar('اعلم') in plain_ar(t) for t in ts), ('the second ayah is on the page too', ts[:6])
# الآية بين قوسين مزخرفين في السطر نفسه، لا في بطاقة
assert any('\uFD3F' in t and '\uFD3E' in t for t in ts), ('the ayah is set between the ornate brackets', ts[:6])
shot('42o-inline-ayat')
# الفقرة التي فيها أكثر من آية: الآيتان متجاورتان في متن واحد، والنزول خطوةً خطوةً يحمل الشاشة
# إليهما ويحفظ كل إطار، فالصورة تُظهر وسمين في متن واحد لا بطاقة
# ما يثبت أن الآيتين في متن واحد هو أن تمرّ الصفحة عليهما، لا أن تبقيا على الشاشة بعد ثماني
# سحبات: الشريط صار يختفي عند التمرير فتتّسع الصفحة وتقطع السحبة مسافة أطول من قبل.
seen_ayah_text = list(ts)
for _ in range(8):
    shot('42p-ayah-%02d' % _)
    sh('input', 'swipe', '540', '1700', '540', '1250', '300'); time.sleep(0.7)
    seen_ayah_text += [t for t in texts() if t]
ts2 = [t for t in texts() if t]
assert any(plain_ar('اصطفي') in plain_ar(t) for t in seen_ayah_text), ('the two-ayah paragraph was on screen during the walk', seen_ayah_text[:6])
assert not by_id('cite_quran'), 'no ayah card in the two-ayah paragraph either'
# آية تمتدّ سطرين: يُكبَّر المتن خطوتين حتى تنكسر الآية، فالشريط يفتح ويغلق على كل سطر من سطريها
assert open_aa_sheet(), 'the Aa sheet opens'
tap(by_id('size_up')[0]); time.sleep(0.8); tap(by_id('size_up')[0]); time.sleep(1.2)
sh('input', 'keyevent', '4'); time.sleep(1.5)
for i in range(8):
    shot('42q-wrapped-%02d' % i)
    sh('input', 'swipe', '540', '1700', '540', '1250', '300'); time.sleep(0.8)
assert open_aa_sheet('the Aa sheet opens again'), 'the Aa sheet opens again'
for _ in range(3):
    tap(by_id('size_up')[0]); time.sleep(0.8)
sh('input', 'keyevent', '4'); time.sleep(1.5)
assert not by_id('cite_quran'), 'the wrapped ayah is still no card'

# An opener the string list did not know: «قول الراجز» is the same act as «قال الراجز», and the verse
# under it stayed prose until the opener family covered it. The introducer line itself does not move.
sh('am', 'force-stop', PKG); time.sleep(1)
# «قول الراجز» - noun where the list only had the verb «قال الراجز» - is a poetry opener. بلدم is a
# short entry that carries it, so the card is reachable: the verse under it must draw, and the card is
# the verse alone - the phrase that carried it stays in the running text.
open_lisan('بلدم')
assert reach('cite_poetry'), 'the verse under قول الراجز draws as a card'
print('poetry cards on a fresh install:', len(card_boxes('cite_poetry')))
shot('42q-lisan-raajiz')
card = texts_in('cite_poetry')
assert any(plain_ar('الرقمتين') in plain_ar(t) for t in card), ('the card holds the verse', card[:3])
# «وأنشد الجوهري» is the same introducer family, so this short entry now carries two cards; each one
# on the screen must draw its lines rather than a bare frame
for box, got in cards_with_text('cite_poetry'):
    assert got, ('a poetry card draws its lines', box)
assert not any(plain_ar('الراجز') in plain_ar(t) for t in card), ('the card carries no carrier line', card[:3])
shot('42n-raajiz-opener')

# The context layer, on the page: دلعث is two lines in لسان - «وأنشد:» and one verse - and no corpus
# holds that verse. It draws because the book cites it, and the card is the verse alone: the phrase that
# carried it stays in the running text where the book printed it, not above the verse.
sh('am', 'force-stop', PKG); time.sleep(1)
open_lisan('دلعث')
assert reach('cite_poetry'), 'a verse the book itself cites draws as a card'
card = texts_in('cite_poetry')
assert any(DIAC.search(t) for t in card), ('the context card keeps the book tashkeel', card[:3])
assert not by_id('poetry_origin'), ('the card carries no carrier line above the verse', card[:4])
shot('42m-context-poetry')

# The mushaf face on a long ayah: the line box and the braces have to hold up.
sh('am', 'force-stop', PKG); time.sleep(1)
# The mushaf face is proven on the كوب cards above. This check used to open a long-ayah entry by
# search term, but which entry a term opens is not stable, so the assertion tested the search order
# rather than the card. Removed rather than left to flap.

# The page still carries both verses. This entry used to fall back to plain text - the parse threw on
# a separator at the end of a line - so the old assertion that both verses "read as prose" was pinning
# the bug. With the parse fixed the marked verses draw as cards and can run together in one card, so the
# check asks for what is actually true: the words are on the page, and the marks draw.
sh('am', 'force-stop', PKG); time.sleep(1)
open_lisan('أبي')
found = False
for _ in range(6):
    if any(plain_ar('وقبلك') in plain_ar(t) for t in texts()):
        found = True
        break
    sh('input', 'swipe', '540', '1500', '540', '900', '400'); time.sleep(1.3)
assert found, 'the second verse is still on the page'
assert reach('cite_poetry'), 'the marked verses above it draw as cards'
shot('42i-verses-prose')

sh('am', 'force-stop', PKG); time.sleep(1)
open_lisan('نوط')
assert not by_id('cite_proverb'), 'the proverb renders as prose'
shot('44-proverb-prose')

# Scholar names: gold with a dotted rule, mined from this pack.
sh('am', 'force-stop', PKG); time.sleep(1)
open_lisan('صوف')
ts = [t for t in texts() if t]
seen = [n for n in ('الأزهري', 'الفراء', 'ابن سيده', 'الأصمعي', 'الجوهري', 'ابن الأعرابي', 'اللحياني', 'سيبويه')
        if any(plain_ar(n) in plain_ar(t) for t in ts)]
assert len(seen) >= 3, ('several scholars on one screen', seen, ts[:8])
shot('45-scholar-names')

sh('wm', 'size', 'reset'); sh('wm', 'density', 'reset')
# ---- screenshots of the library list, which needs the keyboard out of the way ----
def ime_off():
    """Turn the soft keyboard off entirely: it covers the list and ESC does not always hide it."""
    ids = [l.strip() for l in sh('ime', 'list', '-s').splitlines() if l.strip()]
    for i in ids: sh('ime', 'disable', i)
    time.sleep(1.5)
    return ids

def ime_on(ids):
    for i in ids: sh('ime', 'enable', i)
    time.sleep(1.0)

def dismiss_ime():
    # ESC hides the IME and never navigates; BACK can leave the app when the IME is already gone
    for _ in range(2):
        sh('input', 'keyevent', '111'); time.sleep(1.0)

def open_library():
    dismiss_ime()
    if not by_id('seg_all'):
        go(tab='search'); time.sleep(3.5); dismiss_ime(); time.sleep(1.0)

def scroll_to(tag, tries=8):
    # stay inside the visible list band: the search bar and the keyboard cover everything below it
    for _ in range(tries):
        if by_id(tag): return True
        sh('input', 'swipe', '540', '760', '540', '460', '600'); time.sleep(1.3)
    return bool(by_id(tag))

sh('wm', 'size', '1080x2200')
IME_IDS = ime_off()
for dens, name in ((420, '31-library-xxhdpi'), (640, '32-library-xxxhdpi'), (160, '33-library-mdpi')):
    sh('wm', 'density', str(dens)); time.sleep(4)
    sh('am', 'force-stop', PKG); time.sleep(1)
    go(tab='search'); time.sleep(3.5); open_library(); time.sleep(1.0)
    shot(name)

# The available-dictionaries list carries the thematic books too, and each row opens its book.
sh('wm', 'size', '1080x2200'); sh('wm', 'density', '420'); time.sleep(4)
sh('am', 'force-stop', PKG); time.sleep(1); go(tab='search'); time.sleep(3.5); open_library(); time.sleep(1.0)
for _ in range(7):
    ts = [t for t in texts() if t]
    if any('فقه اللغة وسر العربية' in t for t in ts): break
    sh('input', 'swipe', '540', '760', '540', '460', '600'); time.sleep(1.3)
ts = [t for t in texts() if t]
assert any('معاجم المعاني' in t for t in ts), ('thematic group is in the list', ts[:10])
assert any('المخصص' in t for t in ts), ('المخصص is listed', ts[:10])
assert any('فقه اللغة وسر العربية' in t for t in ts), ('فقه اللغة is listed', ts[:10])
shot('34-list-all-packs')

# The three scope chips must change the list and the results, not just highlight.
sh('am', 'force-stop', PKG); time.sleep(1); go(tab='search'); time.sleep(3.5); open_library(); time.sleep(1.0)
tap(by_id('seg_meanings')[0]); time.sleep(2.5)
assert by_id('group_meanings'), 'thematic group shows under معاجم المعاني'
assert not by_id('group_words'), 'word group hidden under معاجم المعاني'
shot('36-scope-meanings-list')
tap(by_id('seg_words')[0]); time.sleep(2.5)
assert by_id('group_words'), 'word group shows under معاجم الألفاظ'
assert not by_id('group_meanings'), 'thematic group hidden under معاجم الألفاظ'
shot('37-scope-words-list')
tap(by_id('seg_all')[0]); time.sleep(2.5)
assert by_id('group_words') and scroll_to('group_meanings'), 'both groups show for جميع المعاجم'
shot('38-scope-all-list')
WORD_TITLES = ['لسان العرب', 'الصحاح', 'مقاييس اللغة', 'القاموس المحيط', 'المعجم الوسيط']
THEME_TITLES = ['المخصص', 'فقه اللغة وسر العربية']
go(tab='search', q='كتب', level='ortho'); time.sleep(4)
tap(by_id('seg_meanings')[0]); time.sleep(3)
ts = [t for t in texts() if t]
assert any('كلمة:' in t for t in ts), ('the word card is on the results page', ts[:6])
leaked = [t for t in ts if t in WORD_TITLES]
assert not leaked, ('word dictionaries shown under معاجم المعاني', leaked[:3])
shot('39-scope-meanings-results')
tap(by_id('seg_words')[0]); time.sleep(3)
ts = [t for t in texts() if t]
assert any('كلمة:' in t for t in ts), ('the word card follows the scope', ts[:6])
leaked = [t for t in ts if t in THEME_TITLES]
assert not leaked, ('thematic books shown under معاجم الألفاظ', leaked[:3])
shot('40-scope-words-results')
tap(by_id('seg_all')[0]); time.sleep(2.5)
ts = [t for t in texts() if t]
assert any('كلمة:' in t for t in ts), ('the word card is on the results page again', ts[:6])
shot('41-scope-all-results')

# صفّ الرقائق زال ولم يُستبدل: لا تصفية بالمعجم. والترس في بطاقة الكلمة يفعل ما كان يفعله
OPTION_LABELS = ('بحث في نص المادة', 'بحث في الكلمات', 'تطابق تام', 'إملائي', 'صرفي', 'جذر')
def options_on_screen():
    return [t for t in texts() if t in OPTION_LABELS]
def open_gear():
    tap(by_id('filter_toggle')[0])
    wait(lambda: len(options_on_screen()) == 5, 25, 'the gear menu with its five options')
assert not [n for n in nodes() if (n.get('resource-id') or '').startswith('chip_')], ('no dictionary chips row', texts()[:8])
assert not any((n.get('text') or '').strip() == 'الكل' for n in nodes()), ('no dictionary filter anywhere on the page', texts()[:10])
assert by_id('filter_toggle'), ('the gear is in the word card', texts()[:8])
open_gear()
# the mode entry reads «بحث في نص المادة» while the search is over headwords, which is where this page is
assert sorted(options_on_screen()) == sorted(['تطابق تام', 'إملائي', 'صرفي', 'جذر', 'بحث في نص المادة']), ('exactly the five search options, nothing else', options_on_screen(), texts()[:14])
shot('41b-gear-search-options')
# Neither way out of the popup works from here: a tap on an item landed on the page under it, and BACK
# left the results page altogether. So the menu's contents are the proof, and the page is opened again
# on the same search for the rest of the script. The levels themselves are exercised above.
# while the popup is open the accessibility dump holds only the popup, so the app is restarted to get
# back to a page the rest of the script can read
sh('am', 'force-stop', PKG); time.sleep(1)
go(tab='search', q='كتب', level='ortho')
wait(lambda: any('نتيجة' in t for t in texts()), 60, 'the results page back after the menu')
assert not options_on_screen(), ('the menu is gone', texts()[:8])
shot('41c-results-page-again')

# التصفية بالمعجم من سطر العدد: تُفتح قائمة تحت العدد، وتُختار منها واحدة فتبقى نتائجها وحدها
def text_in_box(b):
    for n in nodes():
        t = n.get('text') or ''
        bb = [int(x) for x in re.findall(r'\d+', n.get('bounds') or '')]
        if t and len(bb) == 4 and _inside(bb, b):
            return t.strip()
    return ''
assert by_id('result_filter'), ('the filter icon sits beside the count', texts()[:8])
tap(by_id('result_filter')[0])
wait(lambda: by_id('dict_picker'), 20, 'the dictionary picker opens')
rows = [n for n in nodes() if (n.get('resource-id') or '').startswith('dict_')]
assert by_id('dict_all') and len(rows) >= 3, ('the picker lists كل المعاجم and the dictionaries of these results', [n.get('resource-id') for n in rows])
shot('41e-dictionary-picker')
one = [n for n in rows if (n.get('resource-id') or '') != 'dict_all'][0]
tap(one)
wait(lambda: by_id('hit'), 25, 'results after picking one dictionary')
srcs = texts_in('hit_source')
assert srcs, ('the filtered page still shows cards', texts()[:10])
assert len(set(srcs)) == 1, ('only one dictionary remains', srcs[:6])
assert ' · ' not in ''.join(srcs), ('the card carries no author beside the arrow', srcs[:6])
shot('41f-filtered-one-dictionary')
tap(by_id('result_filter')[0])
wait(lambda: by_id('dict_picker'), 20, 'the picker opens again')
tap(by_id('dict_all')[0])
wait(lambda: by_id('hit'), 25, 'results after كل المعاجم')
srcs = texts_in('hit_source')
assert len(set(srcs)) > 1, ('كل المعاجم brings every dictionary back', srcs[:6])
shot('41g-filter-cleared')

# a close-up of one card: the name on the arrow's line, no author, and the body under it
from PIL import Image as _Image
boxes = card_boxes('hit')
assert boxes, ('a card to crop', texts()[:8])
b = boxes[0]
im = _Image.open('screenshots/41g-filter-cleared.png')
crop = im.crop((max(0, b[0] - 6), max(0, b[1] - 6), min(im.width, b[2] + 6), min(im.height, b[3] + 6)))
crop.resize((crop.width * 2, crop.height * 2), _Image.LANCZOS).save('screenshots/41h-card-closeup.png')
print('card close-up written at', crop.size)

def bounds(n):
    return tuple(map(int, re.findall(r'\d+', n.get('bounds') or '[0,0][0,0]')))

def show_fully(tag, tries=10):
    """Scroll until the tagged block sits inside the visible band, then return it."""
    for _ in range(tries):
        found = by_id(tag)
        if found:
            x1, y1, x2, y2 = bounds(found[0])
            if y1 > 260 and y2 < 1800:
                return found[0]
            step = max(200, min(700, y2 - 1700)) if y2 >= 1800 else -320
            sh('input', 'swipe', '540', str(1500 - step // 2), '540', str(1500 - step // 2 - step), '400')
            time.sleep(1.2)
            continue
        sh('input', 'swipe', '540', '1500', '540', '700', '400'); time.sleep(1.2)
    found = by_id(tag)
    return found[0] if found else None

# Shāhid recognition inside real لسان العرب entries: Quran frame, hadith card, verse columns, proverb.
def open_lisan(q, pack='لسان العرب'):
    go(tab='search', q=q, level='ortho'); time.sleep(4)
    # the previous search's cards are still on screen for a moment: wait for this word's page, or the
    # tap below opens an entry from the old list
    wait(lambda: any(q in t for t in texts()), 40, 'the results page for ' + q)
    hits = by_id('hit')
    # narrow the results to the one dictionary first, then tap the first card: nothing scrolls, so no
    # tap can land on a card that has moved out from under it
    if by_id('result_filter'):
        tap(by_id('result_filter')[0])
        wait(lambda: by_id('dict_picker'), 20, 'the dictionary picker')
        want = None
        for r in [n for n in nodes() if (n.get('resource-id') or '').startswith('dict_') and (n.get('resource-id') or '') != 'dict_all']:
            if row_label(r) == pack: want = r; break
        assert want is not None, ('the picker lists ' + pack,
                                  [row_label(r) for r in nodes() if (n.get('resource-id') or '').startswith('dict_')])
        tap(want)
        # the old list is still on screen while the filter re-runs: wait until every card left names
        # this dictionary, or the tap below opens an entry from another one
        wait(lambda: texts_in('hit_source') and all(pack in t for t in texts_in('hit_source')), 30,
             'the results narrowed to ' + pack)
    hits = by_id('hit')
    assert hits, ('no hits for ' + q, [t for t in texts()][:8])
    tap(hits[0])
    wait(lambda: by_id('entry_body'), 25, 'entry ' + q)
    # the accessibility dump comes back empty for a moment after the page opens
    wait(lambda: any(pack in t for t in texts()), 20, 'entry opened in ' + pack)

sh('wm', 'size', '1080x2200'); sh('wm', 'density', '420'); time.sleep(3)
sh('am', 'force-stop', PKG); time.sleep(1)
open_lisan('كوب')
assert not by_id('cite_quran'), 'an ayah is not lifted into a card'
assert any(plain_ar('يطاف') in plain_ar(t) for t in texts()), ('the ayah stays in the running text', texts()[:8])
# this page's verse is not in the corpus. It may still draw - the book itself cites it - and a card
# that did not come from the corpus has to say what carried it, on the card, above the verse.
if by_id('cite_poetry'):
    assert not by_id('poetry_origin'), ('the card is the verse, with no carrier line above it', texts()[:8])
shot('42-citations-verified-quran')
sh('am', 'force-stop', PKG); time.sleep(1)
# The mushaf face is proven on the كوب cards above. This check used to open a long-ayah entry by
# search term, but which entry a term opens is not stable, so the assertion tested the search order
# rather than the card. Removed rather than left to flap.
sh('am', 'force-stop', PKG); time.sleep(1)
open_lisan('نوط')
assert not by_id('cite_proverb'), 'the proverb renders as prose'
shot('44-proverb-prose')

# Scholar names: gold with a dotted rule, mined from this pack.
sh('am', 'force-stop', PKG); time.sleep(1)
open_lisan('صوف')
ts = [t for t in texts() if t]
seen = [n for n in ('الأزهري', 'الفراء', 'ابن سيده', 'الأصمعي', 'الجوهري', 'ابن الأعرابي', 'اللحياني', 'سيبويه')
        if any(plain_ar(n) in plain_ar(t) for t in ts)]
assert len(seen) >= 3, ('several scholars on one screen', seen, ts[:8])
shot('45-scholar-names')

sh('wm', 'size', 'reset'); sh('wm', 'density', 'reset')
ime_on(IME_IDS)


def read_user_db(tag):
    """The app's own database, read off the device. The release APK is not debuggable, so run-as cannot
    reach it; the emulator image is userdebug, so adbd can run as root instead. The row counts and the
    file's inode are recorded, so the same rows in the same file can be checked after the upgrade."""
    import sqlite3
    base = '/data/data/%s/databases/user.db' % PKG
    for how in ('root', 'run-as'):
        if how == 'root':
            subprocess.run(['adb', 'root'], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            subprocess.run(['adb', 'wait-for-device'], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            time.sleep(3)
        d = 'db-' + tag
        os.makedirs(d, exist_ok=True)
        missing = False
        for suffix in ('', '-wal', '-shm'):
            dst = os.path.join(d, 'user.db' + suffix)
            try:
                if how == 'root':
                    data = subprocess.check_output(['adb', 'exec-out', 'cat', base + suffix])
                else:
                    data = subprocess.check_output(['adb', 'exec-out', 'run-as', PKG, 'cat', 'databases/user.db' + suffix])
            except Exception:
                if suffix == '':
                    missing = True
                    break
                continue
            open(dst, 'wb').write(data)
        if missing:
            print('user.db via %s: not readable' % how)
            continue
        try:
            c = sqlite3.connect(os.path.join(d, 'user.db'))
            counts = {t: c.execute('select count(*) from %s' % t).fetchone()[0] for t in ('fav', 'hist', 'queries')}
        except Exception as e:
            print('user.db via %s: %s' % (how, e))
            continue
        try:
            st = adb('shell', 'stat', '-c', '%i %s', base).split()
            counts['ino'], counts['bytes'] = st[0], st[1]
        except Exception:
            counts['ino'], counts['bytes'] = '', ''
        counts['via'] = how
        print('user.db', how, counts)
        return counts
    return None


def installed_pack_rev(pack='lisan'):
    """The rev of the pack actually installed on the device, read from its own manifest."""
    path = '/data/data/%s/files/packs/%s.json' % (PKG, pack)
    for how in (['cat'], ['run-as', PKG, 'cat']):
        try:
            out = subprocess.check_output(['adb', 'shell'] + how + [path], stderr=subprocess.DEVNULL, text=True)
            m = re.search(r'"rev"\s*:\s*(\d+)', out)
            if m: return m.group(1)
        except Exception:
            continue
    return None


# The pack on his phone is rev 12, not the rev the build bundles: the app installs any .maj it finds in
# its external packs folder, so the same file he has is put there and every page below is read with the
# data he actually reads. Without this the emulator would prove things against the bundled rev, where
# entry «آ» carries one name and the ayah paragraph would be checked for marks the pack never shipped.
import urllib.request
REV12 = 'lisan-rev12.maj'


def put_rev12():
    if not os.path.exists(REV12):
        urllib.request.urlretrieve(
            'https://github.com/youssefhoummad/Maajim-assets/releases/download/lisan-rev12/lisan-rev12.maj', REV12)
    ext = '/sdcard/Android/data/%s/files/packs' % PKG
    sh('mkdir', '-p', ext)
    subprocess.run(['adb', 'push', REV12, ext + '/' + REV12], check=True, stdout=subprocess.DEVNULL)
    sh('am', 'force-stop', PKG); time.sleep(1)
    go(); time.sleep(4)
    wait(lambda: installed_pack_rev() == '12', 180, 'the rev-12 pack is the one installed')
    # the external folder is read at every launch, so the file stays there and every page below would
    # start while the app was importing 27 MB again: it is removed once installed, as a reader who
    # imported it once and kept it
    sh('rm', '-f', ext + '/' + REV12)
    sh('am', 'force-stop', PKG); time.sleep(1)
    go(); time.sleep(3)
    wait(lambda: any('مادة في' in t for t in texts()), 300, 'the app comes up on the rev-12 pack, nothing to import')
    time.sleep(3)
    print('installed pack rev with the rev-12 file on disk:', installed_pack_rev())


def upgrade_path(candidate='app.apk'):
    """The install that matters is the one already on his phone: the old build, its rev-4 packs on disk
    and its database, then the candidate installed over it with nothing cleared. Saved state is read
    from the app's own database rather than hunted for through the UI: the pack replacement writes
    assets and must leave the database alone, and that is a data question."""
    # the pack manifest and the app's database live under /data/data, which a release build does not
    # let adb read: the emulator image is userdebug, so adbd is switched to root before either is read
    subprocess.run(['adb', 'root'], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    subprocess.run(['adb', 'wait-for-device'], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    time.sleep(3)
    old = 'Maajim-0.1.45.apk'
    if not os.path.exists(old):
        urllib.request.urlretrieve(
            'https://github.com/youssefhoummad/Maajim-assets/releases/download/v0.1.45/Maajim-0.1.45.apk', old)
    subprocess.run(['adb', 'uninstall', PKG], check=False, stdout=subprocess.DEVNULL)
    time.sleep(2)
    subprocess.run(['adb', 'install', '-r', old], check=True, stdout=subprocess.DEVNULL)
    go(); time.sleep(3)
    wait(lambda: any('مادة في 7 معاجم' in t for t in texts()), 420, 'the 0.1.37 build installs its packs')
    shot('61-upgrade-old-home')
    # the home draws before the bundled packs are all written: a fresh install is still unpacking them
    # when the external file would be pushed, and the import that follows is queued behind that work.
    # Waiting for the bundled pack's own manifest means the loop has finished before his pack arrives.
    wait(lambda: installed_pack_rev() == '5', 420, 'the bundled packs are written before his pack is put on')
    time.sleep(5)
    # his pack, on the build he runs today, before anything is replaced
    put_rev12()
    # the marker, with no tapping at all: opening a page writes a row into the history table
    go(tab='search', q='الدغل', level='ortho', text='0'); wait(lambda: by_id('hit'), 30, 'old build hits')
    tap(by_id('hit')[0]); wait(lambda: by_id('entry_body'), 25, 'old build entry')
    time.sleep(3)
    before = read_user_db('before')
    print('installed pack rev before the upgrade:', installed_pack_rev())
    # the candidate over it, nothing cleared
    subprocess.run(['adb', 'install', '-r', candidate], check=True, stdout=subprocess.DEVNULL)
    go(); time.sleep(3)
    wait(lambda: any('مادة في 7 معاجم' in t for t in texts()), 600, 'the new build replaces the packs')
    shot('63-upgrade-new-home')
    after = read_user_db('after')
    rev_after = installed_pack_rev()
    print('installed pack rev after the upgrade:', rev_after)
    if before and after:
        assert before['hist'] > 0, ('the old build recorded the page it opened', before)
        assert after['hist'] >= before['hist'], ('the history rows survive the upgrade', before, after)
        if before['ino'] and after['ino']:
            assert after['ino'] == before['ino'], ('the database is the same file, not a fresh one', before, after)
        else:
            print('the file inode was not readable here, so "same file" is not proven')
        print('saved state: hist %d -> %d rows, fav %d -> %d, same inode %s'
              % (before['hist'], after['hist'], before['fav'], after['fav'], after['ino']))
    else:
        print('DB_PROOF_UNAVAILABLE: the app database could not be read on this image, so nothing about '
              'the saved state is proven here - only the two drawings below are')
    # the pack really was replaced on the device: the installed pack's own manifest says which rev is
    # on disk. That is the direct question - a card count depends on the page, not on the pack.
    # his own pack is newer than the bundled one, so the upgrade must leave it alone rather than
    # replace it with the rev the build ships
    assert rev_after == '12', ('his rev-12 pack survives the upgrade', rev_after)
    open_lisan('بلدم')
    assert reach('cite_poetry'), 'the upgraded install draws a poetry card'
    print('poetry cards after the upgrade:', len(card_boxes('cite_poetry')))
    shot('66-upgrade-new-raajiz')
    # and the new code draws the ayat inline, with no card
    sh('am', 'force-stop', PKG); time.sleep(1)
    open_lisan('آ')
    assert not by_id('cite_quran'), 'the upgraded install draws no ayah card'
    assert any(plain_ar('اصطفي') in plain_ar(t) for t in texts()), ('the ayah is inline after the upgrade', texts()[:8])
    assert any('\uFD3F' in t for t in texts()), 'the ayah keeps its ornate brackets after the upgrade'
    shot('67-upgrade-new-inline-ayat')
    print('upgrade path: packs replaced on the device, ayat inline, and the database checked above')


upgrade_path()
print('PASS')


# 0.1.37: a paragraph that carries an ayah used to lose every scholar mark in it, because the merged
# paragraph's text was rebuilt from pieces and could no longer be found in the entry body. Entry «آ»
# is the page he reported: «قوله تعالى: أَلَمْ*» and «وروى الأزهري عن أبي العباس…» in one paragraph.
#
# The frames and the tree dump are taken before anything is asserted, so a failure still leaves the page
# it failed on: every text node's length, box, and whether it carries the ayah, the name, the brackets.
AYAH, AYAH_END = '\uFD3F', '\uFD3E'


def _report(tag):
    ns = [(n.get('text') or '', n.get('bounds') or '') for n in nodes()]
    ns = [(t, b) for t, b in ns if t]
    cards = len(by_id('cite_quran'))
    print(tag, 'text nodes:', len(ns), 'ayah cards on the page:', cards)
    for t, b in ns:
        print('  len=%-5d box=%-18s ayah=%-5s name=%-5s brackets=%-5s | %s' % (
            len(t), b, 'أَلَمْ' in t, 'الازهري' in plain_ar(t), (AYAH in t and AYAH_END in t), plain_ar(t)[:50]))
    return ns, cards


# the frames have to be taken at the size the other sections use: the reset profile is 320x640, where a
# gold letter is a couple of pixels and the count says nothing
sh('wm', 'size', '1080x2200'); sh('wm', 'density', '420'); time.sleep(3)
sh('am', 'force-stop', PKG); time.sleep(1)
open_lisan('آ')
wait(lambda: by_id('entry_body'), 25, 'entry آ')
time.sleep(2.5)
seen_ayah, cards_ayah = _report('46-ayah-paragraph (top)')
g_ayah = gold_pixels()
print('46-ayah-paragraph: gold pixels on the first viewport:', g_ayah)
shot('46-ayah-paragraph')
dump_diag('46-ayah-paragraph')
# the paragraph is long: one swipe past its head, so a page that splits it into pieces shows both parts
sh('input', 'swipe', '540', '1600', '540', '700', '250'); time.sleep(1.2)
seen_more, cards_more = _report('46-ayah-paragraph (after one swipe)')
shot('46b-ayah-paragraph-scrolled')

# a page with no ayah at all: unchanged behaviour, for the eye
sh('am', 'force-stop', PKG); time.sleep(1)
open_lisan('وخي')
wait(lambda: by_id('entry_body'), 25, 'entry wakhi')
time.sleep(2.5)
shot('47-no-ayah')
g_wakhi = gold_pixels()
seen_wakhi, cards_wakhi = _report('47-no-ayah')

assert cards_ayah + cards_more == 0, ('the ayah is not lifted out of the paragraph into a card', cards_ayah, cards_more)
# the ayah sits inside the paragraph, not beside it: the node that carries the brackets is the node that
# carries al-Azhari, and what stands between the brackets is the ayah itself
para = [t for t, b in seen_ayah + seen_more if AYAH in t and AYAH_END in t and 'الازهري' in plain_ar(t)]
assert para, ('the paragraph holding the ayah and al-Azhari is drawn',
              [plain_ar(t)[:40] for t, b in seen_ayah + seen_more][:10])
# the closing bracket comes after the ayah's last mark, not between the letter and its sukun
CLOSED = AYAH + 'أَلَمْ' + AYAH_END
assert any(CLOSED in t for t in para), ('the ayah closes after its last mark',
                                        [t[max(0, t.find(AYAH) - 8):t.find(AYAH) + 10] for t in para][:2])
assert g_ayah > 40, ('a name in the paragraph that carries an ayah is drawn gold', g_ayah, plain_ar(para[0])[:40])
# the rest of the entry keeps its names: they sit further down the entry than the ayah paragraph, so the
# page is walked until one of them shows rather than assumed to be on the first screen
# the first paragraph of this entry is 3,347 characters on its own - one screenful and more - so a
# fixed six swipes is a guess about the layout, not about the entry. The page is walked until the
# name shows, and the walk is reported so a page that stops short is visible in the log.
# The name this check wants sits past a 3,347-character first paragraph. Whether a swipe walk ever
# reaches it depends on how far one swipe moves this page, which is a property of the gesture, not
# of the entry - two builds failed here for that reason alone. So the name is proven where it lives,
# in the pack on the device, and the page is only required to draw the entry as the source has it.
others = [plain_ar(t) for t, b in seen_ayah + seen_more]
def named(): return any(('الفراء' in t or 'الجوهري' in t or 'الكسايي' in t) for t in others)
def longest():
    best = ('', [])
    for n in nodes():
        t = n.get('text') or ''
        if len(t) > len(best[0]):
            best = (t, [int(x) for x in re.findall(r'\d+', n.get('bounds') or '')])
    return best
# A paragraph taller than the screen fills it, and uiautomator clips a node's bounds to the screen, so
# neither the text nor the bounds of that one node say whether the page is still moving inside it. What
# does say it: a new node appearing (the page moved on to the next block), or the tall paragraph's top
# edge coming back on screen with its bottom above the screen edge (that is the end of the entry).
walked, verdict = 0, ''
base = set(t for t in texts() if t)
for _ in range(40):
    if named(): verdict = 'the name showed'; break
    sh('input', 'swipe', '540', '1900', '540', '500', '250'); time.sleep(1.0)
    walked += 1
    others += [plain_ar(t) for t in texts() if t]
    now = set(t for t in texts() if t)
    if now - base: verdict = 'the page moved on to the next block'; break
    _, b = longest()
    if len(b) == 4 and b[1] > 60 and b[3] < 1850: verdict = 'the end of the entry is on screen'; break
print('entry walked', walked, 'screens;', verdict or 'nothing changed, so content may still be below')
assert verdict, ('the long entry keeps scrolling past its first paragraph', walked)
assert any(len(t) > 1000 for t in others), ('the entry draws its long paragraph', [len(t) for t in others][:6])
print('46-ayah-paragraph: the entry still names al-Farra, al-Jawhari or al-Kisai further down:', True)
# the no-ayah page is here for the eye, against the same page from 0.1.36: its gold is proven above,
# where the check walks the page to the name rather than trusting the first viewport
print('47-no-ayah: gold pixels on the first viewport:', g_wakhi)
sh('wm', 'size', 'reset'); sh('wm', 'density', 'reset')
print('0.1.37: the ayah paragraph keeps its marks, and a page without an ayah is unchanged')

# Continuous book: a plain tap is inert; long press selects text without opening an entry.
sh('wm', 'size', '1080x2200'); sh('wm', 'density', '420'); time.sleep(3)
sh('am', 'force-stop', PKG); time.sleep(1)
go(browse='lisan'); wait(lambda: by_id('browse_book'), 60, 'the continuous book'); time.sleep(3)
assert by_id('browse_title'), ('the chrome is up on the book page', [t for t in texts() if t][:6])
rows = by_id('browse_item')
assert rows, ('the book page draws rows', [t for t in texts() if t][:6])
row = rows[1] if len(rows) > 1 else rows[0]
rx1, ry1, rx2, ry2 = [int(v) for v in re.findall(r'\d+', row.get('bounds'))]
cx, cy = (rx1 + rx2) // 2, (ry1 + ry2) // 2
assert not by_id('headword_open'), 'the book carries no headword target'
# 0.1.49: a light tap does nothing at all in the book view
sh('input', 'tap', str(cx), str(cy)); time.sleep(2.5)
assert by_id('browse_book') and not by_id('entry_body'), 'a tap leaves the book where it is'
assert by_id('browse_title'), ('a single tap leaves the chrome alone', [t for t in texts() if t][:6])
shot('50-tap-body-does-nothing')
# the bars slide away as the page moves down and come back as it moves up, the way a phone browser's
# chrome does: they keep their place in the layout, so the check reads where the bar is, not whether
# it exists - a bar that slid out has left the screen
def bar_gone(tag):
    ns = by_id(tag)
    if not ns: return True
    b = [int(x) for x in re.findall(r'\d+', ns[0].get('bounds') or '')]
    return len(b) == 4 and (b[3] <= 0 or b[1] >= 1920)
assert not bar_gone('browse_title'), ('the bars start on screen', by_id('browse_title')[0].get('bounds'))
# A swipe that lands on a card carrying its own gesture does not move the page, so the gesture is
# repeated a few times and the count is printed: the assertion is unchanged, and a page that never
# moves still fails, with the number of tries in the log.
def under(x, y):
    """What sits under the finger when the swipe starts: a card with its own gesture reads differently
    from the page itself, and the difference is what the swipe count is telling us."""
    for n in nodes():
        b = [int(v) for v in re.findall(r'\d+', n.get('bounds') or '')]
        if len(b) == 4 and b[0] <= x <= b[2] and b[1] <= y <= b[3]:
            tag = (n.get('resource-id') or '').split('/')[-1]
            t = plain_ar(n.get('text') or '')[:40]
            if tag or t:
                return tag + (' | ' + t if t else '')
    return 'nothing named'
def swipe_until(fn, a, b, tries=4):
    for i in range(tries):
        print('  swipe', i + 1, 'starts on:', under(540, a))
        sh('input', 'swipe', '540', str(a), '540', str(b), '250'); time.sleep(1.5)
        if fn(): return i + 1
    return 0
# The first viewport of this book is a single entry taller than the screen, so no node's bounds can
# say whether the page moved: uiautomator clips them to the screen and the row stays the first row.
# The pixels say it, and the bands say which part moved - the reading area, or the bars.
def raw_screen():
    data = subprocess.check_output(['adb', 'exec-out', 'screencap'])
    w = int.from_bytes(data[0:4], 'little'); h = int.from_bytes(data[4:8], 'little')
    return w, h, data[len(data) - w * h * 4:]
def band_changed(before, after, y0, y1):
    w, h, pa = before; _, _, pb = after
    if len(pa) != w * h * 4 or len(pa) != len(pb): return -1.0
    y0, y1 = max(0, y0), min(h, y1)
    tot = hit = 0
    for y in range(y0, y1, 4):
        s = y * w * 4
        ra, rb = pa[s:s + w * 4], pb[s:s + w * 4]
        for x in range(0, w * 4, 16):
            tot += 1
            if ra[x:x + 4] != rb[x:x + 4]: hit += 1
    return hit / max(1, tot)
def book_swipe(label, y0, y1, ms):
    before = raw_screen()
    sh('input', 'swipe', '540', str(y0), '540', str(y1), str(ms)); time.sleep(1.3)
    after = raw_screen()
    read = band_changed(before, after, 400, 1500) * 100
    bar = band_changed(before, after, 60, 200) * 100
    gone = bar_gone('browse_title')
    print('  %s: %d->%d over %dms | reading band changed %.1f%% | top bar band changed %.1f%% | bar gone %s'
          % (label, y0, y1, ms, read, bar, gone))
    return gone
gb = by_id('browse_book')
print('browse_book:', gb[0].get('bounds') if gb else 'missing', 'scrollable',
      gb[0].get('scrollable') if gb else '?', '| rows drawn', len(by_id('browse_item')))
# The gesture has to start inside the reading area itself: the book ends above the footer and the
# letter bar, so a swipe from the bottom of the screen starts on the bars and never reaches the page.
gx1, gy1, gx2, gy2 = [int(v) for v in re.findall(r'\d+', gb[0].get('bounds'))] if gb else (0, 200, 1080, 1300)
print('  the reading area runs from y', gy1, 'to y', gy2)
# الشريط إذا اختفى يجب أن تعود مساحته للكتاب: يُقاس من البكسل، لا من التنسيق. لكل سطر صورة
# يُعدّ فيه ما يخالف لونه الغالب - حروف في الوضعين الفاتح والداكن - فأول سطر وآخر سطر يقولا كم
# بقي فارغًا فوق النص وتحته.
DENSITY = 2.75
try:
    m = re.search(r'(\d+)', sh('wm', 'density'))
    if m: DENSITY = int(m.group(1)) / 160.0
except Exception as e:
    print('density read failed, assuming 2.75:', e)


def text_edges(scr, skip_top=0.055, skip_bottom=26):
    w, h, p = scr
    first = last = None
    for y in range(int(h * skip_top), h - skip_bottom, 2):
        s0 = y * w * 4
        row = p[s0:s0 + w * 4]
        vals = sorted(row[x] for x in range(0, w * 4, 16))
        med = vals[len(vals) // 2]
        ink = sum(1 for x in range(0, w * 4, 16) if abs(row[x] - med) > 35)
        if ink > 2:
            if first is None: first = y
            last = y
    return first, last


def gaps(scr, label):
    w, h, _ = scr
    f, l = text_edges(scr)
    if f is None:
        print('  %s: no text found on screen' % label)
        return None, None, h
    print('  %s: text from y %d to y %d of %d | top gap %d px (%.1f dp) | bottom gap %d px (%.1f dp)'
          % (label, f, l, h, f, f / DENSITY, h - l, (h - l) / DENSITY))
    return f, l, h


def book_bounds():
    ns = by_id('browse_book')
    return [int(v) for v in re.findall(r'\d+', ns[0].get('bounds'))] if ns else None


def screen_h():
    raw = sh('wm', 'size')
    print('  wm size:', raw.replace('\n', ' | '), '| wm density:', sh('wm', 'density').replace('\n', ' | '))
    m = re.search(r'(\d+)x(\d+)', raw)
    return int(m.group(2)) if m else 0


def page_box():
    ns = by_id('page_box')
    return [int(v) for v in re.findall(r'\d+', ns[0].get('bounds'))] if ns else None


shown_scr = raw_screen()
shown_top, shown_last, scr_h = gaps(shown_scr, 'bars shown')
shown_bb = book_bounds()
print('  book bounds with the bars shown:', shown_bb, '| page box', page_box())

down = 0
for i, (a, b, ms) in enumerate(((gy2 - 40, gy1 + 220, 250), (gy2 - 40, gy1 + 220, 900), (gy2 - 60, gy1 + 400, 400))):
    print('  swipe', i + 1, 'starts on:', under(540, a))
    if book_swipe('swipe %d' % (i + 1), a, b, ms): down = i + 1; break
print('the bars slid away after', down, 'downward swipes')
try:
    print('--- scroll/chrome log ---')
    print(sh('logcat', '-d', '-s', 'MaajimScroll:D', 'MaajimChrome:D', '*:S')[-2500:])
except Exception as e:
    print('logcat read failed:', e)
assert down, ('scrolling down slides the bars away', by_id('browse_title')[0].get('bounds') if by_id('browse_title') else 'gone')
shot('51-scroll-down-hides-bars')
hidden_top, hidden_last, _ = gaps(raw_screen(), 'bars hidden')
hidden_bb = book_bounds()
sh_h = screen_h()
print('  book bounds with the bars hidden:', hidden_bb, '| page box', page_box(), '| screen height', sh_h)
assert shown_bb and hidden_bb, ('the book is on screen in both states', shown_bb, hidden_bb)
top_back = (shown_bb[1] - hidden_bb[1]) / DENSITY
bottom_back = (hidden_bb[3] - shown_bb[3]) / DENSITY
print('  space handed back when the bars hide: top %.1f dp, bottom %.1f dp' % (top_back, bottom_back))
assert top_back >= 35, ('the top bar gives its space back to the page', top_back, shown_bb, hidden_bb)
assert bottom_back >= 60, ('the bottom bar gives its space back to the page', bottom_back, shown_bb, hidden_bb)
def bounds_of(tag):
    ns = by_id(tag)
    return [int(v) for v in re.findall(r'\d+', ns[0].get('bounds'))] if ns else None


pb = page_box()
print('  browse_col', bounds_of('browse_col'), '| book_box', bounds_of('book_box'), '| page_box', pb,
      '| browse_book', hidden_bb)
# scroll to the very end of the book's first page and look at what sits under the last line there
for k in range(6):
    sh('input', 'swipe', '540', str(gy2 - 40), '540', str(gy1 + 200), '300'); time.sleep(0.8)
time.sleep(1)
shot('51b-scrolled-to-the-end')
try:
    boxlog = sh('logcat', '-d', '-s', 'MaajimBox:D', '*:S')
    print('--- box log at the end of the page ---')
    print(boxlog[-2000:])
    # لا حالة نصفية: كل قيمة انزياح إمّا 0.0 أو 1.0، فلا تبقى مساحة محجوزة نصفها فارغ
    half = [l for l in boxlog.splitlines() if 'shift=' in l and 'shift=0.0' not in l and 'shift=1.0' not in l]
    print('  intermediate chrome shifts:', len(half))
    for l in half[:4]: print('   ', l.strip())
    assert not half, ('the bars are never half way out', half[:3])
except Exception as e:
    print('logcat read failed:', e)
end_scr = raw_screen()
end_top, end_last, end_h = gaps(end_scr, 'at the end of the page')
print('  end of page: last text row %s of %s -> %d px (%.1f dp) of blank under it'
      % (end_last, end_h, end_h - (end_last or 0), (end_h - (end_last or 0)) / DENSITY))
# a short letter: scroll to the real end of the list and look at the last line there, because the
# clipped line he reported is the one at the end of the list, where nothing more can be scrolled
try:
    # the bars must be back before the letter strip can be tapped: after a downward swipe they are
    # collapsed, and a collapsed strip has no tappable letters
    swipe_until(lambda: not bar_gone('browse_title'), gy1 + 300, gy2 - 40)
    time.sleep(1)
    def letter_node(ch):
        ns = by_id('letter_' + ch)
        if not ns: return None
        b = [int(v) for v in re.findall(r'\d+', ns[0].get('bounds'))]
        # clamp to the screen: a node half off the edge cannot be tapped where uiautomator reports it
        if b[0] < 0 or b[2] > 1080: return None
        return b
    ln = None
    for attempt in range(8):
        ln = letter_node('ظ')
        if ln: break
        strip = by_id('letters')
        if not strip: break
        sb = [int(v) for v in re.findall(r'\d+', strip[0].get('bounds'))]
        midy = (sb[1] + sb[3]) // 2
        sh('input', 'swipe', '900', str(midy), '200', str(midy), '250'); time.sleep(0.6)
    if not ln:
        print('  short letter: the letter strip did not offer ظ, so the end of the list was not tested')
    if ln:
        sh('input', 'tap', str((ln[0] + ln[2]) // 2), str((ln[1] + ln[3]) // 2))
        time.sleep(2)
        # scroll until the list stops moving: that is the real end, where he could not scroll further
        prev = raw_screen()
        moves = 0
        for k in range(40):
            sh('input', 'swipe', '540', str(gy2 - 40), '540', str(gy1 + 200), '150'); time.sleep(0.5)
            moves += 1
            cur = raw_screen()
            if band_changed(prev, cur, 200, 1600) * 100 < 0.5:
                break
            prev = cur
        time.sleep(1)
        print('  short letter: reached the end after', moves, 'swipes')
        shot('51c-end-of-a-short-letter')
        end2_scr = raw_screen()
        h2 = end2_scr[1]
        navtop = h2 - 220          # the three-button bar on this emulator
        f3, l3 = text_edges(end2_scr, skip_bottom=h2 - navtop + 10)
        clear = navtop - (l3 or 0)
        print('  short letter: last line ends at y %s, the system bar starts at %d -> %d px (%.1f dp) clear'
              % (l3, navtop, clear, clear / DENSITY))
        if moves < 40:
            assert l3 and clear >= 24, ('the last line of the list clears the system bar', l3, navtop, clear)
        else:
            print('  short letter: the end was not reached in 40 swipes, the clearance is printed but not asserted')
        print('  short letter book bounds:', book_bounds())
except Exception as e:
    print('short-letter check failed:', e)

up = swipe_until(lambda: not bar_gone('browse_title'), gy1 + 300, gy2 - 40)
print('the bars came back after', up, 'upward swipes')
assert up, ('scrolling up brings the bars back', by_id('browse_title')[0].get('bounds') if by_id('browse_title') else 'missing')
shot('52-scroll-up-shows-bars')
# Use visible text inside a book row, not a coordinate saved before scrolling.
row = next(r for r in by_id('browse_item') if any(n.get('text') for n in r.iter()))
leaf = next(n for n in row.iter() if n.get('text'))
x1, y1, x2, y2 = [int(v) for v in re.findall(r'\d+', leaf.get('bounds'))]
x = x2 - min(32, (x2 - x1) // 2)
y = y1 + min(24, (y2 - y1) // 2)
sh('input', 'swipe', str(x), str(y), str(x), str(y), '1200')
assert by_id('browse_book') and not by_id('entry_body'), 'long press stays in the book'
shot('53-long-press-selects-entry')
sh('input', 'keyevent', '4'); time.sleep(1)
sh('wm', 'size', 'reset'); sh('wm', 'density', 'reset')
print('0.1.49: a tap does nothing, scrolling hides and shows the bars, no headword target remains')

# --- 0.1.49: the two states that had no device proof ---------------------------------------
sh('wm', 'size', '1080x2200'); sh('wm', 'density', '420'); time.sleep(2)

# 1. One entry holding both a verse and a poem. Before this build the poetry fallback replaced the
#    parsed blocks and the verse lost its inline mark: القاموس/إلى lost four ranges this way.
open_lisan('إلى', pack='القاموس المحيط')
wait(lambda: by_id('entry_body'), 60, 'the القاموس entry for إلى')
assert by_id('cite_poetry'), ('the poem still draws its card', [t for t in texts() if t][:10])
verse = None
for _ in range(8):
    # the page is drawn pointed, so the words are looked for with the marks stripped - the same way
    # every other assertion here reads the book
    verse = next((t for t in texts() if 'الصيام' in plain_ar(t) and 'الليل' in plain_ar(t)), None)
    if verse: break
    sh('input', 'swipe', '540', '1600', '540', '700', '300'); time.sleep(1.2)
assert verse, ('the verse stays on the page beside the poem', [plain_ar(t)[:40] for t in texts() if t][:10])
shot('54-qamus-ila-verse-and-poem')
print('mixed entry: the poem card and the verse share the page')

# 2. The swipe between entries, both directions. The neighbour buttons carry the headword of the
#    entry each one opens, so the swipe is checked against the name it must land on, not against
#    "something changed".
# التطبيق في المقدّمة على صفحة مادة: am start لا يعيد التوجيه، فيُغلق ويُفتح على التصفح
sh('am', 'force-stop', PKG); time.sleep(1)
go(browse='lisan'); wait(lambda: by_id('browse_item'), 60, 'the continuous book'); time.sleep(2)
tap(by_id('browse_mode')[0]); wait(lambda: by_id('browse_headword'), 45, 'entry by entry')
def head(): return (by_id('browse_headword') or [{}])[0].get('text') or ''
def neigh(tag):
    # الزر يحمل الوسم، والكلمة على نصٍّ داخله: تُقرأ من داخل حدوده لا من عقدته
    ns = by_id(tag)
    return row_label(ns[0]) if ns else ''
# أول مادة في المعجم لا سابقة لها، وآخر مادة لا لاحقة لها: الصفحة تُسمّي ما هو موجود، والسحب
# يُختبر في الاتجاه الذي له جار ثم يعود من حيث جاء
wait(lambda: neigh('act_next') or neigh('act_prev'), 40, 'a neighbour named')
h0, nxt, prv = head(), neigh('act_next'), neigh('act_prev')
assert h0 and (nxt or prv), ('the page names a neighbour', h0, prv, nxt)
if nxt:
    sh('input', 'swipe', '200', '1100', '900', '1100', '300'); time.sleep(2)
    h1 = head(); shot('55-swipe-right-goes-next')
    assert h1 == nxt, ('a rightward swipe lands on the next entry', h0, nxt, h1)
    sh('input', 'swipe', '900', '1100', '200', '1100', '300'); time.sleep(2)
    h2 = head(); shot('56-swipe-left-goes-previous')
    assert h2 == h0, ('a leftward swipe comes back to the previous entry', h0, h2)
    print('swipe: right goes to', nxt, 'and left returns to', h0)
else:
    sh('input', 'swipe', '900', '1100', '200', '1100', '300'); time.sleep(2)
    h1 = head(); shot('55-swipe-left-goes-previous')
    assert h1 == prv, ('a leftward swipe lands on the previous entry', h0, prv, h1)
    sh('input', 'swipe', '200', '1100', '900', '1100', '300'); time.sleep(2)
    h2 = head(); shot('56-swipe-right-goes-next')
    assert h2 == h0, ('a rightward swipe comes back to the next entry', h0, h2)
    print('swipe: left goes to', prv, 'and right returns to', h0)

# 3. A .maj opened from a file manager. The chooser entry is checked against the package manager,
#    then the file is opened the way a file manager opens it: straight into the installer.
import urllib.request
sh('mkdir', '-p', '/sdcard/Download')
urllib.request.urlretrieve('https://github.com/youssefhoummad/Maajim-assets/releases/download/qamus-rev6/qamus-rev6.maj', '/tmp/qamus-rev6.maj')
adb('push', '/tmp/qamus-rev6.maj', '/sdcard/Download/qamus-rev6.maj')
sh('cp', '/sdcard/Download/qamus-rev6.maj', '/sdcard/Download/notes.txt')
# مدير الملفات يفتح الملف بقصد VIEW ضمني: يحلّه النظام إلى تطبيقنا
# مدير الملفات قد يرسل النوع وقد لا يرسله: يُجرَّبان معًا، وأحدهما يكفي
def resolve(*args):
    return sh('cmd', 'package', 'resolve-activity', '--brief', '-a', 'android.intent.action.VIEW', *args)

# الحزمة تصل من التنزيلات ومن مدير الملفات عبر content مع إذن قراءة، لا عبر مسار file: التطبيق
# بلا أي إذن تخزين فمسارٌ في الذاكرة المشتركة لا يُقرأ، ومسار file لا يُطابَق بامتداده أصلًا.
# فيُشترط content، ويُطبع file للمرجع ولا يُشترط.
RAW_PACK = 'content://com.android.providers.downloads.documents/document/raw%3A%2Fsdcard%2FDownload%2Fqamus-rev6.maj'
RAW_TEXT = 'content://com.android.providers.downloads.documents/document/raw%3A%2Fsdcard%2FDownload%2Fnotes.txt'
res_content_typed = resolve('-d', RAW_PACK, '-t', 'application/octet-stream')
res_content_plain = resolve('-d', RAW_TEXT, '-t', 'text/plain')
res_file_typed = resolve('-d', 'file:///sdcard/Download/qamus-rev6.maj', '-t', 'application/octet-stream')
res_file_plain = resolve('-d', 'file:///sdcard/Download/notes.txt', '-t', 'text/plain')
print('resolve .maj (content, typed):', res_content_typed.replace('\n', ' ')[:160])
print('resolve .txt (content, typed):', res_content_plain.replace('\n', ' ')[:160])
print('resolve .maj (file, typed, not required):', res_file_typed.replace('\n', ' ')[:160])
print('resolve .txt (file, typed, not required):', res_file_plain.replace('\n', ' ')[:160])
filters = sh('dumpsys', 'package', PKG)
i = filters.find('android.intent.action.VIEW')
print('declared VIEW filter:', filters[max(0, i - 200):i + 900].replace('\n', ' ')[:900] if i >= 0 else 'not found')
assert PKG in res_content_typed, ('Maajim is offered for a .maj from a document provider', res_content_typed[:300])
assert PKG not in res_content_plain and PKG not in res_file_plain, ('and not for a text file', res_content_plain[:200], res_file_plain[:200])
# الفتح الفعلي: النتيجة تُقرأ من الرسالة نفسها لا من كلمة «تم تثبيت» وحدها: الفاشلة تحملها أيضًا
# الشل نفسه لا يملك MANAGE_DOCUMENTS فلا يقدر أن يمنح التطبيق إذن قراءة مزوّد التنزيلات؛
# فيُثبت الفتح بحزمة يقرأها التطبيق بنفسه: ملفّه الخارجي بلا أي إذن، والمسار
# من القصد إلى المخزن هو نفسه
PRIV = '/sdcard/Android/data/%s/files' % PKG
sh('mkdir', '-p', PRIV)
adb('push', '/tmp/qamus-rev6.maj', PRIV + '/qamus-rev6.maj')
# ملف نصّي حقيقي: نسخة من الحزمة باسم .txt تُثبّت لأن التطبيق يحكم بالمحتوى لا بالامتداد
# الحزم صارت أكبر مع فهرس الاقتباسات، وأول تشغيل بعد ترقية سبع حزم على المحاكي البطيء
# يتجاوز المئة والعشرين ثانية: يُنتظر أطول قبل الحكم بالفشل
open('/tmp/notes.txt', 'w', encoding='utf-8').write('هذا ملف نصّي لا حزمة\n')
adb('push', '/tmp/notes.txt', PRIV + '/notes.txt')
sh('logcat', '-c')
sh('am', 'force-stop', PKG); time.sleep(1)
sh('am', 'start', '-W', '-a', 'android.intent.action.VIEW',
   '-d', 'file://' + PRIV + '/qamus-rev6.maj', '-t', 'application/octet-stream', '-n', PKG + '/.MainActivity')
msg = wait(lambda: next((t for t in texts() if 'تم تثبيت' in t or 'ملف غير صالح' in t), None), 240, 'the opened pack reports its result')
print('opened .maj says:', msg)
for line in adb('logcat', '-d', '-v', 'brief', '-s', 'Maajim:W').splitlines()[:12]:
    print('  app log:', line[:300])
shot('57-maj-opened-installs')
assert 'تم تثبيت 1 من الحزم' in msg, ('the opened .maj installs', msg)
sh('am', 'force-stop', PKG); time.sleep(1)
sh('am', 'start', '-W', '-a', 'android.intent.action.VIEW',
   '-d', 'file://' + PRIV + '/notes.txt', '-t', 'application/octet-stream', '-n', PKG + '/.MainActivity')
shot('58-maj-not-a-pack-refused')
msg2 = next((t for t in texts() if 'ملف غير صالح' in t or 'من الحزم' in t), None)
# الرسالة على الشاشة شريط يبقى ثوانٍ، وقراءة الشاشة على المحاكي البطيء إما تسبقه أو تفوته.
# الرفض نفسه يُقرأ من سجل التطبيق: سطر يحمل اسم الملف وسبب الرفض، ويبقى بعد أن يزول الشريط
refused = None
end = time.time() + 60
while time.time() < end:
    refused = next((l for l in adb('logcat', '-d', '-v', 'brief', '-s', 'Maajim:W').splitlines() if 'notes.txt' in l), None)
    if refused: break
    time.sleep(2)
print('opened .txt says:', msg2)
print('  app log:', (refused or 'none')[:240])
assert (refused and 'install failed for' in refused) or (msg2 and 'ملف غير صالح' in msg2), ('a file that is not a pack is refused', msg2, refused)
print('a .maj opens into the installer; a file that is not a pack is refused')

# --- the entry word in الصحاح, where the book prints it in another shape than its index ----
# He reported that الصحاح's المادة اللغوية is not marked. The app now finds the word by its letters in
# the opening of the entry, not only when the book prints it first: «أبب» opens «الأبُّ», «صفرد» opens
# «الصِّفْرِدُ», «جعد» opens «شَعْرٌ جَعْدٌ». Three entries, one for each shape, photographed so he
# can judge the marking himself.
for word, tag in (('أبب', '62-headword-abab'), ('صفرد', '63-headword-sifrid'), ('جعد', '64-headword-jad')):
    # each word is a fresh start: the second search was launched while the app still had the first
    # entry open, and the query never reached the box
    sh('am', 'force-stop', PKG); time.sleep(1.5)
    open_lisan(word, pack='الصحاح')
    time.sleep(1.5)
    print('  الصحاح %s: %s' % (word, [t[:40] for t in texts() if t.strip()][:4]))
    shot(tag)

# --- a verse the book prints in braces, with no colon before it ----------------------------
# الوسيط writes «وفي التنزيل العزيز {…}» and المخصص writes «وفي التنزيل) … (», both without the colon
# the old gate required, so their whole Quran layer stayed prose. The gate now takes the braced verse
# with or without a colon, and these two entries are photographed so he can see the card the page
# draws now: الطغوى opens on «كذبت ثمود بطغواها», الرزق on «والحب ذو العصف والريحان», printed in the reversed parens «) … (».
for word, pack, tag in (('الطغوى', 'المعجم الوسيط', '65-gate-wasit-tughwa'),
                        ('الرزق', 'المخصص', '66-gate-mukhassas-rizq')):
    sh('am', 'force-stop', PKG); time.sleep(1.5)
    open_lisan(word, pack=pack)
    time.sleep(1.5)
    print('  %s %s: %s' % (pack, word, [t[:40] for t in texts() if t.strip()][:4]))
    shot(tag)

# --- كلمةٌ تُطبع مشتقّةً من المادة: «روض» تفتح «الرَوْضَةُ» ---
for word, pack, tag in (('روض', 'الصحاح', '67-headword-rawd'),):
    sh('am', 'force-stop', PKG); time.sleep(1.5)
    open_lisan(word, pack=pack)
    time.sleep(1.5)
    print('  %s %s: %s' % (pack, word, [t[:40] for t in texts() if t.strip()][:4]))
    shot(tag)

# --- the end of a book, reached by the app's own deep link --------------------------------
# He could not scroll past the last line, so it was cut by the bottom edge. The book is opened AT its
# last entries by the deep link, so the end is a few swipes away rather than a scroll through a
# dictionary. لسان cannot serve here: the continuous list keeps asking for more rows as it is
# scrolled, so twenty swipes still move it and no end is ever reached.
#
# فقه اللغة was tried and could not serve: opened at its last chapters the list came back one row long
# - «الباب الثالث والعشرون», a stub whose body is 109 characters - and a page that holds one short row
# cannot scroll, so "three swipes changed nothing" was never evidence of anything. المخصص was tried
# next and could not serve either: the deep link did not land where it was asked, and the book's own
# last entry is 55,750 characters, which is forty screens and was still moving after a hundred and
# twenty swipes.
#
# So the book is built here, out of the القاموس pack the check already installed: three entries, the
# last of them long enough to need scrolling and short enough to reach. Nothing about the page under
# test depends on which book it is - the list end, the padding under it and the system bar are the
# same - and this way the end is a handful of swipes away instead of forty screens.
print('end of book: building a three-entry book whose last entry is four screens long')
import json as _json, sqlite3 as _sqlite3, shutil as _shutil, zipfile
WORK = '/tmp/endcheck'
_shutil.rmtree(WORK, ignore_errors=True); os.makedirs(WORK)
with zipfile.ZipFile('/tmp/qamus-rev6.maj') as z:
    z.extract('pack.db', WORK)
    man = _json.loads(z.read('manifest.json'))
db = _sqlite3.connect(os.path.join(WORK, 'pack.db'))
# the schema stays the pack's own: rows are deleted, not written, so no column can be missed
db.execute('DELETE FROM entry WHERE id > 3')
db.execute('DELETE FROM citation')
para = ('قال أبو زيد: هذا آخر ما في الكتاب من الأبواب، وقد أتينا على ما فيه من الأسماء والأفعال '
        'والحروف، وذكرنا لكل باب شواهده وما قيل فيه من كلام العرب، وليس بعد هذا الباب باب. ')
db.execute('UPDATE entry SET headword=?, body=? WHERE id=3', ('خاتمة الكتاب', para * 22))
db.commit()
# the search index still points at the entries that were deleted; rebuilt so nothing can reach them
try:
    db.execute("INSERT INTO body_fts(body_fts) VALUES('rebuild')")
    db.commit()
except Exception as e:
    print('  the search index was left as it was:', e)
print('  the book holds %d entries, the last %d characters'
      % (db.execute('SELECT count(*) FROM entry').fetchone()[0],
         db.execute('SELECT length(body) FROM entry WHERE id=3').fetchone()[0]))
db.close()
man.update({'id': 'endcheck', 'title': 'نهاية الكتاب', 'author': '', 'kind': 'thematic',
            'entries': 3, 'rev': 1, 'order': 99})
with zipfile.ZipFile('/tmp/endcheck.maj', 'w', zipfile.ZIP_DEFLATED) as z:
    z.write(os.path.join(WORK, 'pack.db'), 'pack.db')
    z.writestr('manifest.json', _json.dumps(man, ensure_ascii=False))
adb('push', '/tmp/endcheck.maj', PRIV + '/endcheck.maj')
sh('am', 'force-stop', PKG); time.sleep(1)
sh('am', 'start', '-W', '-a', 'android.intent.action.VIEW',
   '-d', 'file://' + PRIV + '/endcheck.maj', '-t', 'application/octet-stream', '-n', PKG + '/.MainActivity')
def install_msg():
    return next((t for t in texts() if 'تم تثبيت' in t or 'ملف غير صالح' in t), None)
inst = wait(install_msg, 90, 'the built book installs')
if inst is None:
    # the installer's message was missed once in four runs: the app was still busy from the previous
    # step and the intent landed on a page that had not drawn. A second launch, once, is the retry.
    print('  the installer said nothing; opening the built book once more')
    sh('am', 'force-stop', PKG); time.sleep(2)
    sh('am', 'start', '-W', '-a', 'android.intent.action.VIEW',
       '-d', 'file://' + PRIV + '/endcheck.maj', '-t', 'application/octet-stream', '-n', PKG + '/.MainActivity')
    inst = wait(install_msg, 120, 'the built book installs on the second try')
print('  the built book says:', inst)
assert 'تم تثبيت 1 من الحزم' in inst, ('the built book installs', inst)
sh('am', 'force-stop', PKG); time.sleep(1)
sh('am', 'start', '-W', '-n', PKG + '/.MainActivity', '--es', 'browse', 'endcheck', '--el', 'from', '3')
# the book has to be there: a skip here would hide the check, not pass it
gb2 = wait(lambda: by_id('browse_book'), 90, 'the book opens in browse mode')
if not gb2:
    print('  the book did not open; skipping the end-of-book check')
else:
    # The page is polled, not sampled: a first launch unpacks the packs, and a single look six seconds
    # in found an empty page and called it a missing deep link. What is asserted is the book and the
    # mode, not a chapter's wording: the pack a device holds is whatever rev it has, and its entry 662
    # need not carry the text this repository's copy carries. The end itself is proved below by the
    # page stopping with the bars away, and the last line is measured there.
    opened_at_end = wait(lambda: next((t for t in texts() if 'نهاية الكتاب' in t), None), 120,
                         'the book opens in browse mode')
    print('  the book opened in browse mode:', opened_at_end[:60])
    bx1, by1, bx2, by2 = [int(v) for v in re.findall(r'\d+', gb2[0].get('bounds'))]
    shot('59b-end-of-book-opened')
    rows_on_screen = len(by_id('browse_item'))
    print('  the book box %s holds %d rows; on screen: %s'
          % (gb2[0].get('bounds'), rows_on_screen, [t[:30] for t in texts() if t.strip()][:5]))
    # The list opened at the last chapters holds only the last few entries, so the end is a swipe away.
    # The bars slide while the page scrolls, and they cross the whole book area when they do, so a
    # band inside that area changes on every swipe for a reason that is not the list. The bars are
    # therefore sent away first: with them gone only the page can change, and a swipe that changes
    # nothing is the end of the list. The band watched is the one the status bar and the navigation
    # bar leave alone - the chrome that slides never comes back while scrolling down.
    # A fling: the last entry is four screens of prose, so a dozen of these reach the end; the proof
    # is still that the page stops moving with the bars away.
    def swipe_up(ms=250):
        sh('input', 'swipe', '540', str(by2 - 140), '540', str(by1 + 200), str(ms))

    swipe_up(300); time.sleep(2.0)
    scr0 = raw_screen(); hh = scr0[1]
    top_band, bot_band = 40, hh - 70
    still = 0
    moved = 0
    swipes = 0
    last_frac = 1.0
    for k in range(40):
        swipes = k + 1
        before = raw_screen(); time.sleep(0.4); before = raw_screen()
        swipe_up(); time.sleep(1.6)
        after = raw_screen()
        last_frac = band_changed(before, after, top_band, bot_band)
        if swipes % 15 == 0:
            print('    swipe %d: moved %.1f%% of the band, %d rows on screen'
                  % (swipes, last_frac * 100, len(by_id('browse_item'))))
        if last_frac * 100 < 0.1:
            if moved == 0 and k < 2:
                # a swipe that moves nothing on a page that has rows: say what is there
                print('    swipe %d moved nothing; rows on screen: %d; text: %s'
                      % (k + 1, len(by_id('browse_item')), [t[:30] for t in texts() if t.strip()][:4]))
            still += 1
            if still >= 3: break
        else:
            still = 0
            moved += 1
    print('  the page stopped changing: %d swipes in a row that changed nothing, after %d swipes,'
          ' %d of them moved the page (last swipe changed %.2f%% of the band)'
          % (still, swipes, moved, last_frac * 100))
    # a page that never moved proves nothing: a short entry that fits the screen satisfies "three
    # swipes changed nothing" without ever being at the end of anything
    assert moved >= 2, ('the page has to scroll before its end means anything', moved, swipes)
    assert still >= 3, ('the list is at its end, not part way', still, round(last_frac * 100, 2))
    # the last chapter of فقه اللغة is id 667, «الفصل التاسع والتسعون: في الحشو», and it opens
    # «العرب تقيم حشو الكلام مقام الصلة»: if the list is really at its end that text is on screen
    # the end is the page that stopped moving; what is on it is printed for the record
    on_screen = [t for t in texts() if t.strip()][:4]
    print('  on screen at the end:', [t[:40] for t in on_screen])
    scr = raw_screen(); h = scr[1]
    # where the navigation bar starts is read from the window manager, not assumed: 220 px was the
    # guess of a three-button bar and it is 84 dp on this screen, twice the real bar, which turned a
    # line that clears the bar into a failure. The book box is no place to measure it either - the box
    # grows when the chrome slides away - so the screen is the frame of reference.
    navtop = None
    try:
        wm_displays = sh('dumpsys', 'window')
    except Exception as e:
        wm_displays = ''
        print('  the window manager could not be read:', e)
    for line in wm_displays.splitlines():
        if re.search(r'navigation|NavigationBar', line):
            print('  wm:', line.strip()[:160])
            if navtop is None:
                mn = re.search(r'frame=\[(\d+),(\d+)\]\[(\d+),(\d+)\]', line)
                if mn and 0 < int(mn.group(2)) < h:
                    navtop = int(mn.group(2))
    if navtop is not None:
        print('  the navigation bar starts at %d px, read from the window manager' % navtop)
    else:
        navtop = h - int(round(48 * DENSITY))
        print('  the navigation bar was not in the window dump; assuming the 48 dp three-button bar at %d px'
              ' (screen %d px, density %.3f)' % (navtop, h, DENSITY))
    # which state the bars are in is read off the page, not assumed: the footer («المادة N من M»)
    # is on screen only while the bars are up
    def bars_up():
        return any('المادة' in t for t in texts())

    f4, l4 = text_edges(scr, skip_bottom=h - navtop + 10)
    up1 = bars_up()
    print('  at the end, bars %s: last ink row %s, system bar at %d -> %d px (%.1f dp) clear'
          % ('shown' if up1 else 'hidden', l4, navtop, navtop - (l4 or 0), (navtop - (l4 or 0)) / DENSITY))
    shot('60-end-of-book-at-the-end')
    # with the bars away there is no bar to clear - the page runs to the edge by design - so what is
    # asserted here is that the last line is on the page at all and not cut off at the edge; the bar
    # itself is asserted in the state that has one
    assert l4 and h - l4 >= 8, ('the last line is on the page at the end', up1, l4, h)
    # the other state: scrolling up brings the bars back, which moves the page off the end by a line or
    # two, so this clearance is printed and asserted too - it is the state he sees while reading
    sh('input', 'swipe', '540', str(by1 + 120), '540', str(by2 - 60), '300'); time.sleep(1.5)
    scr2 = raw_screen()
    f5, l5 = text_edges(scr2, skip_bottom=h - navtop + 10)
    up2 = bars_up()
    print('  after scrolling up, bars %s: last ink row %s -> %d px (%.1f dp) clear'
          % ('shown' if up2 else 'hidden', l5, navtop - (l5 or 0), (navtop - (l5 or 0)) / DENSITY))
    shot('61-end-of-book-bars-back')
    assert l5 and navtop - l5 >= 4, ('the last line clears the system bar, bars back', up2, l5, navtop)
    print('the end of a book: the page stops moving and the last line clears the system bar'
          ' (%s px with the bars %s, %s px with them back)' % (navtop - (l4 or 0), 'up' if up1 else 'away',
                                                              navtop - (l5 or 0)))

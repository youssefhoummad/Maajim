"""Parse OpenITI mARkdown thematic dictionaries into topic sections."""
import re

PAGE = re.compile(r'PageV(\d+)P(\d+)')
MS = re.compile(r'\s*ms\d{3,5}\s*')
FN = re.compile(r'(?<=[\u0621-\u064a])\d+(?![\d])')
AUTH_LEAD = re.compile(r'^(?:(?:ابن|أبو|أبي|أبا|صاحب)\s+\S+|سيبويه|الأصمعي|الفارسي|ثعلب|قطرب|الفراء|الكسائي|اللحياني)\b')
HEAD_PREFIX = re.compile(r'^(\|+|\$\s*\d*\s*-?|\|\s*\d+\s*-)\s*')

def clean_title(t):
    t = t.strip()
    for _ in range(3): t = HEAD_PREFIX.sub('', t).strip()
    t = FN.sub('', MS.sub(' ', t))
    t = re.sub(r'^\(+|\)+$', '', t.strip()).strip()
    t = re.sub(r'^\d+\s*-\s*', '', t).strip().strip('،:.-؛ ').strip()
    return re.sub(r'\s+', ' ', t)

def clean_body(s):
    s = PAGE.sub('', s); s = FN.sub('', s); s = MS.sub(' ', s).replace('%~%', ' ... ')
    return re.sub(r'[ \t]+', ' ', s).strip()

def parse(path, mode):
    """mode: 'mukhassas' (kitab/bab/section) or 'fiqh' (bab/fasl)."""
    raw = open(path, encoding='utf-8').read().split('#META#Header#End#', 1)[1]
    events = []  # ('h', level, text) | ('p', text) | ('page', vol, page)
    para = None
    for line in raw.split('\n'):
        if line.startswith('######OpenITI#'): continue
        m = PAGE.search(line)
        if line.startswith('### '):
            if para is not None: events.append(('p', para)); para = None
            body = line[4:]
            lvl = len(re.match(r'\|*', body).group(0)) or 1
            events.append(('h', lvl, body))
            continue
        if line.startswith('# ') or line.startswith('~~'):
            txt = line[2:] if line.startswith('# ') else line[2:]
            if line.startswith('# ') and para is not None: events.append(('p', para)); para = None
            para = (para + ' ' + txt) if para else txt
        elif not line.strip():
            continue
        else:
            para = (para + ' ' + line) if para else line
        if m:
            if para is not None: events.append(('p', para)); para = None
            events.append(('page', int(m.group(1)), int(m.group(2))))
    if para is not None: events.append(('p', para))
    # merge consecutive headers
    merged = []
    for ev in events:
        if ev[0] == 'h' and merged and merged[-1][0] == 'h' and (not clean_title(merged[-1][2]) or re.fullmatch(r'[\d\s\-]+', clean_title(merged[-1][2]))):
            prev = merged[-1]; merged[-1] = ('h', prev[1], prev[2] + ' ' + ev[2])
        else: merged.append(ev)
    sections = []; cur = None; kitab = 'المقدمة'; bab = ''; pend = []
    def flush():
        nonlocal cur
        if cur and cur['paras']:
            cur['body'] = '\n'.join(p for p in (clean_body(x) for x in cur['paras']) if p)
            if len(cur['body']) >= 20: sections.append(cur)
        cur = None
    def new(title, p1, p2):
        nonlocal cur
        flush(); cur = dict(headword=title, path1=p1, path2=p2, paras=[], vol=None, page=None); pend.append(cur)
    new(kitab if mode == 'mukhassas' else 'المقدمة', kitab if mode == 'mukhassas' else 'المقدمة', '')
    for ev in merged:
        if ev[0] == 'h':
            t = clean_title(ev[2])
            if not t or re.fullmatch(r'[\d\s\-]+', t): continue
            if mode == 'mukhassas':
                if re.match(r'^(السفر|الجزء|المجلد)\b', t) or 'من كتاب المخصص' in t: continue
                # a 'heading' that is really a statement opened by an authority's name (ابن السكيت صقلت السيف ...) is
                # body text the source mis-tagged: keep it in the section it belongs to, never as its own entry
                if AUTH_LEAD.match(t) and len(t.split()) >= 5 and cur is not None:
                    cur['paras'].append(t); continue
                if re.match(r'^كتاب\b', t) and ev[1] == 1: kitab, bab = t, ''; new(t, kitab, '')
                elif re.match(r'^(باب|هذا باب)\b', t): bab = t; new(t, kitab, bab)
                else: new(t, kitab, bab)
            else:
                if ev[1] == 1: kitab, bab = t, ''; new(t, t, '')
                else: new(t, kitab, '')
        elif ev[0] == 'p':
            if cur is not None: cur['paras'].append(ev[1])
        else:
            for s in pend:
                if s['page'] is None: s['vol'], s['page'] = ev[1], ev[2]
            pend[:] = [s for s in pend if s['page'] is None]
    flush()
    return sections

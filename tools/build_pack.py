#!/usr/bin/env python3
"""Build .maj packs (zip: pack.db + manifest.json) from the mysamai/m3ajim parquet files."""
import sys, os, json, sqlite3, zipfile, re, time
import pyarrow.parquet as pq
import thematic
from norm import norm, plain, root_candidates, strip_al
SRC = os.environ.get('M3_SRC', os.path.expanduser('~'))
OUT = os.environ.get('M3_OUT', os.path.expanduser('~/maajim/packs'))
LICENSE = {'name': 'CC BY-NC 4.0', 'url': 'https://creativecommons.org/licenses/by-nc/4.0/',
  'source': 'mysamai/m3ajim (Hugging Face)', 'source_url': 'https://huggingface.co/datasets/mysamai/m3ajim',
  'note': 'للاستعمال غير التجاري فقط، مع ذكر المصدر.'}
OI = os.environ.get('M3_OI', os.path.expanduser('~/src'))
OI_LICENSE = {'name': 'CC BY-NC-SA 4.0', 'url': 'https://creativecommons.org/licenses/by-nc-sa/4.0/',
  'source': 'OpenITI corpus release 2025.1.9', 'source_url': 'https://github.com/OpenITI',
  'note': 'غير تجاري، مع ذكر المصدر والمشاركة بالمثل. النص من المكتبة الشاملة عبر OpenITI.'}
THEMATIC = {
 'mukhassas': dict(file='mukh.txt', mode='mukhassas', title='المخصص', author='ابن سيده (ت 458 هـ)', order=6,
   cite='ترقيم الأجزاء والصفحات مأخوذ من علامات OpenITI للنسخة الرقمية (طبعة خليل إبراهم جفال، دار إحياء التراث العربي 1996) وقد يختلف عن المطبوع بصفحة.'),
 'fiqhlugha': dict(file='fiqh.txt', mode='fiqh', title='فقه اللغة وسر العربية', author='الثعالبي (ت 429 هـ)', order=7,
   cite='ترقيم الصفحات مأخوذ من علامات OpenITI للنسخة الرقمية (طبعة عبد الرزاق المهدي، إحياء التراث العربي 2002) وقد يختلف عن المطبوع بصفحة.'),
}
PACKS = {
 'lisan':  dict(src='لسان العرب', title='لسان العرب', author='ابن منظور (ت 711 هـ)', kind='root', order=1),
 'sihah':  dict(src='الصّحّاح في اللغة', title='الصحاح', author='الجوهري (ت 393 هـ)', kind='root', order=2),
 'maqayis':dict(src='مقاييس اللغة', title='مقاييس اللغة', author='ابن فارس (ت 395 هـ)', kind='root', order=3),
 'qamus':  dict(src='القاموس المحيط', title='القاموس المحيط', author='الفيروزآبادي (ت 817 هـ)', kind='word', order=4),
 'jamhara':dict(src='جمهرة اللغة', title='جمهرة اللغة', author='ابن دريد (ت 321 هـ)', kind='root', order=5),
}
def build(pid, roots, words, rootset):
    p = PACKS[pid]; rows = [r for r in roots if r['dictionary_name'] == p['src']]
    path = f'/tmp/{pid}.db'
    if os.path.exists(path): os.remove(path)
    db = sqlite3.connect(path)
    db.executescript('''PRAGMA journal_mode=OFF; PRAGMA page_size=4096;
    CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT);
    CREATE TABLE entry(id INTEGER PRIMARY KEY, headword TEXT NOT NULL, hw_plain TEXT NOT NULL, hw_norm TEXT NOT NULL, root TEXT, root_norm TEXT, body TEXT NOT NULL, path1 TEXT, path2 TEXT, vol INTEGER, page INTEGER);
    CREATE TABLE form(w_norm TEXT NOT NULL, entry_id INTEGER NOT NULL, pos INTEGER);
    CREATE VIRTUAL TABLE body_fts USING fts4(content="", tokenize=unicode61, body_norm);''')
    n = 0
    for i, r in enumerate(sorted(rows, key=lambda r: r['id']), 1):
        hw = r['root'].strip(); body = r['definition'].replace('\r','').strip()
        if p['kind'] == 'root':
            root = re.sub(r'[\s\-\[\]]', '', hw); hwn = norm(root); rn = hwn
        else:
            hwn = norm(hw); cands = root_candidates(hw)
            rn = next((c for c in cands if c in rootset), strip_al(hwn)); root = rn
        db.execute('INSERT INTO entry VALUES(?,?,?,?,?,?,?,NULL,NULL,NULL,NULL)', (i, hw, plain(hw), hwn, root, rn, body))
        db.execute('INSERT INTO body_fts(docid, body_norm) VALUES(?,?)', (i, norm(body)))
        r['_new'] = i; n += 1
    nforms = 0
    if pid == 'lisan':
        idmap = {r['id']: r['_new'] for r in rows}
        seen = set()
        for w in words:
            e = idmap.get(w['root_id'])
            if not e: continue
            wn = norm(w['word']); k = (wn, e)
            if k in seen: continue
            seen.add(k); db.execute('INSERT INTO form VALUES(?,?,?)', (wn, e, w['first_position'])); nforms += 1
    finish(db, pid, p, n, nforms, path)

def finish(db, pid, p, n, nforms, path, lic=LICENSE, cite=None, kind=None):
    db.execute('CREATE INDEX idx_path ON entry(path1, path2)'); db.execute('CREATE INDEX idx_plain ON entry(hw_plain)'); db.execute('CREATE INDEX idx_hw ON entry(hw_norm)'); db.execute('CREATE INDEX idx_root ON entry(root_norm)')
    db.execute('CREATE INDEX idx_form ON form(w_norm)')
    man = dict(id=pid, title=p['title'], author=p['author'], kind=kind or p['kind'], order=p['order'], entries=n, forms=nforms,
      format=1, license=lic, citation=cite or 'لا تتوفر أرقام الأجزاء والصفحات في هذا المصدر؛ يُحال إلى المعجم والمادة فقط.')
    for k, v in man.items(): db.execute('INSERT INTO meta VALUES(?,?)', (k, json.dumps(v, ensure_ascii=False)))
    db.commit(); db.execute('VACUUM'); db.close()
    out = f'{OUT}/{pid}.maj'
    with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        z.write(path, 'pack.db'); z.writestr('manifest.json', json.dumps(man, ensure_ascii=False, indent=1))
    print(pid, n, 'entries', nforms, 'forms', os.path.getsize(path)//1024, 'KB db', os.path.getsize(out)//1024, 'KB maj')
if __name__ == '__main__':
    pq_pids = [p for p in (sys.argv[1:] or ['lisan','sihah','maqayis','qamus']) if p in PACKS]
    if pq_pids:
        roots = pq.read_table(f'{SRC}/roots.parquet', columns=['id','dictionary_name','root','definition']).to_pylist()
        words = pq.read_table(f'{SRC}/words.parquet', columns=['root_id','word','first_position']).to_pylist()
        os.makedirs(OUT, exist_ok=True)
        rootset = {norm(re.sub(r'[\s\-\[\]]', '', r['root'])) for r in roots if r['dictionary_name'] in (PACKS['lisan']['src'], PACKS['sihah']['src'], PACKS['maqayis']['src'])}
        for pid in pq_pids: build(pid, roots, words, rootset)
    os.makedirs(OUT, exist_ok=True)

# ----------------------------------------------------------- كتاب العين
# Pack id 'ayn': al-Khalil's Kitab al-Ayn from the OpenITI Shamela0001682 text.
# Entries (المواد) start a paragraph as «# عض: ...». Every باب heading lists its
# letter permutations (تقاليب); a candidate headword is accepted when its letters
# match one of the listed combos. Chapters without a combo list (الرباعي، اللفيف)
# accept freely minus discourse/prefixed false positives. In weak-letter chapters
# (المعتلة) و/ي/أ are interchangeable, so they collapse to one letter for matching.
AYN = dict(file='ayn.txt', title='العين', author='الخليل بن أحمد الفراهيدي (ت 170 هـ)', kind='root', order=8,
  cite='ترقيم الأجزاء والصفحات مأخوذ من علامات OpenITI للنص الرقمي (الشاملة، تحقيق د. مهدي المخزومي ود. إبراهيم السامرائي، دار ومكتبة الهلال) وقد يختلف عن المطبوع بصفحة. هوامش التحقيق غير موجودة في هذا المصدر.')
_AYN_LN = {'همزه':'ء','همز':'ء','الف':'ا','باء':'ب','تاء':'ت','ثاء':'ث','جيم':'ج','حاء':'ح','خاء':'خ','دال':'د',
  'ذال':'ذ','راء':'ر','زاي':'ز','سين':'س','شين':'ش','صاد':'ص','ضاد':'ض','طاء':'ط','ظاء':'ظ','عين':'ع','غين':'غ',
  'فاء':'ف','قاف':'ق','كاف':'ك','لام':'ل','ميم':'م','نون':'ن','هاء':'ه','واو':'و','ياء':'ي'}
_AYN_STOP = re.compile(r'^و?(مستعمل|مستعمله|مهمل|مهمله)(ان|ين|ات|ا)?$|^(يستعمل|فقط|وجوهها|كلها|مستعملا)$')
_AYN_DROP = set(norm(x) for x in 'باب من اللفيف الحروف المعتلة الثلاثي الثنائي المضاعف الصحيح حرف معهما ومعهما وما زاد على في الرباعي'.split())
_AYN_WEAK = set('واي')
_AYN_ENTRY = re.compile('^# ([\u0621-\u064a]{2,6}):\\s*(.*)')
_AYN_FNREF = re.compile('«\\d+»')
_AYN_BLACK = set(norm(x) for x in ['أي','قال','وقال','فقال','يقال','ويقال','فيقال','يعني','ويعني','تقول','وتقول',
  'قوله','وقوله','وقيل','قيل','أراد','أرادت','يريد','ويروي','يروي','ويروى','قالوا','وقالوا','معناه','وهي','وقولهم','ويقرأ','فأي','وأي','يقول','ويقول','وهو'])
_AYN_PFX = ('ال','وال','فال','بال','كال','لل','ولل','فلل')

def _ayn_key(s): return norm(s).replace('ء', 'ا')
def _ayn_collapse(s): return s.replace('و', 'ا').replace('ي', 'ا')
def _ayn_name(t):
    if t.startswith('و') and len(t) > 2: t = t[1:]
    if t.startswith('ال'): t = t[2:]
    return _AYN_LN.get(t)

def _ayn_bab(h):
    """Parse a باب heading -> (combos set of sorted-letter keys, weak-letter chapter flag)."""
    hn = norm(re.sub('[()\\-–—]', '،', h))
    weak = ('لفيف' in hn) or ('معتل' in hn)
    base = set(); parts = hn.split('،')
    for pi, part in enumerate(parts):
        toks = [t for t in part.split() if re.fullmatch('[\u0621-\u064a]+', t)]
        clean = []
        for t in toks:
            if _AYN_STOP.match(t) or t in _AYN_DROP: continue
            nm = _ayn_name(t)
            if nm: base.add(nm); continue
            clean.append(t)
        if not clean: continue
        letters = _ayn_key(''.join(clean))
        if set(letters) <= _AYN_WEAK and len(letters) >= 3 and pi <= 1: weak = True
    if weak: base |= _AYN_WEAK
    combos = set()
    for pi, part in enumerate(parts):
        toks = [t for t in part.split() if re.fullmatch('[\u0621-\u064a]+', t)]
        clean = [t for t in toks if not _AYN_STOP.match(t) and t not in _AYN_DROP and not _ayn_name(t)]
        if not clean: continue
        letters = _ayn_key(''.join(clean))
        if set(letters) <= _AYN_WEAK and len(letters) >= 4 and pi <= 1: continue
        if 2 <= len(letters) <= 5 and base and set(letters) <= base:
            if weak: letters = _ayn_collapse(letters)
            combos.add(''.join(sorted(letters)))
    return combos, weak

def _ayn_clean(s):
    s = thematic.PAGE.sub('', s); s = _AYN_FNREF.sub('', s); s = thematic.FN.sub('', s); s = thematic.MS.sub(' ', s)
    return re.sub('[ \t]+', ' ', s).strip()

def build_ayn():
    raw = open(os.path.join(OI, AYN['file']), encoding='utf-8').read().split('#META#Header#End#', 1)[1]
    entries = []; cur = None; started = False; combos = set(); weak = False; lafif = False; bab = ''
    lastpage = (None, None)
    def flush():
        nonlocal cur
        if cur is None: return
        body = '\n'.join(p for p in (_ayn_clean(x) for x in cur['paras']) if p)
        if len(body) >= 10:
            vol, page = cur['pages'][0] if cur['pages'] else cur['last']
            entries.append(dict(hw=cur['hw'], body=body, bab=cur['bab'], vol=vol, page=page))
        cur = None
    for line in raw.split('\n'):
        if line.startswith('######OpenITI#'): continue
        m = re.match('^### \\| (.*)', line)
        if m:
            h = m.group(1).strip().strip('()').strip()
            if h.startswith('باب'):
                flush(); started = True
                combos, weak = _ayn_bab(h)
                lafif = 'لفيف' in norm(h)
                bab = re.sub(' +', ' ', thematic.MS.sub(' ', m.group(1).strip())).strip()
            continue
        if not started: continue
        pm = thematic.PAGE.search(line)
        em = _AYN_ENTRY.match(line)
        if em:
            hw = em.group(1); k = _ayn_key(hw)
            kk = ''.join(sorted(_ayn_collapse(k) if weak else k))
            ok = (norm(hw) not in _AYN_BLACK and not hw.startswith(_AYN_PFX) and len(hw) >= 2) if (lafif or not combos) else (kk in combos)
            if ok:
                flush()
                cur = dict(hw=hw, paras=[em.group(2)], bab=bab, pages=[], last=lastpage)
        elif line.startswith('# ') or line.startswith('~~'):
            if cur is not None:
                txt = line[2:]
                if line.startswith('~~') and cur['paras']: cur['paras'][-1] += ' ' + txt
                else: cur['paras'].append(txt)
        if pm:
            pg = (int(pm.group(1)), int(pm.group(2)))
            if cur is not None: cur['pages'].append(pg)
            lastpage = pg
    flush()
    path = '/tmp/ayn.db'
    if os.path.exists(path): os.remove(path)
    db = sqlite3.connect(path)
    db.executescript('''PRAGMA journal_mode=OFF; PRAGMA page_size=4096;
    CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT);
    CREATE TABLE entry(id INTEGER PRIMARY KEY, headword TEXT NOT NULL, hw_plain TEXT NOT NULL, hw_norm TEXT NOT NULL, root TEXT, root_norm TEXT, body TEXT NOT NULL, path1 TEXT, path2 TEXT, vol INTEGER, page INTEGER);
    CREATE TABLE form(w_norm TEXT NOT NULL, entry_id INTEGER NOT NULL, pos INTEGER);
    CREATE VIRTUAL TABLE body_fts USING fts4(content="", tokenize=unicode61, body_norm);''')
    for i, x in enumerate(entries, 1):
        root = re.sub('[\\s\\-\\[\\]]', '', x['hw'])
        db.execute('INSERT INTO entry VALUES(?,?,?,?,?,?,?,?,NULL,?,?)',
          (i, x['hw'], plain(x['hw']), norm(x['hw']), root, norm(root), x['body'], x['bab'], x['vol'], x['page']))
        db.execute('INSERT INTO body_fts(docid, body_norm) VALUES(?,?)', (i, norm(x['body'])))
    finish(db, 'ayn', AYN, len(entries), 0, path, OI_LICENSE, AYN['cite'])

def build_thematic(pid):
    p = THEMATIC[pid]; secs = thematic.parse(os.path.join(OI, p['file']), p['mode'])
    path = f'/tmp/{pid}.db'
    if os.path.exists(path): os.remove(path)
    db = sqlite3.connect(path)
    db.executescript('''PRAGMA journal_mode=OFF; PRAGMA page_size=4096;
    CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT);
    CREATE TABLE entry(id INTEGER PRIMARY KEY, headword TEXT NOT NULL, hw_plain TEXT NOT NULL, hw_norm TEXT NOT NULL, root TEXT, root_norm TEXT, body TEXT NOT NULL, path1 TEXT, path2 TEXT, vol INTEGER, page INTEGER);
    CREATE TABLE form(w_norm TEXT NOT NULL, entry_id INTEGER NOT NULL, pos INTEGER);
    CREATE VIRTUAL TABLE body_fts USING fts4(content="", tokenize=unicode61, body_norm);''')
    for i, x in enumerate(secs, 1):
        hw = x['headword']
        db.execute('INSERT INTO entry VALUES(?,?,?,?,NULL,NULL,?,?,?,?,?)', (i, hw, plain(hw), norm(hw), x['body'], x['path1'], x['path2'], x['vol'], x['page']))
        db.execute('INSERT INTO body_fts(docid, body_norm) VALUES(?,?)', (i, norm(hw + ' ' + x['body'])))
    finish(db, pid, p, len(secs), 0, path, OI_LICENSE, p['cite'], 'thematic')

if __name__ == '__main__' and os.environ.get('M3_THEMATIC', '1') == '1':
    for pid in (sys.argv[1:] or list(THEMATIC)):
        if pid in THEMATIC: build_thematic(pid)

if __name__ == '__main__' and 'ayn' in sys.argv[1:]:
    build_ayn()

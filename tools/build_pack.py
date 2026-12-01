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
    roots = pq.read_table(f'{SRC}/roots.parquet', columns=['id','dictionary_name','root','definition']).to_pylist()
    words = pq.read_table(f'{SRC}/words.parquet', columns=['root_id','word','first_position']).to_pylist()
    os.makedirs(OUT, exist_ok=True)
    rootset = {norm(re.sub(r'[\s\-\[\]]', '', r['root'])) for r in roots if r['dictionary_name'] in (PACKS['lisan']['src'], PACKS['sihah']['src'], PACKS['maqayis']['src'])}
    for pid in (sys.argv[1:] or ['lisan','sihah','maqayis','qamus']):
        if pid in PACKS: build(pid, roots, words, rootset)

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

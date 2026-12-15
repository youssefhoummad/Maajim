"""Build-time citation index.

Every candidate the display-time recogniser would draw is checked against a real corpus before it is
allowed into the pack. A candidate that does not verify gets no row, so the app has nothing to tag and
the words stay prose. Nothing is looked up on the phone: this runs once, in the build, for every pack.

Corpora
  QURAN   tools/corpus/quran-simple.txt, the Tanzil simple text, one verse per line. A span must be in
          the text; a one-word span must be a whole verse, so "الم" passes and a stray "من" does not.
  HADITH  tools/corpus/hadith/*.json (fawazahmed0/hadith-api editions), fetched by the build, not
          shipped. Bukhari, Muslim, Muwatta and the four Sunan.
  Poetry, proverbs and scholar names are not indexed yet, so they get no rows and no cards.
"""
import glob
import json
import os
import re
import sqlite3
from ast import literal_eval
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
QURAN_FILE = os.path.join(HERE, 'corpus', 'quran-simple.txt')
HADITH_DIR = os.environ.get('M3_HADITH', os.path.join(HERE, 'corpus', 'hadith'))
HADITH_EDITIONS = ('bukhari', 'muslim', 'malik', 'abudawud', 'tirmidhi', 'nasai', 'ibnmajah')
POETRY_FILE = os.environ.get('M3_POETRY', os.path.join(HERE, 'corpus', 'apcd.parquet'))
# A second, larger verse set from aldiwan, pinned by the build. Each source is named so a verified
# line records which corpus verified it and a tag can be traced back to its evidence.
POETRY_MORE = [('aldiwan-1', os.environ.get('M3_POETRY2', os.path.join(HERE, 'corpus', 'aldiwan-1.parquet'))),
               ('aldiwan-2', os.environ.get('M3_POETRY3', os.path.join(HERE, 'corpus', 'aldiwan-2.parquet')))]
# the hemistich break as each book prints it: لسان and its kin use ' ... ', القاموس uses a run of
# asterisks. مقاييس and الصحاح print no break at all, so their verse stays prose.
HEMI = re.compile(r'\s*(?:\.\.\.|\*{3,})\s*')

# --- normalisation, identical to app/src/main/java/com/temzit/maajim/Normalizer.kt ----------------
DIAC = set(list(range(0x0610, 0x061B)) + list(range(0x064B, 0x0660)) + [0x0670] +
           list(range(0x06D6, 0x06DD)) + list(range(0x06DF, 0x06E9)) + list(range(0x06EA, 0x06EE)) + [0x0640])
MAP = {'\u0623': '\u0627', '\u0625': '\u0627', '\u0622': '\u0627', '\u0671': '\u0627',
       '\u0649': '\u064a', '\u0629': '\u0647', '\u0624': '\u0648', '\u0626': '\u064a'}
AR_DIGITS = {chr(0x0660 + i): str(i) for i in range(10)}
AR_DIGITS.update({chr(0x06F0 + i): str(i) for i in range(10)})


def app_norm(s):
    """Same as the app's Normalizer: diacritics off, letters mapped, everything else kept."""
    out = []
    for c in s:
        if ord(c) in DIAC:
            continue
        out.append(MAP.get(c, AR_DIGITS.get(c, c)))
    return re.sub(r'\s+', ' ', ''.join(out)).strip()


def match_norm(s):
    """For corpus matching: letters and single spaces only."""
    if not s:
        return ''
    return re.sub(r'\s+', ' ', ''.join(c for c in app_norm(s) if '\u0621' <= c <= '\u064a' or c == ' ')).strip()


# --- the same openers and end marks the app uses, so the index covers exactly what it can tag -------
QURAN = re.compile(r"(?:و?منه قوله(?: تعالي| عز وجل)?|و?قوله تعالي|و?قوله عز وجل|و?قوله عز اسمه"
                   r"|و?في التنزيل(?: العزيز| الكريم| الحكيم)?|و?قال الله(?: تعالي| عز وجل)?|و?قال تعالي)\s*:")
# Weak openers: the book says وفيه and then quotes. They are candidates only, and a weak candidate
# must match the corpus exactly (four words, no partial cut), because there the corpus is the whole
# evidence and the opener is not.
WEAK_QURAN = re.compile(r"(?:و?فيه|و?وفيها|و?فيه ايضا|و?فيهما)\s*:")
HADITH = re.compile(r"(?:و?في حديث [^:؛]{1,40}|و?في الحديث|و?حديث [^:؛]{1,40}|و?قال رسول الله|عن النبي)\s*:")
STOPS = ["؛", ".", "*", " اي ", " يعني ", " قال ", " وقال ", " قال:", " وقال:", " قيل", " وقيل",
         " قوله:", " وقوله:", " قرا ", " الي "]
MAX_QUOTE = 260


def first_stop(flat, frm):
    best = len(flat)
    for st in STOPS:
        i = flat.find(st, frm)
        if frm <= i < best:
            best = i
    if best - frm > MAX_QUOTE:
        cut = flat.rfind(' ', frm, frm + MAX_QUOTE)
        if cut > frm:
            best = cut
    return best


def spans(body, opener):
    flat = app_norm(body)
    for m in opener.finditer(flat):
        stop = first_stop(flat, m.end())
        if stop > m.end():
            yield flat[m.end():stop]


# --- corpora ---------------------------------------------------------------------------------------
BASMALA = match_norm('بسم الله الرحمن الرحيم')


def load_quran():
    """(whole text, set of verses) with letters-only normalisation. Tanzil writes the basmala and the
    first verse of a sura on one line, so the basmala is split off and both halves are kept: otherwise
    a one-word verse like الم would never stand alone as a whole verse."""
    verses = []
    for line in open(QURAN_FILE, encoding='utf-8'):
        v = match_norm(line)
        if not v:
            continue
        if v.startswith(BASMALA + ' '):
            verses.append(BASMALA)
            v = v[len(BASMALA) + 1:]
        if v:
            verses.append(v)
    return ' ' + '  '.join(verses) + ' ', set(verses)


def load_hadith():
    """The collections as one letters-only string, or None when the build has not fetched them."""
    parts = []
    for e in HADITH_EDITIONS:
        p = os.path.join(HADITH_DIR, e + '.json')
        if not os.path.exists(p):
            continue
        for h in json.load(open(p, encoding='utf-8'))['hadiths']:
            parts.append(match_norm(h['text']))
    if not parts:
        return None
    return ' ' + '  '.join(parts) + ' '


_QURAN = None
_HADITH = None
_POETRY = None


def quran_corpus():
    """Loaded once per build, not once per pack."""
    global _QURAN
    if _QURAN is None:
        _QURAN = load_quran()
    return _QURAN


def hadith_corpus():
    global _HADITH
    if _HADITH is None:
        _HADITH = load_hadith()
        print('hadith corpus:', 'loaded' if _HADITH else 'missing')
    return _HADITH


def verse_hash(a, b):
    """64-bit key for a verse, from both hemistichs in either order. A verse is verified when the
    corpus holds it; a hash is enough at this size (1.5M verses, collision odds far below the noise
    in the OCR-free corpora themselves) and keeps the set small enough to hold in memory."""
    import hashlib
    x, y = match_norm(a), match_norm(b)
    if not x or not y:
        return None
    k = min(x, y) + ' | ' + max(x, y)
    return hashlib.blake2b(k.encode('utf-8'), digest_size=8).digest()


def _h64(s):
    import hashlib
    return int.from_bytes(hashlib.blake2b(s.encode('utf-8'), digest_size=8).digest(), 'big')


def _sorted(hashes):
    from array import array
    return array('Q', sorted(hashes))


def _has(arr, h):
    from bisect import bisect_left
    i = bisect_left(arr, h)
    return i < len(arr) and arr[i] == h


def load_poetry():
    """The verse corpora as (hemistichs, [(source, verses), ...]), or None when none was fetched.

    Halves are indexed on their own, because a book wraps a verse wherever its column ends and
    splits the two halves wherever it likes: a run of words that looks like a hemistich is looked up
    first, and only real halves are then checked as a pair. Arrays of 64-bit hashes rather than sets,
    to keep five million halves cheap to hold."""
    import pyarrow.parquet as pq
    files = [('apcd', POETRY_FILE)] + POETRY_MORE
    halves, per_source = set(), []
    for name, path in files:
        if not os.path.exists(path):
            continue
        verses = set()
        f = pq.ParquetFile(path)
        cols = [c.name for c in f.schema_arrow]
        if 'poem_verses' in cols:            # poem-level: a list of hemistichs, two per verse
            for batch in f.iter_batches(batch_size=20000, columns=['poem_verses']):
                for pv in batch.column(0).to_pylist():
                    if not pv:
                        continue
                    try:
                        hs = pv if isinstance(pv, list) else literal_eval(pv)
                    except Exception:
                        continue
                    for i in range(0, len(hs) - 1, 2):
                        x, y = match_norm(hs[i]), match_norm(hs[i + 1])
                        if not x or not y:
                            continue
                        halves.add(_h64(x))
                        halves.add(_h64(y))
                        k = (x, y) if x <= y else (y, x)
                        verses.add(_h64(k[0] + ' | ' + k[1]))
        else:                                # verse-level: one verse per row
            for batch in f.iter_batches(batch_size=200000, columns=['left_hemistich', 'right_hemistich']):
                for a, b in zip(batch.column(0).to_pylist(), batch.column(1).to_pylist()):
                    x, y = match_norm(a), match_norm(b)
                    if not x or not y:
                        continue
                    halves.add(_h64(x))
                    halves.add(_h64(y))
                    k = (x, y) if x <= y else (y, x)
                    verses.add(_h64(k[0] + ' | ' + k[1]))
        per_source.append((name, _sorted(verses)))
    if not per_source:
        return None
    return _sorted(halves), per_source


def poetry_corpus():
    global _POETRY
    if _POETRY is None:
        _POETRY = load_poetry()
        print('poetry corpus:', (' + '.join('%s %d' % (n, len(v)) for n, v in _POETRY[1]) + ' verses, ' +
                                 str(len(_POETRY[0])) + ' hemistichs') if _POETRY else 'missing')
    return _POETRY


def verify(flat, corpus, verses=None, min_exact=2, min_prefix=4):
    """The verified form of a span: the whole span when the corpus holds it, else its longest leading
    run of words (min_prefix or more) that the corpus holds, so commentary that bled into the span is
    cut off rather than swallowing the quote. A one-word span must be a whole verse."""
    q = match_norm(flat)
    w = q.split()
    if not w:
        return None
    if len(w) == 1:
        return q if verses is not None and q in verses else None
    if len(w) >= min_exact and (' ' + q + ' ') in corpus:
        return q
    for n in range(min(len(w), 40), min_prefix - 1, -1):
        p = ' '.join(w[:n])
        if (' ' + p + ' ') in corpus:
            return p
    return None


def quran_runs(flat, qtext, qverses):
    """The verses an opener introduces. One opener can cover a run: when the text right after a
    verified verse is another verse of the mushaf, with nothing but the stop mark between them, the
    run is kept as one span so the card carries both verses under the single label."""
    for m in QURAN.finditer(flat):
        start = m.end()
        stop = first_stop(flat, start)
        if stop <= start:
            continue
        v = verify(flat[start:stop], qtext, verses=qverses)
        if not v:
            continue
        run = v
        cur = stop
        while True:
            nxt = cur + 1
            while nxt < len(flat) and flat[nxt] in ' .؛،:':
                nxt += 1
            end = first_stop(flat, nxt)
            if end <= nxt:
                break
            w = match_norm(flat[nxt:end]).split()
            if len(w) < 3 or (' ' + ' '.join(w) + ' ') not in qtext:
                break
            run = run + ' ' + ' '.join(w)
            cur = end
        yield run


def hadith_runs(flat, htext):
    """One «وفي الحديث» can cover a run of consecutive hadith text the same way one opener covers a
    run of verses: what follows a verified piece, with nothing but the stop mark between, joins it."""
    for m in HADITH.finditer(flat):
        start = m.end()
        stop = first_stop(flat, start)
        if stop <= start:
            continue
        v = verify(flat[start:stop], htext, min_exact=3, min_prefix=5)
        if not v:
            continue
        run = v
        cur = stop
        while True:
            nxt = cur + 1
            while nxt < len(flat) and flat[nxt] in ' .؛،:':
                nxt += 1
            end = first_stop(flat, nxt)
            if end <= nxt:
                break
            w = match_norm(flat[nxt:end]).split()
            if len(w) < 3 or (' ' + ' '.join(w) + ' ') not in htext:
                break
            run = run + ' ' + ' '.join(w)
            cur = end
        yield run


def build(db_path, quran, hadith, poetry=None):
    """Write the citation table for one pack. Returns (candidates, kept, dropped)."""
    db = sqlite3.connect(db_path)
    db.execute("DROP TABLE IF EXISTS citation")
    # source names the corpus that verified a poetry line, so a tag can be traced to its evidence;
    # the Quran and hadith gates each have a single corpus and leave it NULL.
    db.execute("CREATE TABLE citation(entry_id INTEGER NOT NULL, kind TEXT NOT NULL, text_norm TEXT NOT NULL,"
               " source TEXT)")
    db.execute("CREATE INDEX idx_citation ON citation(entry_id)")
    rows = []
    seen = dropped = 0
    qtext, qverses = quran
    for eid, body in db.execute("SELECT id, body FROM entry"):
        for raw in spans(body, QURAN):
            seen += 1
            if verify(raw, qtext, verses=qverses):
                continue          # counted with its run below
            dropped += 1
        for run in quran_runs(app_norm(body), qtext, qverses):
            rows.append((eid, 'QURAN', run, None))
        for raw in spans(body, WEAK_QURAN):
            seen += 1
            q = match_norm(raw)
            w = q.split()
            if len(w) >= 4 and (' ' + q + ' ') in qtext:
                rows.append((eid, 'QURAN', q, None))
            else:
                dropped += 1
        if hadith:
            for raw in spans(body, HADITH):
                seen += 1
                if verify(raw, hadith, min_exact=3, min_prefix=5):
                    continue          # counted with its run below
                dropped += 1
            for run in hadith_runs(app_norm(body), hadith):
                rows.append((eid, 'HADITH', run, None))
        if poetry:
            halves, per_source = poetry
            flat = app_norm(body)
            for m in HEMI.finditer(flat):
                seen += 1
                # the book glues prose to both ends of a verse and wraps it across its column, so the
                # صدر is the run of words that ends at the break and the عجز the run that starts
                # after it. Take each run at every length, keep the ones the corpus knows as a real
                # hemistich, then keep the pair the corpus holds. What is left over stays prose.
                sw = match_norm(flat[max(0, m.start() - 200):m.start()]).split()
                aw = match_norm(flat[m.end():m.end() + 200]).split()
                hit = src = None
                if len(sw) > 1 and len(aw) > 1:
                    sadrs = [' '.join(sw[-n:]) for n in range(2, min(17, len(sw)) + 1)]
                    ajuzs = [' '.join(aw[:n]) for n in range(2, min(17, len(aw)) + 1)]
                    cand_s = [x for x in sadrs if _has(halves, _h64(x))]
                    cand_a = [x for x in ajuzs if _has(halves, _h64(x))]
                    for sd in cand_s:
                        for az in cand_a:
                            k = (sd, az) if sd <= az else (az, sd)
                            key = _h64(k[0] + ' | ' + k[1])
                            for name, arr in per_source:
                                if _has(arr, key):
                                    hit = sd + ' ' + az
                                    src = name
                                    break
                            if hit:
                                break
                        if hit:
                            break
                if hit:
                    # the two halves are stored with a bar between them: the app draws a bayt as
                    # صدر and عجز, and where the book wrapped the verse it cannot find that split itself
                    rows.append((eid, 'POETRY', sd + ' | ' + az, src))
                else:
                    dropped += 1
    db.executemany("INSERT INTO citation VALUES (?,?,?,?)", rows)
    db.commit()
    db.close()
    return seen, len(rows), dropped


def counts(db_path):
    db = sqlite3.connect(db_path)
    out = dict(db.execute("SELECT kind, count(*) FROM citation GROUP BY kind").fetchall())
    db.close()
    return out


if __name__ == '__main__':
    target = sys.argv[1] if len(sys.argv) > 1 else '/tmp/lisanx/pack.db'
    h = load_hadith()
    print('hadith corpus:', 'loaded' if h else 'missing', (len(h) // 1024, 'KB') if h else '')
    seen, kept, dropped = build(target, load_quran(), h)
    print('%s: %d candidates, %d verified, %d dropped %s' % (target, seen, kept, dropped, counts(target)))

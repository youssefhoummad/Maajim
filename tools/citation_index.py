"""Build-time citation index.

Every candidate the display-time recogniser would draw is checked against a real corpus before it is
allowed into the pack. A candidate that does not verify gets no row, so the app has nothing to tag and
the words stay prose. Nothing is looked up on the phone: this runs once, in the build.

Today: the Quran gate, against the Tanzil mushaf text (tools/corpus/quran-simple.txt), exact after
normalising rasm and diacritics. Hadith and poetry gates come next; until they exist those kinds get
no rows, so they cannot be tagged.
"""
import os
import re
import sqlite3
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
MUSHAF = os.path.join(HERE, 'corpus', 'quran-simple.txt')

# --- normalisation, identical in spirit to app/src/main/java/com/temzit/maajim/Normalizer.kt ----
DIAC = set(list(range(0x0610, 0x061B)) + list(range(0x064B, 0x0660)) + [0x0670] +
           list(range(0x06D6, 0x06DD)) + list(range(0x06DF, 0x06E9)) + list(range(0x06EA, 0x06EE)) + [0x0640])
MAP = {'\u0623': '\u0627', '\u0625': '\u0627', '\u0622': '\u0627', '\u0671': '\u0627',
       '\u0649': '\u064a', '\u0629': '\u0647', '\u0624': '\u0648', '\u0626': '\u064a'}


def app_norm(s):
    """Same as the app's Normalizer: diacritics off, letters mapped, everything else kept."""
    out = []
    for c in s:
        if ord(c) in DIAC:
            continue
        out.append(MAP.get(c, c))
    return re.sub(r'\s+', ' ', ''.join(out)).strip()


def match_norm(s):
    """For corpus matching: letters and single spaces only."""
    out = [c for c in app_norm(s) if 0x0621 <= ord(c) <= 0x064A or c == ' ']
    return re.sub(r'\s+', ' ', ''.join(out)).strip()


# --- the same openers and end marks the app uses, so the index covers exactly what it can tag ----
QURAN = re.compile(r"(?:و?منه قوله(?: تعالي| عز وجل)?|و?قوله تعالي|و?قوله عز وجل|و?قوله عز اسمه"
                   r"|و?في التنزيل(?: العزيز| الكريم| الحكيم)?|و?قال الله(?: تعالي| عز وجل)?|و?قال تعالي)\s*:")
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


def quran_spans(body):
    flat = app_norm(body)
    for m in QURAN.finditer(flat):
        stop = first_stop(flat, m.end())
        if stop > m.end():
            yield flat[m.end():stop]


def load_mushaf():
    text = match_norm(open(MUSHAF, encoding='utf-8').read())
    return ' ' + text + ' '


def verify(flat, mushaf):
    """The verified form of this span: the whole span when the mushaf holds it, else its longest
    leading run of words (4 or more) that does, so commentary bleeding into the span is cut off
    rather than swallowing the verse."""
    q = match_norm(flat)
    w = q.split()
    if len(w) >= 2 and (' ' + q + ' ') in mushaf:
        return q
    for n in range(min(len(w), 40), 3, -1):
        p = ' '.join(w[:n])
        if (' ' + p + ' ') in mushaf:
            return p
    return None


def build(db_path, mushaf):
    db = sqlite3.connect(db_path)
    db.execute("DROP TABLE IF EXISTS citation")
    db.execute("CREATE TABLE citation(entry_id INTEGER NOT NULL, kind TEXT NOT NULL, text_norm TEXT NOT NULL)")
    db.execute("CREATE INDEX idx_citation ON citation(entry_id)")
    rows = []
    seen = dropped = 0
    for eid, body in db.execute("SELECT id, body FROM entry"):
        for raw in quran_spans(body):
            seen += 1
            q = verify(raw, mushaf)
            if q:
                rows.append((eid, 'QURAN', q))
            else:
                dropped += 1
    db.executemany("INSERT INTO citation VALUES (?,?,?)", rows)
    db.commit()
    db.close()
    return seen, len(rows), dropped


if __name__ == '__main__':
    target = sys.argv[1] if len(sys.argv) > 1 else '/tmp/lisanx/pack.db'
    mushaf = load_mushaf()
    seen, kept, dropped = build(target, mushaf)
    print('%s: %d quran candidates, %d verified, %d dropped' % (target, seen, kept, dropped))

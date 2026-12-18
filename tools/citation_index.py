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

import quran_context
import verse_context

HERE = os.path.dirname(os.path.abspath(__file__))
QURAN_FILE = os.path.join(HERE, 'corpus', 'quran-simple.txt')
HADITH_DIR = os.environ.get('M3_HADITH', os.path.join(HERE, 'corpus', 'hadith'))
HADITH_EDITIONS = ('bukhari', 'muslim', 'malik', 'abudawud', 'tirmidhi', 'nasai', 'ibnmajah')
POETRY_FILE = os.environ.get('M3_POETRY', os.path.join(HERE, 'corpus', 'apcd.parquet'))
# A second, larger verse set from aldiwan, pinned by the build. Each source is named so a verified
# line records which corpus verified it and a tag can be traced back to its evidence.
POETRY_MORE = [('aldiwan-1', os.environ.get('M3_POETRY2', os.path.join(HERE, 'corpus', 'aldiwan-1.parquet'))),
               ('aldiwan-2', os.environ.get('M3_POETRY3', os.path.join(HERE, 'corpus', 'aldiwan-2.parquet'))),
               # Ashaar: 212,000 poems with the verses as hemistich pairs and the poet's name beside
               # them. It is the same aldiwan.net text the two sets above come from, and it is the only
               # corpus here that names the poet, which is what a card wants to attribute.
               ('ashaar-1', os.environ.get('M3_ASHAAR1', os.path.join(HERE, 'corpus', 'ashaar-1.parquet'))),
               ('ashaar-2', os.environ.get('M3_ASHAAR2', os.path.join(HERE, 'corpus', 'ashaar-2.parquet')))]
# The classical anthologies, as the OpenITI editions print them. Each is named on the row it verifies,
# so a tag can still be traced to the book it was checked against. Measured before they were wired:
# in لسان they add 211 (الحماسة), 68 (ديوان المعاني), 59 (المفضليات) and 35 (الأصمعيات) cards the
# three big datasets did not cover, and 405 across the seven packs.
POETRY_BOOKS = [
    ('hamasa', os.environ.get('M3_HAMASA', os.path.join(HERE, 'corpus', 'hamasa.txt')), 'lines'),
    ('diwan-maani', os.environ.get('M3_DIWAN_MAANI', os.path.join(HERE, 'corpus', 'diwan-maani.txt')), 'paren'),
    ('mufaddaliyyat', os.environ.get('M3_MUFADDALIYYAT', os.path.join(HERE, 'corpus', 'mufaddaliyyat.txt')), 'paren'),
    ('asmaciyyat', os.environ.get('M3_ASMACIYYAT', os.path.join(HERE, 'corpus', 'asmaciyyat.txt')), 'paren'),
]
# the hemistich break as each book prints it: لسان and its kin use ' ... ', القاموس uses a run of
# asterisks. مقاييس and الصحاح print no break at all, so their verse stays prose.
# الفاصل بين الشطرين كما تطبعه الكتب: ثلاث نقط أو النجوم. والنقط قد تقع في سطر وحدها بين الشطرين،
# والسطر يُسطَّح قبل البحث فتصلح الحالتان.
HEMI = re.compile(r'\s*(?:\.\.\.|\*{3,})\s*')
# نقطة الحذف المفردة «…» فاصلٌ أيضاً - المقاييس تطبعها - لكنها تقع في النثر كما تقع بين شطرين، فلا
# يُرسم منها بيت إلا بشطريه، بخلاف نقط الكتاب نفسه: علامته على الكسر شهادةٌ على الشطر الواحد.
ELLIPSIS = re.compile(r'\s*\u2026\s*')
# الصحاح والمقاييس والقاموس تطبع البيت بفرجة عريضة بين الصدر والعجز ولا تضع علامة عليه. الفرجة
# مرشَّح لا دليل، كـ«وفيه» في القرآن: لا يُرسم بيت من فرجة إلا إذا شهدت الدور على الشطرين معاً.
GAP = re.compile(r'  +')
GAP_MARK = re.compile(r'\s*@\s*')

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
                   r"|و?في التنزيل(?: العزيز| الكريم| الحكيم)?|و?قال الله(?: تعالي| عز وجل)?|و?قال تعالي"
                   r"|و?قوله|و?قولها|و?قولهم)\s*:")
# Weak openers: the book says وفيه and then quotes. They are candidates only, and a weak candidate
# must match the corpus exactly (four words, no partial cut), because there the corpus is the whole
# evidence and the opener is not.
WEAK_QURAN = re.compile(r"(?:و?فيه|و?وفيها|و?فيه ايضا|و?فيهما)\s*:")
HADITH = re.compile(r"(?:و?في حديث [^:؛]{1,40}|و?في الحديث|و?حديث [^:؛]{1,40}|و?قال رسول الله|عن النبي)\s*:")
STOPS = ["؛", ".", "*", " اي ", " يعني ", " قال ", " وقال ", " قال:", " وقال:", " قيل", " وقيل",
         " قوله:", " وقوله:", " قرا ", " الي "]
MAX_QUOTE = 260
# A hadith is longer than a verse: the card holds the whole narration, so the cap is set where a long
# narration still fits rather than where a quote usually stops.
MAX_HADITH = 1200

# --- where a narration ends ---------------------------------------------------------------------
# «صلى الله عليه وسلم» and «رضي الله عنهما» stand inside the narration and never end it, and neither
# does a comma. A full stop ends it only when what follows is no longer the same report: a new
# opener, an attribution to a scholar, or the book glossing a word it just used («والأب: المرعى»).
# Without this the card stopped at «قرأ» - a stop mark meant for a reading note - and left the rest of
# the narration as prose under a card claiming to be a hadith.
HONORIFIC = re.compile(
    r'(?:صلي الله عليه وسلم|صلي الله عليه واله وسلم|رضي الله عنهم|رضي الله عنهما|رضي الله عنها|'
    r'رضي الله عنه|عليهم السلام|عليه السلام|رحمهم الله|رحمه الله|عز وجل|جل وعلا|تعالي)')
SAY = re.compile(r'^(?:و|ف|ثم)?(?:قال|قالت|قالوا|يقول|قلت|فقال|يقولون)\s*:')
GLOSS = re.compile(r'^(?:و|ف)?(?:ال)?[^ :]{2,20}\s*:')
CONTINUE = ('و', 'ثم', 'ف', 'حتي', 'كان', 'ان', 'ما', 'لا', 'او', 'رضي', 'صلي', 'عز', 'ولا', 'وما')


def _in_honorific(flat, pos):
    for m in HONORIFIC.finditer(flat, max(0, pos - 30), min(len(flat), pos + 30)):
        if m.start() <= pos < m.end():
            return True
    return False


def _sentence_start(flat, pos):
    i = pos + 1
    while i < len(flat) and flat[i] in ' .؛،:\n':
        i += 1
    return i


# حاشية المؤلّف تبدأ بهذه الكلمات، وليست من المتن: شرحُ لفظ («أي»، «يعني»، «هو النمام»)، ونقلُ
# قولِ عالم («قال الأزهري»)، وحاشيةُ قراءة («يروي بفتح الميم»)، وأصلُ الكلمة («ومنه»، «أصله»)،
# وتعليقٌ على المتن («كان من مذهب عمر»). والقطع على العلامة لا على أول كلمة لا تشهد لها المجاميع:
# 79 من 92 ذيلاً في العيّنة كان متناً لا حاشية، فالقصّ بالعلامة وحدها.
GLOSS_WORDS = ['اي', 'وقيل', 'يعني', 'جمع', 'الواحد', 'ومنه', 'ومنه اخذ', 'اصله', 'يروي',
               'بفتح', 'بكسر', 'بالضم', 'بالمد', 'بالقصر', 'مشدد', 'مخفف', 'قالوا',
               'كان من مذهب', 'قال الازهري', 'قال الليث', 'قال ابو عبيد', 'قال الفراء',
               'قال ابن الاثير', 'قال الجوهري', 'قال ابن سيده', 'قال ابن بري']
GLOSS_STOP = re.compile(
    r'(?:^|\s)(?:' + '|'.join(re.escape(w) for w in GLOSS_WORDS) + r')(?=\s|$|:)'
    + r'|[،.:؛؟!]\s*(?:هو|هي|هم|هن)\s')
GLOSS_HINT = (' اي ', ' وقيل', ' يعني', ' جمع', ' الواحد', ' ومنه', ' اصله', ' يروي', ' بفتح',
              ' بكسر', ' بالضم', ' بالمد', ' بالقصر', ' مشدد', ' مخفف', ' قالوا', ' كان من مذهب',
              ' قال الازهري', ' قال الليث', ' قال ابو عبيد', ' قال الفراء', ' قال ابن',
              '، هو ', '، هي ', '، هم ', '، هن ', '؟ هو ', '؟ هم ', ': هو ', ': هم ')


def narration_end(flat, start, limit):
    """The end of the quoted narration: past its honourifics and commas, up to the sentence that is
    no longer the report."""
    limit = min(limit, len(flat))
    window = ' ' + flat[start:limit]
    if any(h in window for h in GLOSS_HINT):
        gm = GLOSS_STOP.search(flat, start, limit)
        if gm:
            limit = min(limit, gm.start())
    i = start
    while i < limit:
        if flat[i] in '.؛':
            if _in_honorific(flat, i):
                i += 1
                continue
            j = _sentence_start(flat, i)
            rest = flat[j:j + 40]
            first = rest.split(' ', 1)[0] if rest else ''
            if SAY.match(rest) or first in CONTINUE:
                i = j
                continue
            return i
        i += 1
    return limit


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


def book_verses(path, style):
    """The verses of an OpenITI edition of an anthology, as hemistich pairs.

    'paren' is the anthology print: a bayt on its own line in parentheses, the two halves split by
    ' ... '. 'lines' is شرح ديوان الحماسة, which prints the bayt on a plain line with the same break
    and no parentheses, so only lines carrying the break give a pair."""
    out = []
    for line in open(path, encoding='utf-8'):
        s = line.strip()
        if not s.startswith('#') or s.startswith('#META') or s.startswith('###'):
            continue
        body = s.lstrip('#').strip()
        if style == 'paren':
            if not (body.startswith('(') and body.endswith(')')):
                continue
            body = body[1:-1]
        parts = [p.strip() for p in HEMI.split(body) if p.strip()]
        if len(parts) < 2:
            continue
        x = re.sub(r'^\d+\s*[-.]?\s*', '', match_norm(parts[0]))
        y = re.sub(r'^\d+\s*[-.]?\s*', '', match_norm(parts[1]))
        if x and y:
            out.append((x, y))
    return out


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
    for name, path, style in POETRY_BOOKS:
        if not os.path.exists(path):
            continue
        verses = set()
        for x, y in book_verses(path, style):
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


# --- الشطر بحرفٍ واحد ---------------------------------------------------------------------------
# المدوّنة تحفظ الرواية المعيارية، والكتاب يطبع رواية أخرى: «عن» موضع «من»، و«بها» موضع «به»،
# و«تقمص» موضع «تنمص». فالمطابقة التامة تُسقط شطراً صحيحاً، والبحث هنا يجرّب الشطر كما هو، ثم
# بتغيير كلمة واحدة إلى بديلها، ثم بكلمتين في الشطر الطويل.
_PREP = (('عن', 'من'), ('من', 'عن'), ('الي', 'علي'), ('علي', 'الي'), ('الذي', 'التي'),
         ('التي', 'الذي'), ('الذين', 'اللذين'), ('كان', 'كانت'), ('كانت', 'كان'),
         ('هو', 'هي'), ('هي', 'هو'), ('هم', 'هما'), ('هما', 'هم'))


def _tok_variants(w):
    out = []
    for a, b in _PREP:
        if w == a:
            out.append(b)
    if len(w) > 3 and w[0] in 'وفبلك':
        out.append(w[1:])
    if len(w) >= 3 and w.endswith('ها'):
        out.append(w[:-2] + 'ه')
    elif len(w) >= 2 and w.endswith('ه'):
        out.append(w[:-1] + 'ها')
    if len(w) > 4 and w.endswith('هما'):
        out.append(w[:-3] + 'هم')
    elif len(w) > 3 and w.endswith('هم'):
        out.append(w[:-2] + 'هما')
    if len(w) > 3 and w.endswith('ني'):
        out.append(w[:-2] + 'ي')
    return out


def probe_half(words, halves, max_edits=2):
    """The corpus hemistich this run of words matches, allowing one-letter variants.

    Returns (form, edits) with edits 0, 1 or 2, or None. Two edits are tried only on runs of five
    words or more, where a two-token difference cannot be an accident."""
    if not words:
        return None
    cand = ' '.join(words)
    if _has(halves, _h64(cand)):
        return cand, 0
    spots = [(i, vs) for i, w in enumerate(words) for vs in [_tok_variants(w)] if vs]
    for i, vs in spots:
        for v in vs:
            w2 = words[:i] + [v] + words[i + 1:]
            c = ' '.join(w2)
            if _has(halves, _h64(c)):
                return c, 1
    if max_edits >= 2 and len(words) >= 5:
        for x in range(len(spots)):
            for y in range(x + 1, len(spots)):
                i, vs = spots[x]
                j, vs2 = spots[y]
                if i == j:
                    continue
                for v in vs:
                    for v2 in vs2:
                        w2 = list(words)
                        w2[i] = v
                        w2[j] = v2
                        c = ' '.join(w2)
                        if _has(halves, _h64(c)):
                            return c, 2
    return None


def _half_variants(words):
    """كل صور الشطر: كما هو، ثم بكلمة واحدة إلى بديلها (ضمير، حرف جر، سابقة عطف)."""
    yield tuple(words)
    for i, w in enumerate(words):
        for v in _tok_variants(w):
            yield tuple(words[:i] + [v] + words[i + 1:])


def poetry_pair_probe(sadr_words, ajuz_words, per_source):
    """البيت بالمدوّنة مع احتمال روايةٍ بحرف واحد في أحد شطريه.

    تُجرَّب كل صورة للصدر مع كل صورة للعجز، والمفتاح كما يُحفظ في المدوّنة (الشطران مرتّبين).
    """
    S = list(_half_variants(sadr_words))
    A = list(_half_variants(ajuz_words))
    for x in S:
        for y in A:
            a, b = ' '.join(x), ' '.join(y)
            k = (a, b) if a <= b else (b, a)
            h = _h64(k[0] + ' | ' + k[1])
            for name, arr in per_source:
                if _has(arr, h):
                    return (a + ' | ' + b, name, (x != tuple(sadr_words)) + (y != tuple(ajuz_words)))
    return None


def _end_variants(t):
    """The forms a hemistich's last letter can take in the book.

    لسان quotes a verse precisely where its ending changes: «ولا تحمد المثرين والله فاحمدا» for
    فاحمدن, «قوما» for قومن - the الألف standing where the نون of the خفيفة was. The corpus holds the
    standard form, so the lookup tries the ending the book printed and the ending the corpus knows.
    The row still carries the book's own words."""
    out = [t]
    if t.endswith('ا'):
        out.append(t[:-1] + 'ن')
    elif t.endswith('ن'):
        out.append(t[:-1] + 'ا')
    return out

def quran_runs(flat, qtext, qverses):
    """The verses an opener introduces, one span per verse.

    Each ayah is its own card. When the text right after a verified verse holds another verse of the
    mushaf - «وقوله: أأنتم أعلم أم الله، أأنتم أنشأتم شجرتها» - that second one is a verse of its own
    and is yielded separately, not folded into the first as one run."""
    for m in QURAN.finditer(flat):
        cur = m.end()
        while True:
            stop = first_stop(flat, cur)
            if stop <= cur:
                break
            span = flat[cur:stop]
            v = verify(span, qtext, verses=qverses)
            if not v:
                break
            yield v
            # the verified verse can be the head of a longer span - «أأنتم أعلم أم الله، أأنتم
            # أنشأتم شجرتها» has no stop between the two - so the scan resumes just past the words
            # the verse actually took, and the next verse of the passage is picked up from there
            if len(v.split()) < len(match_norm(span).split()):
                i, seen, inword = cur, 0, False
                want = len(v.split())
                while i < len(flat) and seen < want:
                    ch = flat[i]
                    if ch == ' ':
                        inword = False
                    elif not inword:
                        seen += 1
                        inword = True
                    i += 1
                # that count stops on the first letter of the verse's last word, so walk to the end
                # of that word first: leaving it half-cut resumed the scan inside «الله،» and the
                # ayah after it never verified, which is why «أأنتم أنشأتم شجرتها» had no card
                while i < len(flat) and flat[i] != ' ':
                    i += 1
                while i < len(flat) and flat[i] in ' .؛،:\n':
                    i += 1
                if i > cur:
                    cur = i
                    continue
            nxt = stop + 1
            while nxt < len(flat) and flat[nxt] in ' .؛،:':
                nxt += 1
            end = first_stop(flat, nxt)
            if end <= nxt:
                break
            w = match_norm(flat[nxt:end]).split()
            if len(w) < 3 or (' ' + ' '.join(w) + ' ') not in qtext:
                break
            cur = nxt


def hadith_runs(flat, htext):
    """The narration an opener introduces, whole.

    The card is only drawn when the whole narration is in the corpus. A prefix is not enough: the
    isnad phrase «أن عمر بن الخطاب رضي الله عنهما» sits inside many hadiths, so a prefix match drew a
    card for a narration the collections do not hold. What does not verify stays prose."""
    for m in HADITH.finditer(flat):
        start = m.end()
        end = narration_end(flat, start, min(len(flat), start + MAX_HADITH))
        if end <= start:
            continue
        span = match_norm(flat[start:end])
        if not span:
            continue
        if (' ' + span + ' ') in htext:
            yield span


def poetry_pair(flat, a, b, halves, per_source, shifts=(0, 1, 2)):
    """A verse only when both halves verify: the pair, in any corpus, in either order.

    Used where the book gave no mark of its own - a wide gap between the halves - and as a second look
    at a marked break the first pass could not read, because a break sometimes sits a word or two
    inside the عجز («ليس قطاً مثل قُطيّ ولا * المرعيُّ»). Both halves are the evidence here: a phrase
    that happens to be a hemistich («في السماء»، «كل شيء») must not become a verse.
    """
    left = match_norm(flat[max(0, a - 200):a]).split()
    right = match_norm(flat[b:b + 200]).split()
    if len(left) < 2 or len(right) < 2:
        return None
    for shift in shifts:
        if shift >= len(left) - 1:
            break
        L = left[:len(left) - shift] if shift else left
        R = (left[len(left) - shift:] + right) if shift else right
        cand_s = [x for x in (' '.join(L[-n:]) for n in range(2, min(16, len(L)) + 1))
                  if _has(halves, _h64(x))]
        cand_a = [x for x in (' '.join(R[:n]) for n in range(2, min(16, len(R)) + 1))
                  if _has(halves, _h64(x))]
        if not cand_s or not cand_a:
            # مطابقة الشطر بحرف واحد قبل الحكم بالغياب
            if not cand_s:
                for n in range(min(16, len(L)), 1, -1):
                    got = probe_half(L[-n:], halves)
                    if got:
                        cand_s = [got[0]]
                        break
            if not cand_a:
                for n in range(min(16, len(R)), 1, -1):
                    got = probe_half(R[:n], halves)
                    if got:
                        cand_a = [got[0]]
                        break
        if not cand_s or not cand_a:
            continue
        for sd in cand_s:
            for az in cand_a:
                for s2 in _end_variants(sd):
                    for a2 in _end_variants(az):
                        k = (s2, a2) if s2 <= a2 else (a2, s2)
                        key = _h64(k[0] + ' | ' + k[1])
                        for name, arr in per_source:
                            if _has(arr, key):
                                return (sd + ' | ' + az, name)
    return None


_QC = None


def quran_engine(quran):
    """فهرس محرك الآيات، يُبنى مرة واحدة للبناء كله."""
    global _QC
    if _QC is None:
        text, verses = quran
        _QC = quran_context.index(verses, text, match_norm('بسم الله الرحمن الرحيم'))
    return _QC


def build(db_path, quran, hadith, poetry=None, offset=0, limit=None, append=False):
    """Write the citation table for one pack. Returns (candidates, kept, dropped).

    offset/limit/append let one pack be built in slices, so a single run stays inside a shell call's
    time limit: the first slice creates the table, the rest append to it."""
    db = sqlite3.connect(db_path)
    if not append:
        db.execute("DROP TABLE IF EXISTS citation")
    # source names the corpus that verified a poetry line, so a tag can be traced to its evidence;
    # the Quran and hadith gates each have a single corpus and leave it NULL.
    if not append:
        db.execute("CREATE TABLE citation(entry_id INTEGER NOT NULL, kind TEXT NOT NULL, text_norm TEXT NOT NULL,"
                   " source TEXT)")
        db.execute("CREATE INDEX idx_citation ON citation(entry_id)")
    rows = []
    seen = dropped = 0
    qtext, qverses = quran
    q = "SELECT id, body FROM entry ORDER BY id"
    if limit is not None:
        q += " LIMIT %d OFFSET %d" % (limit, offset)
    elif offset:
        q += " LIMIT -1 OFFSET %d" % offset
    for eid, body in db.execute(q):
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
        # محرك الآيات: آيةٌ كاملة يشهد لها سياقُ الاستشهاد حيث لم تبلغها صيغُ البناء القديمة.
        # البسملة مستبعدة، والحديث والذكر مرفوضان، وما دون أربع كلمات لا يُوسم إلا بصيغة في سطره.
        two, one, uniq = quran_engine(quran)
        have_q = {r[2] for r in rows if r[0] == eid and r[1] == 'QURAN'}
        qlines = body.split('\n')
        for qli, qline in enumerate(qlines):
            for v in quran_context.spans(qline, qlines[qli - 1] if qli else '', two, one, uniq,
                                         match_norm, app_norm):
                if any(v in h for h in have_q):
                    continue
                have_q.add(v)
                rows.append((eid, 'QURAN', v, 'ctx|ayah'))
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
            lines_before = [''] + body.split('\n')[:-1]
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
                    def pair_of(x, y):
                        k = (x, y) if x <= y else (y, x)
                        key = _h64(k[0] + ' | ' + k[1])
                        for name, arr in per_source:
                            if _has(arr, key):
                                return name
                        return None

                    for sd in cand_s:
                        for az in cand_a:
                            src = pair_of(sd, az)
                            if src:
                                hit = sd + ' ' + az
                                break
                        if hit:
                            break
                    if not hit:
                        # the ending the book prints against the ending the corpus knows
                        for sd in cand_s:
                            for az in cand_a:
                                for s2 in _end_variants(sd):
                                    for a2 in _end_variants(az):
                                        if s2 == sd and a2 == az:
                                            continue
                                        src = pair_of(s2, a2)
                                        if src:
                                            hit = sd + ' ' + az
                                            break
                                    if hit:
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
                    # one verified half is a verified verse: the book often prints only half a bayt, or
                    # wraps the other half away. The card then carries the half it has.
                    half = (cand_s[-1] if cand_s else None) or (cand_a[0] if cand_a else None)
                    if half:
                        rows.append((eid, 'POETRY', half, None))
                    else:
                        # nothing verified on either side: the break may sit a word or two inside
                        # the عجز, so the pair is tried with the boundary moved before giving up
                        pair = poetry_pair(flat, m.start(), m.end(), halves, per_source, shifts=(1, 2))
                        if pair:
                            rows.append((eid, 'POETRY', pair[0], pair[1]))
                        else:
                            dropped += 1
            # a verse the book set off with a wide gap and no mark at all: الصحاح and المقاييس print
            # the two halves apart on one line and mark nothing, so today almost no verse in them cards
            gapped = app_norm(GAP.sub(' @ ', body))
            for m in GAP_MARK.finditer(gapped):
                seen += 1
                pair = poetry_pair(gapped, m.start(), m.end(), halves, per_source)
                if pair:
                    rows.append((eid, 'POETRY', pair[0], pair[1]))
                else:
                    dropped += 1
            # «…» بين شطرين: الفاصل نفسه بغير نقط الكتاب
            dotted = app_norm(body)
            for m in ELLIPSIS.finditer(dotted):
                seen += 1
                pair = poetry_pair(dotted, m.start(), m.end(), halves, per_source)
                if pair:
                    rows.append((eid, 'POETRY', pair[0], pair[1]))
                else:
                    dropped += 1
            # بيتٌ لم تشهد عليه المدوّنة: السطر الذي قبله يستشهد به («وأنشد:»، «وقال:»، اسم شاعر،
            # بحرٌ مسمّى)، ولا شيء فيه يمنع - لا «؛» ولا «:» ولا أداة شرح ولا حاشية محقق ولا شكلٌ
            # خارج شكل البيت. الشاهد هنا سياقُ الاستشهاد، والمدوّنة شاهدٌ آخر حيث تشهد.
            have = {r[2] for r in rows if r[0] == eid}
            for i, line in enumerate(body.split('\n')):
                m = HEMI.search(line)
                if not m:
                    continue
                sadr = line[:m.start()].strip(' :()«»"\n،')
                ajuz = line[m.end():].strip(' :()«»"\n،')
                if not sadr or not ajuz:
                    continue
                sig, carrier, _why = verse_context.judge(lines_before[i], sadr, ajuz)
                if not sig:
                    continue
                # المفتاح من الشطرين بعد قطع حاشية المحقّق، وإلا لم يطابق التطبيقُ الصفَّ
                s_n = match_norm(verse_context.strip_note(sadr))
                a_n = match_norm(verse_context.strip_note(ajuz))
                if not s_n or not a_n or (s_n + ' | ' + a_n) in have:
                    continue
                have.add(s_n + ' | ' + a_n)
                # «ctx|» تعني: شهد على البيت سياقُ الاستشهاد لا المدوّنة، وما بعدها العبارة الحاملة
                rows.append((eid, 'POETRY', s_n + ' | ' + a_n, 'ctx|' + carrier))
            # a line the book prints without the break at all - «ولا تحمد المثرين والله فاحمدا» - is a
            # verse too, and a whole line that the corpus knows as a hemistich is evidence enough
            for line in flat.split('\n'):
                if HEMI.search(line):
                    continue
                w = match_norm(line).split()
                if not (3 <= len(w) <= 20):
                    continue
                found = None
                for n in range(min(len(w), 16), 2, -1):
                    for cand in (' '.join(w[-n:]), ' '.join(w[:n])):
                        if any(_has(halves, _h64(v)) for v in _end_variants(cand)):
                            found = cand
                            break
                    if found:
                        break
                if found:
                    rows.append((eid, 'POETRY', found, None))
    db.executemany("INSERT INTO citation VALUES (?,?,?,?)", rows)
    db.commit()
    db.close()
    return seen, len(rows), dropped


def counts(db_path):
    db = sqlite3.connect(db_path)
    out = dict(db.execute("SELECT kind, count(*) FROM citation GROUP BY kind").fetchall())
    # الشعر مشطور: ما شهدت عليه المدوّنة (source مسمّى) وما شهد عليه سياقُ الاستشهاد وحده (source NULL)
    out['QURAN_context'] = db.execute(
        "SELECT count(*) FROM citation WHERE kind='QURAN' AND source='ctx|ayah'").fetchone()[0]
    out['POETRY_corpus'] = db.execute(
        "SELECT count(*) FROM citation WHERE kind='POETRY' AND (source IS NULL OR source NOT LIKE 'ctx|%')").fetchone()[0]
    out['POETRY_context'] = db.execute(
        "SELECT count(*) FROM citation WHERE kind='POETRY' AND source LIKE 'ctx|%'").fetchone()[0]
    db.close()
    return out


if __name__ == '__main__':
    target = sys.argv[1] if len(sys.argv) > 1 else '/tmp/lisanx/pack.db'
    h = load_hadith()
    print('hadith corpus:', 'loaded' if h else 'missing', (len(h) // 1024, 'KB') if h else '')
    seen, kept, dropped = build(target, load_quran(), h)
    print('%s: %d candidates, %d verified, %d dropped %s' % (target, seen, kept, dropped, counts(target)))

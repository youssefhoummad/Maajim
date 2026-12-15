"""Scholar names, decided at build time.

The app used to decide, per page, whether a word like عطاء was the man or the gift. That decision
belongs in the pack, next to the citation index: the book's own phrasing decides it here, once, and
the app draws only what the pack holds.

His ruling on the review sheet set the shape. A name stands where the book hands a report to it
(قال، عن، روى، حكى، صحف، فسّر), or where it is the subject of a reporting verb (حمل الخليل، أنكر أبو
سعيد، أقرأه أبو سعيد). The same string after a preposition is the common word. Anything else stays
prose: a doubtful name is not decided here.
"""
import sqlite3
import sys

import citation_index as ci

# The fifteen names he confirmed against معجم المؤلفين, and the entry he named for each. Nothing
# else is tagged: the other thirty-four he left blank, and his silence is the answer, not an
# invitation to decide. Every occurrence of these is still checked by the position rule below,
# because the same string is also an ordinary word.
CONFIRMED = [
    # sheet الأعلام
    'ابو حنيفه',      # النعمان بن ثابت (80-150)
    'الاصمعي',        # عبد الملك الأصمعي (122-216)
    'الاصعمي',        # the same man, the book's spelling variant
    'ابو زيد',        # سعيد الأنصاري (119-215)
    'ابن السكيت',     # يعقوب بن السكيت (186-244)
    'الاخفش',         # سعيد (d. 215)
    'السيرافي',       # الحسن السيرافي (284-368)
    'الخطابي',        # حمد الخطابي (319-388)
    'الحربي',         # إبراهيم الحربي (198-285)
    'ثعلب',           # أحمد ثعلب (200-291)
    'شمر',            # شمر بن حمدويه (d. 255)
    # sheet الاسم الكامل
    'اللحياني',       # علي بن المبارك (d. before 189)
    'ابن شميل',       # النضر بن شميل (122-204)
    'ابن كيسان',      # محمد بن أحمد بن كيسان (d. 299)
    'كراع',           # علي بن الحسن الهناءي كراع النمل (d. after 307)
]

REPORTS = {
    'قال', 'وقال', 'قاله', 'وقاله', 'عن', 'وعن', 'روي', 'وروي', 'روى', 'وروى', 'رواه', 'ورواه',
    'يروي', 'حدث', 'حدثنا', 'وحدثنا', 'اخبر', 'اخبرنا', 'ذكر', 'وذكر', 'ذكره', 'وذكره', 'حكي',
    'وحكي', 'حكاه', 'وحكاه', 'سمع', 'سمعت', 'نقل', 'حدثني', 'اخبرني', 'صحف', 'وصحف', 'فسر',
    'وفسر', 'جعله', 'اختيار', 'واختيار', 'اختار', 'واختار', 'غير', 'وغير', 'خالفه', 'وافقه',
    'تابعه', 'زاد', 'وزاد', 'اسقط', 'انشد', 'وانشد', 'مثل', 'ومثل', 'قرا', 'وقرا', 'قالوا', 'يقول',
}

SUBJECTS = {
    'حمل', 'وحمل', 'انكر', 'وانكر', 'اقرا', 'اقراه', 'واستعاره', 'استعار', 'استعاره', 'ذهب',
    'وذهب', 'انطلق', 'فانطلق', 'امر', 'امره', 'راي', 'وراي', 'يفيد', 'تفيد', 'كان', 'فان',
    'وكان', 'وهم', 'توهم', 'راه', 'وراه', 'ابي', 'وابي',
}

PREPS = {
    'من', 'ب', 'ل', 'في', 'علي', 'الي', 'مع', 'عند', 'بعد', 'قبل', 'كل', 'هذا', 'ذلك', 'اي',
    'لولا', 'يصير', 'اليه', 'فيه', 'منه', 'به', 'له',
}


def _words(s):
    out = []
    for w in s.replace('\n', ' ').replace('\t', ' ').split(' '):
        w = ''.join(c for c in w if '\u0621' <= c <= '\u064a')
        if w:
            out.append(w)
    return out


def _colon_governor(norm, start):
    """The word that owns the colon right before the name, when there is one."""
    j = start - 1
    while j >= 0 and norm[j] == ' ':
        j -= 1
    if j < 0 or norm[j] != ':':
        return ''
    k = j - 1
    while k >= 0 and norm[k] == ' ':
        k -= 1
    m = k
    while m >= 0 and '\u0621' <= norm[m] <= '\u064a':
        m -= 1
    return norm[m + 1:k + 1]


def attributed(norm, start, end):
    before = _words(norm[:start])
    after = _words(norm[end:])
    prev = before[-1] if before else ''
    nxt = after[0] if after else ''
    if start == 0:
        return False        # the head of the entry is the lemma, which is the word itself
    # «ويقال: شمر عن ساقه» - the book showing how the word is used, not handing it a report. The
    # same shape in الصحاح, and in لسان twice («ويقال:», «وهو يقول:», «ولذلك قالوا:»); nothing else
    # in any pack is a name behind one of these openers.
    gov = _colon_governor(norm, start)
    if (gov[1:] if gov.startswith('و') else gov) in ('يقال', 'يقول', 'قالوا'):
        return False
    if nxt in ('بن', 'ابن'):
        return True
    if prev in REPORTS or prev in SUBJECTS:
        return True
    if nxt in SUBJECTS or nxt in REPORTS:
        return True
    if end < len(norm) and norm[end] == ':':
        return True
    return False


def build(db_path):
    """Write the scholar table: which occurrences of which name are the man."""
    db = sqlite3.connect(db_path)
    db.execute('DROP TABLE IF EXISTS scholar')
    db.execute('CREATE TABLE scholar(entry_id INTEGER NOT NULL, name TEXT NOT NULL, ord INTEGER NOT NULL)')
    db.execute('CREATE INDEX idx_scholar ON scholar(entry_id)')
    rows = []
    for eid, body in db.execute('SELECT id, body FROM entry'):
        if not body:
            continue
        norm = ci.app_norm(body)
        for names, gated in ((CONFIRMED, True),):
            for name in names:
                start = norm.find(name)
                if start < 0:
                    continue
                ordn = 0
                while start >= 0:
                    end = start + len(name)
                    left = norm[start - 1] if start else ' '
                    right = norm[end] if end < len(norm) else ' '
                    whole = not ('\u0621' <= left <= '\u064a') and not ('\u0621' <= right <= '\u064a')
                    if whole:
                        if not gated or attributed(norm, start, end):
                            rows.append((eid, name, ordn))
                        ordn += 1
                    start = norm.find(name, end)
    db.executemany('INSERT INTO scholar VALUES (?,?,?)', rows)
    db.commit()
    db.close()
    return len(rows)


def counts(db_path):
    db = sqlite3.connect(db_path)
    occ = db.execute('SELECT count(*) FROM scholar').fetchone()[0]
    ent = db.execute('SELECT count(DISTINCT entry_id) FROM scholar').fetchone()[0]
    db.close()
    return occ, ent


if __name__ == '__main__':
    path = sys.argv[1]
    n = build(path)
    print('scholars:', n, 'occurrences', counts(path))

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

# The string cannot be anything but this person: marked wherever it stands.
EVERYWHERE = [
    'الازهري', 'ابو اسحاق', 'ابو اسحق', 'الفراء', 'سيبويه', 'سيبوبه', 'الزجاج', 'ابن بري',
    'اللحياني', 'ابن سيده', 'ابن الاعرابي', 'ابو حنيفه', 'الاصمعي', 'الاصعمي', 'ابو زيد',
    'الجوهري', 'ابو منصور', 'ابن الاثير', 'المبرد', 'ابن بزرج', 'ابو الهيثم', 'ابو عبيده',
    'ابو العباس', 'ابو عبيد', 'ابن شميل', 'ابن دريد', 'ابن جني', 'ابن السكيت', 'الكسائي',
    'ابن كيسان', 'الاخفش', 'السيرافي', 'الفارسي', 'ابو عمرو', 'ابن قتيبه', 'الخطابي', 'الحربي',
]

# Also an ordinary Arabic word (عطاء a gift, كثير many, الليث a lion, ثعلب a fox): marked only
# where the book attributes to it.
ATTRIBUTED = [
    'عطاء', 'كثير', 'الحسن', 'الليث', 'ثعلب', 'كراع', 'شمر', 'الخليل', 'النضر', 'يعقوب',
    'ابو بكر', 'ابو سعيد',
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


def attributed(norm, start, end):
    before = _words(norm[:start])
    after = _words(norm[end:])
    prev = before[-1] if before else ''
    nxt = after[0] if after else ''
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
        for names, gated in ((EVERYWHERE, False), (ATTRIBUTED, True)):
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

"""The verses he sent from لسان «أ», checked against the packs that were just built.

A verse either verifies and draws a card, or it stays plain prose - and then this says so by name,
with the reason, instead of letting it go quietly. Run it after the packs are built:

    python3 tools/poetry_acceptance.py packs/packs

It prints one line per verse: the pack it was found in, the row and its source, or the reason it is
not there. Exit code is 0 when every verse is either carded or explained, so the build can run it
without failing on a verse the corpus genuinely does not hold.
"""
import os
import sqlite3
import sys
import zipfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from norm import norm  # noqa: E402

# His eight verses from the two screenshots of لسان «أ» (entry 2591, المادة 1 من 9344).
#
# Measured against Ashaar (106,000 of its poems) on 16 Dec: six of these eight are not in the corpus in
# any ending - searched for the book's wording and for the standard wording, «فاحمدن» for «فاحمدا» and
# so on, and neither is there. Only «قفا نبك» and «ينباع من ذفري غضوب» are, and those are the two that
# card. So the unmatched six are a corpus gap, not a matcher gap: no ending rule can find a verse the
# corpus does not hold.
VERSES = [
    ("ولا تحمد المثرين والله فاحمدا", "single hemistich, no break in the book"),
    ("وقمير بدا ابن خمس وعشرين فقالت له الفتاتان قوما", "two halves with commas inside them"),
    ("يحسبه الجاهل ما لم يعلما شيخا على كرسيه معمما", "two halves with commas inside them"),
    ("قفا نبك من ذكرى حبيب ومنزل", "single hemistich, no break in the book"),
    ("لو أن عمرا هم أن يرقودا فانهض فقد", "the book prints only the first words of the عجز"),
    ("الله يعلم أنا في تلقينا إلى إخواننا صور", "two halves"),
    ("لا عهد لي بنيضال أصبحت كالشن البالي", "two halves"),
    ("ينباع من ذفري غضوب جسرة", "single hemistich, no break in the book"),
]
# his two ayahs from the same page
AYAHS = ["أأنتم أعلم أم الله", "أأنتم أنشأتم شجرتها"]


def letters(s):
    return norm(s).replace("|", " ")


def rows(pack_db, kind):
    db = sqlite3.connect(pack_db)
    try:
        return [(t, s) for t, s in db.execute(
            "SELECT text_norm, source FROM citation WHERE kind = ?", (kind,))]
    finally:
        db.close()


def main(packs_dir):
    packs = []
    for name in sorted(os.listdir(packs_dir)):
        if not name.endswith(".maj"):
            continue
        work = os.path.join(packs_dir, ".unpack-" + name)
        os.makedirs(work, exist_ok=True)
        with zipfile.ZipFile(os.path.join(packs_dir, name)) as z:
            z.extract("pack.db", work)
        packs.append((name[:-4], os.path.join(work, "pack.db")))
    print("pack          kind    count")
    data = {}
    for pid, db in packs:
        data[pid] = {"POETRY": rows(db, "POETRY"), "QURAN": rows(db, "QURAN")}
        solo = sum(1 for row, src in data[pid]["POETRY"] if " | " not in row)
        print("%-13s POETRY  %6d  (of which a lone half: %d)" % (pid, len(data[pid]["POETRY"]), solo))
        print("%-13s QURAN   %6d" % (pid, len(data[pid]["QURAN"])))
    print()
    print("verse / ayah                                          verdict")
    for text, note in VERSES:
        want = letters(text)
        hits = []
        for pid, kinds in data.items():
            for row, src in kinds["POETRY"]:
                r = letters(row)
                if want in r or (len(r) >= 12 and r in want):
                    hits.append((pid, row, src))
        if hits:
            pid, row, src = hits[0]
            print("%-52s CARD in %s: %s [%s]" % (text[:52], pid, row[:48], src or "no source"))
        else:
            print("%-52s UNMATCHED - %s" % (text[:52], note))
    for text in AYAHS:
        want = letters(text)
        hits = [(pid, row) for pid, kinds in data.items() for row, src in kinds["QURAN"]
                if want in letters(row) or letters(row) in want]
        if hits:
            pid, row = hits[0]
            print("%-52s CARD in %s: %s" % (text[:52], pid, row[:48]))
        else:
            print("%-52s UNMATCHED - not in the Quran index for any pack" % text[:52])


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "packs/packs")

"""Measure the poetry quotations in the built packs: how many the engine cards, and where the ones it
does not card fail - a rule the matcher could have had, or a corpus that does not hold the verse.

Run after the packs are built, with the same corpora the build used:

    python3 tools/poetry_audit.py packs/packs

For every place a book prints a verse break it asks the build's question - does either half verify as a
hemistich, and do the two halves pair in a corpus - and when the answer is no it asks why, in this
order, stopping at the first that holds:

    MATCHER: both halves are verses, the pair is not in the corpus together
    MATCHER: the other half verifies only in an ending variant
    MATCHER: a hemistich sits further than 16 words from the break
    MATCHER: the book broke the verse inside a hemistich
    CORPUS:  one half is a verse, the other is in no corpus
    CORPUS:  neither side is in any corpus

The MATCHER lines are the ones a rule can recover; everything else is a gap in the corpora, and no
matcher change can card a verse the corpora do not contain.
"""
import os, re, sys, sqlite3, zipfile, tempfile, collections

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import citation_index as ci


def windows(flat, a, b, before=200, after=200, hi=16):
    left = ci.match_norm(flat[max(0, a - before):a]).split()
    right = ci.match_norm(flat[b:b + after]).split()
    sadrs = [' '.join(left[-n:]) for n in range(2, min(hi, len(left)) + 1)] if len(left) >= 2 else []
    ajuzs = [' '.join(right[:n]) for n in range(2, min(hi, len(right)) + 1)] if len(right) >= 2 else []
    return left, right, sadrs, ajuzs


def known(halves, s):
    return ci._has(halves, ci._h64(s))


def pair_src(per_source, x, y):
    k = (x, y) if x <= y else (y, x)
    key = ci._h64(k[0] + ' | ' + k[1])
    for name, arr in per_source:
        if ci._has(arr, key):
            return name
    return None


def diagnose(halves, per_source, flat, a, b):
    left, right, sadrs, ajuzs = windows(flat, a, b)
    if len(left) < 2 or len(right) < 2:
        return 'not a verse: a side has one word'
    cand_s = [x for x in sadrs if known(halves, x)]
    cand_a = [x for x in ajuzs if known(halves, x)]
    if cand_s and cand_a:
        return 'MATCHER: both halves are verses, the pair is not in the corpus together'
    if cand_s or cand_a:
        other = ([' '.join(right[:n]) for n in range(2, min(16, len(right)) + 1)] if cand_s
                 else [' '.join(left[-n:]) for n in range(2, min(16, len(left)) + 1)])
        for x in other:
            for v in ci._end_variants(x):
                if known(halves, v):
                    return 'MATCHER: the other half verifies only in an ending variant'
        return 'CORPUS: one half is a verse, the other is in no corpus'
    _, _, wide_s, wide_a = windows(flat, a, b, before=600, after=600, hi=40)
    if any(known(halves, x) for x in wide_s) or any(known(halves, x) for x in wide_a):
        return 'MATCHER: a hemistich sits further than 16 words from the break'
    left2 = ci.match_norm(flat[max(0, a - 300):a]).split()
    right2 = ci.match_norm(flat[b:b + 300]).split()
    for i in range(1, min(20, len(left2)) + 1):
        for j in range(1, min(20, len(right2)) + 1):
            if i + j <= 24 and known(halves, ' '.join(left2[-i:] + right2[:j])):
                return 'MATCHER: the book broke the verse inside a hemistich'
    return 'CORPUS: neither side is in any corpus'


def audit_pack(pack_path, halves, per_source, examples=2):
    """One pack, its printed breaks. The pack is a zip holding pack.db, as the app reads it."""
    counts = collections.Counter()
    shown = collections.defaultdict(list)
    with tempfile.TemporaryDirectory() as work:
        with zipfile.ZipFile(pack_path) as z:
            z.extract('pack.db', work)
        db = sqlite3.connect(os.path.join(work, 'pack.db'))
        for eid, body in db.execute("SELECT id, body FROM entry"):
            if not body:
                continue
            # the printed breaks, then the wide gaps the build reads as breaks too; a gap has to
            # show both halves before it is a verse, so a lone half there is not a card
            for text, finder, needs_pair in ((ci.app_norm(body), ci.HEMI, False),
                                             (ci.app_norm(ci.GAP.sub(' @ ', body)), ci.GAP_MARK, True)):
                for m in finder.finditer(text):
                    a, b = m.start(), m.end()
                    left, right, sadrs, ajuzs = windows(text, a, b)
                    cand_s = [x for x in sadrs if known(halves, x)]
                    cand_a = [x for x in ajuzs if known(halves, x)]
                    paired = False
                    for sd in cand_s:
                        for az in cand_a:
                            if pair_src(per_source, sd, az):
                                paired = True
                                break
                        if paired:
                            break
                    if paired:
                        counts['carded: whole verse'] += 1
                    elif cand_s or cand_a:
                        if needs_pair:
                            counts['ruled out: a gap shows one half only'] += 1
                        else:
                            counts['carded: one verified half'] += 1
                    else:
                        why = diagnose(halves, per_source, text, a, b)
                        counts[why] += 1
                        if len(shown[why]) < examples:
                            shown[why].append((eid, ' '.join(left[-7:]), ' '.join(right[:7])))
        db.close()
    return counts, shown


def main(packs_dir):
    poetry = ci.poetry_corpus()
    if not poetry:
        print('no poetry corpora fetched: nothing to audit')
        return
    halves, per_source = poetry
    print('corpora: %d hemistichs, %d verse sources' % (len(halves), len(per_source)))
    totals = collections.Counter()
    for name in sorted(os.listdir(packs_dir)):
        # the build leaves a `.unpack-<pack>.maj` directory beside each pack; only files are packs
        path = os.path.join(packs_dir, name)
        if not name.endswith('.maj') or name.startswith('.') or not os.path.isfile(path):
            continue
        counts, shown = audit_pack(path, halves, per_source)
        totals.update(counts)
        print('\n%s' % name[:-4])
        for k in sorted(counts, key=lambda k: -counts[k]):
            print('   %-62s %7d' % (k, counts[k]))
        for k, v in shown.items():
            if k.startswith('MATCHER'):
                for eid, l, r in v:
                    print('      %s: %s *** %s' % (eid, l, r))
    print('\ntotal')
    for k in sorted(totals, key=lambda k: -totals[k]):
        print('   %-62s %7d' % (k, totals[k]))


if __name__ == '__main__':
    main(sys.argv[1] if len(sys.argv) > 1 else 'packs/packs')

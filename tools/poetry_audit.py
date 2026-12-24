"""Measure the poetry quotations in the built packs: how many the engine cards, and where the ones it
does not card fail - a rule the matcher could have had, or a corpus that does not hold the verse.

Run after the packs are built, with the same corpora the build used:

    python3 tools/poetry_audit.py packs/packs [packs/poetry-audit.tsv]

For every place a book prints a verse break it asks the build's question - does either half verify as a
hemistich, and do the two halves pair in a corpus - and when the answer is no it asks why, in this
order, stopping at the first that holds:

    (the pairing itself is the build's own `citation_index.poetry_pair`, so a break the build
    cards is never reported as a gap here)

    MATCHER: both halves are verses, the pair is not in the corpus together
    MATCHER: the other half verifies only in an ending variant
    MATCHER: a hemistich sits further than 16 words from the break
    MATCHER: the book broke the verse inside a hemistich
    CORPUS:  one half is a verse, the other is in no corpus
    CORPUS:  neither side is in any corpus

The MATCHER lines are the ones a rule can recover; everything else is a gap in the corpora, and no
matcher change can card a verse the corpora do not contain.

Every break is also written to a TSV, one row each, with the entry id, the headword, the book, the
mark that carried the break and the words on either side of it - the MATCHER rows are what a rule is
written from, and the one-word rows are how a book's own segmentation shows itself.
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
    """Why this break draws no card. The category is the count; the detail is what a rule is written
    from - which half verified, how far the hemistich sat, where the book cut the verse."""
    left, right, sadrs, ajuzs = windows(flat, a, b)
    if len(left) < 2 or len(right) < 2:
        return 'not a verse: a side has one word', ('left=%s right=%s' % (' '.join(left[-3:]), ' '.join(right[:3])))
    cand_s = [x for x in sadrs if known(halves, x)]
    cand_a = [x for x in ajuzs if known(halves, x)]
    if cand_s and cand_a:
        # both halves are verses of the corpora; only the pairing is missing. The longest candidate on
        # each side is the hemistich the book printed, so it is what a pairing rule would have to join.
        return ('MATCHER: both halves are verses, the pair is not in the corpus together',
                'sadr=[%s] ajuz=[%s]' % (cand_s[-1], cand_a[-1]))
    if cand_s or cand_a:
        other = ([' '.join(right[:n]) for n in range(2, min(16, len(right)) + 1)] if cand_s
                 else [' '.join(left[-n:]) for n in range(2, min(16, len(left)) + 1)])
        for x in other:
            for v in ci._end_variants(x):
                if known(halves, v):
                    return ('MATCHER: the other half verifies only in an ending variant',
                            'half=[%s] variant=[%s]' % (x, v))
        return ('CORPUS: one half is a verse, the other is in no corpus',
                'half=[%s] side=%s' % (cand_s[-1] if cand_s else cand_a[-1], 'sadr' if cand_s else 'ajuz'))
    _, _, wide_s, wide_a = windows(flat, a, b, before=600, after=600, hi=40)
    far_s = [x for x in wide_s if known(halves, x)]
    far_a = [x for x in wide_a if known(halves, x)]
    if far_s or far_a:
        return ('MATCHER: a hemistich sits further than 16 words from the break',
                'distance=%d/%d half=[%s]' % (len(wide_s[-1].split()) if far_s else 0,
                                              len(wide_a[0].split()) if far_a else 0,
                                              (far_s[-1] if far_s else far_a[0])))
    left2 = ci.match_norm(flat[max(0, a - 300):a]).split()
    right2 = ci.match_norm(flat[b:b + 300]).split()
    for i in range(1, min(20, len(left2)) + 1):
        for j in range(1, min(20, len(right2)) + 1):
            if i + j <= 24 and known(halves, ' '.join(left2[-i:] + right2[:j])):
                return ('MATCHER: the book broke the verse inside a hemistich',
                        'left=%d right=%d verse=[%s]' % (i, j, ' '.join(left2[-i:] + right2[:j])))
    return 'CORPUS: neither side is in any corpus', ''


def pack_rows(db, eid):
    """The verse rows the built pack carries for this entry, as word lists."""
    out = []
    for (t,) in db.execute("SELECT text_norm FROM citation WHERE entry_id=? AND kind='POETRY'", (eid,)):
        out.append(ci.match_norm(t.replace('|', ' ')).split())
    return out


def in_pack(rows, verse):
    """Is this verse one of the entry's rows? The whole run of its words, in the pack's own form."""
    w = ci.match_norm(verse).split()
    if len(w) < 2:
        return False
    for cw in rows:
        for k in range(len(cw) - len(w) + 1):
            if cw[k:k + len(w)] == w:
                return True
    return False


def audit_pack(pack_path, halves, per_source, examples=2, dump=None):
    """One pack, its printed breaks. The pack is a zip holding pack.db, as the app reads it."""
    counts = collections.Counter()
    shown = collections.defaultdict(list)
    book = os.path.basename(pack_path)[:-4]
    with tempfile.TemporaryDirectory() as work:
        with zipfile.ZipFile(pack_path) as z:
            z.extract('pack.db', work)
        db = sqlite3.connect(os.path.join(work, 'pack.db'))
        for eid, headword, body in db.execute("SELECT id, headword, body FROM entry"):
            if not body:
                continue
            rows = pack_rows(db, eid)
            # the printed breaks, then the wide gaps the build reads as breaks too; a gap has to
            # show both halves before it is a verse, so a lone half there is not a card
            for marker, text, finder, needs_pair in (('mark', ci.app_norm(body), ci.HEMI, False),
                                                     ('gap', ci.app_norm(ci.GAP.sub(' @ ', body)), ci.GAP_MARK, True)):
                for m in finder.finditer(text):
                    a, b = m.start(), m.end()
                    left, right, sadrs, ajuzs = windows(text, a, b)
                    cand_s = [x for x in sadrs if known(halves, x)]
                    cand_a = [x for x in ajuzs if known(halves, x)]
                    # the build's own matcher, not a copy of it: it tries the word shifts and the
                    # ending variants, so a break it cards is counted as carded here too and the
                    # MATCHER group is the gap the build really has, not the gap a plain pairing has.
                    # It returns the verse it paired, which is the form to look for in the pack -
                    # the plain window's candidates are empty wherever a shift was what matched
                    pr = ci.poetry_pair(text, a, b, halves, per_source)
                    paired = pr is not None
                    if paired:
                        # what the pack actually carries is the thing that ships: a verse the build
                        # paired but did not write into the pack is a fault of its own, and is named
                        verse = pr[0].replace(' | ', ' ') if pr else ''
                        if verse and in_pack(rows, verse):
                            counts['carded: whole verse, in the pack'] += 1
                            why, detail = 'carded: whole verse, in the pack', ''
                        else:
                            counts['carded by the matcher, missing from the pack'] += 1
                            why, detail = 'carded by the matcher, missing from the pack', verse
                    elif cand_s or cand_a:
                        if needs_pair:
                            counts['ruled out: a gap shows one half only'] += 1
                            why, detail = 'ruled out: a gap shows one half only', 'half=[%s]' % (cand_s[-1] if cand_s else cand_a[-1])
                        else:
                            counts['carded: one verified half'] += 1
                            why, detail = 'carded: one verified half', 'half=[%s]' % (cand_s[-1] if cand_s else cand_a[-1])
                    else:
                        why, detail = diagnose(halves, per_source, text, a, b)
                        diag = why
                        if why.startswith('MATCHER'):
                            mv = re.search(r'verse=\[(.*)\]$', detail)
                            if mv and in_pack(rows, mv.group(1)):
                                why = 'MATCHER, but the pack holds it (found at another break)'
                            else:
                                why = 'MATCHER, and the pack does not hold it'
                        # a gap is a layout space, not the book's mark: one word beside it is not a
                        # verse cut short, it is a space that never carried a verse. Counted apart,
                        # so a modern book's double spaces (الوسيط has thousands) do not read as a
                        # book whose text is broken
                        if needs_pair and why == 'not a verse: a side has one word':
                            why = 'ruled out: a gap with one word on a side'
                        # A break inside a hemistich is the one MATCHER row a rule could recover by
                        # joining the two printed lines. Whether joining gains anything is a separate
                        # question from whether the joined words are a hemistich: the verse still has
                        # to pair with its other half in a corpus, or the join changes the page and
                        # cards nothing. Counted apart, and only for joins of four words or more: a
                        # two-word join is a coincidence («و ما», «كل شيء») and joining on it would
                        # card junk.
                        if diag == 'MATCHER: the book broke the verse inside a hemistich':
                            m2 = re.findall(r'left=(\d+) right=(\d+)', detail)
                            if not m2:
                                counts['join: a hemistich break with no measured span'] += 1
                                m2 = None
                            if m2:
                                i, j = int(m2[0][0]), int(m2[0][1])
                                joined = ' '.join(left[-i:] + right[:j])
                                tail = right[j:]
                                gain = None
                                for n in range(2, min(16, len(tail)) + 1):
                                    if pair_src(per_source, joined, ' '.join(tail[:n])):
                                        gain = ' '.join(tail[:n])
                                        break
                                # whether the pack already holds the verse decides which side of the
                                # app the fix belongs on: a verse the pack carries only needs the page
                                # to draw it across the break, one it does not carry needs the pack
                                # to card it first
                                held = why.startswith('MATCHER, but the pack holds it')
                                if i + j >= 4:
                                    if gain:
                                        counts['join: pairs after the join, %s' % ('pack holds it' if held else 'pack does not hold it')] += 1
                                    else:
                                        counts['join: no pair after the join, %s' % ('pack holds it' if held else 'pack does not hold it')] += 1
                                else:
                                    counts['join: a two-word join, too short to be a verse'] += 1
                        counts[why] += 1
                        if len(shown[why]) < examples:
                            shown[why].append((eid, ' '.join(left[-7:]), ' '.join(right[:7])))
                    if dump is not None:
                        dump.write('\t'.join([book, str(eid), headword or '', marker, why, detail,
                                              ' '.join(left[-16:]), ' '.join(right[:16])]) + '\n')
        db.close()
    return counts, shown


def main(packs_dir, dump_path=None):
    poetry = ci.poetry_corpus()
    if not poetry:
        print('no poetry corpora fetched: nothing to audit')
        return
    halves, per_source = poetry
    print('corpora: %d hemistichs, %d verse sources' % (len(halves), len(per_source)))
    totals = collections.Counter()
    dump = open(dump_path, 'w', encoding='utf-8') if dump_path else None
    if dump:
        dump.write('\t'.join(['book', 'entry', 'headword', 'marker', 'category', 'detail', 'left', 'right']) + '\n')
    try:
        for name in sorted(os.listdir(packs_dir)):
            # the build leaves a `.unpack-<pack>.maj` directory beside each pack; only files are packs
            path = os.path.join(packs_dir, name)
            if not name.endswith('.maj') or name.startswith('.') or not os.path.isfile(path):
                continue
            counts, shown = audit_pack(path, halves, per_source, dump=dump)
            totals.update(counts)
            print('\n%s' % name[:-4])
            for k in sorted(counts, key=lambda k: -counts[k]):
                print('   %-62s %7d' % (k, counts[k]))
            for k, v in shown.items():
                if k.startswith('MATCHER'):
                    for eid, l, r in v:
                        print('      %s: %s *** %s' % (eid, l, r))
    finally:
        if dump:
            dump.close()
    print('\ntotal')
    for k in sorted(totals, key=lambda k: -totals[k]):
        print('   %-62s %7d' % (k, totals[k]))


if __name__ == '__main__':
    main(sys.argv[1] if len(sys.argv) > 1 else 'packs/packs',
         sys.argv[2] if len(sys.argv) > 2 else None)

import re, itertools
_DIAC = re.compile('[\u0610-\u061a\u064b-\u065f\u0670\u06d6-\u06dc\u06df-\u06e8\u06ea-\u06ed\u0640]')
_MAP = str.maketrans({'أ':'ا','إ':'ا','آ':'ا','ٱ':'ا','ى':'ي','ة':'ه','ؤ':'و','ئ':'ي',
  '٠':'0','١':'1','٢':'2','٣':'3','٤':'4','٥':'5','٦':'6','٧':'7','٨':'8','٩':'9',
  '۰':'0','۱':'1','۲':'2','۳':'3','۴':'4','۵':'5','۶':'6','۷':'7','۸':'8','۹':'9'})
AUG = set('اويتمنسلهء')
def plain(s):
    """Remove diacritics and tatweel only (hamza forms kept). Mirrors Normalizer.plain."""
    return _DIAC.sub('', s)
def norm(s):
    """Orthographic normalization. Must stay identical to Normalizer.norm."""
    return plain(s).translate(_MAP)
def strip_al(w):
    return w[2:] if w.startswith('ال') and len(w) >= 4 else w
def root_candidates(word):
    """Candidate 3/4-letter roots for a normalized word. Mirrors Normalizer.rootCandidates."""
    w0 = plain(word).rstrip('ةًٌٍ'); w = strip_al(norm(w0)); w = re.sub(r'[^\u0621-\u064a]', '', w)
    out = []
    def add(x):
        if x not in out: out.append(x)
    n = len(w)
    if n == 3: add(w)
    if n == 2: add(w + w[1])
    if n > 8: w = w[:8]; n = 8
    for L in (3, 4):
        if n <= L: continue
        for idx in itertools.combinations(range(n), L):
            dropped = [w[i] for i in range(n) if i not in idx]
            if all(c in AUG for c in dropped): add(''.join(w[i] for i in idx))
    for L in (2,):
        for idx in itertools.combinations(range(n), L):
            if n > 2 and all(c in AUG for c in [w[i] for i in range(n) if i not in idx]):
                add(w[idx[0]] + w[idx[1]] + w[idx[1]])
    if n == 4: add(w)
    return out

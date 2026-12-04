"""Fiqh al-lugha: heading cleanup (authority chain -> source label) and a precision-first
explained-word index. Only patterns that name the word unambiguously are used:
  1. "إذا/فإذا <condition> فهو/فهي X وY"   -> X, Y   (graded-state chains)
  2. "X لـ<noun>."                         (الشحيج للبغل)  three-token sentence
  3. "X <short gloss> عن <authority>."     first word of an attributed short statement
Authority names never become terms."""
import re
from mukhassas_terms import is_attr, SINGLE, AUTH2, PRE, STOP, GENERIC, NAMEW, strip_pre
CHAIN = re.compile(r'[\s.،"]*"((?:وجدته|علقته)?\s*(?:\S+\s+)?عن\s[^"]*)"\d*[\s.]*$')
def split_heading(h):
    m = CHAIN.search(h)
    if not m: return h, ''
    t = h[:m.start()].rstrip(' .،"').strip()
    return (t + '"' if t.count('"') % 2 else t), m.group(1).strip()
AR = re.compile(r'^[\u0621-\u064a\u064b-\u0652]+$')
BAD = STOP | GENERIC | NAMEW | set('أي يعني نحو مثل هذا ذلك أيضا يقال إذا فإذا ثم فإن وإن إن أن فإنه وأن لو لا لما فقد وقد قد'.split())
def ok(w):
    w = w.strip('،:؛.()"« »')
    base = strip_pre(w)
    return bool(AR.match(w)) and len(base) >= 3 and w not in BAD and base not in BAD and not w.startswith(('ال',)) or (bool(AR.match(w)) and w.startswith('ال') and len(w) >= 5 and w not in BAD and w not in NAMEW)
def is_name(w): return strip_pre(w) in NAMEW or w in NAMEW
def sentences(body):
    t = re.sub(r'\s+', ' ', body)
    return [s.strip() for s in re.split(r'(?<=[.؟!])\s+', t) if s.strip()]
def extract(secs):
    out = []; seen = set()
    for si, x in enumerate(secs):
        for s in sentences(x['body']):
            s = s.strip('"').replace('آل', 'ال').replace('إبن', 'ابن').replace('آبن', 'ابن')
            toks = s.split(' ')
            # 1. graded chain
            if toks[0] in ('إذا', 'فإذا', 'وإذا') and ' فهو ' in ' ' + s + ' ' or ' فهو ' in s and s.startswith(('إذا', 'فإذا')):
                m = re.match(r'^(?:ف|و)?إذا (.+?) (?:ف)?(?:هو|هي) (\S+)(?: و(\S+))?(?: [^.]*)?\.?$', s)
                if m:
                    cond = m.group(1)
                    if len(cond.split()) <= 9:
                        for w in (m.group(2), m.group(3)):
                            if w and ok(w.rstrip('،.')) and not is_name(w.rstrip('،.')):
                                w = w.rstrip('،.'); k = (si, w)
                                if k not in seen: seen.add(k); out.append((si, w, '', 'إذا ' + cond))
                continue
            # 2. "X للبغل."
            if len(toks) == 2 and toks[1].startswith('لل') or (len(toks) == 2 and toks[1].startswith('ل') and len(toks[1]) > 3 and toks[1][1:2] == 'ل'):
                w = toks[0]
                if ok(w) and not is_name(w): k = (si, w); 
                if ok(w) and k not in seen: seen.add(k); out.append((si, w, '', s.rstrip('.')))
                continue
            # 3. attributed short statement "X gloss عن A."
            m = re.match(r'^(\S+) ((?:\S+ ){1,6}?)عن (.+?)\.?$', s)
            if m and len(toks) <= 12 and not re.search(r'[:{\[\]"]', s) and is_attr(m.group(3).split(' '), 0) and 'فهو' not in s:
                w = m.group(1)
                if ok(w) and not is_name(w) and not is_name(m.group(2).split()[0].rstrip('،')):
                    k = (si, w)
                    if k not in seen: seen.add(k); out.append((si, w, m.group(3).strip(' .'), m.group(2).strip()))
    return out

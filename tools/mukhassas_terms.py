"""Explained-word index for المخصص: its chapters are run-on prose where each statement is
"[authority] word - meaning". Authority names (ابن دريد, أبو عبيد ...) are NOT words: they are
stripped from the term list and kept only as the source label of the statement."""
import re, collections
AUTH2 = ('عبيد عبيدة زيد حنيفة علي حاتم الأعرابي جني جنى عمرو الحسن العباس سعيد إسحاق إسحق قتيبة بكر الخطاب صاحب دريد السكيت العين الكتاب الاعرابي الأنباري كيسان حبيب نصر عثمان مالك رياش يوسف الكلبي').split()
SINGLE = 'سيبويه الأصمعي الفارسي ثعلب الخليل الفراء قطرب اللحياني الكسائي الزجاج الأحمر الشيباني الأخفش المبرد كراع يعقوب الكلابي الأموي الباهلي اليزيدي الزيادي'.split()
PRE = ('ابن', 'أبو', 'أبي', 'أبا', 'صاحب')
def strip_pre(w): return re.sub(r'^[وفب]', '', w) if len(w) > 3 else w
def is_attr(toks, i):
    """length of the attribution name starting at toks[i] (0 if none)."""
    w = re.sub(r'[،:؛.]+$', '', toks[i]); w0 = strip_pre(w) if w not in PRE else w
    if w0 in SINGLE: return 1
    if w0 in PRE and i + 1 < len(toks):
        n2 = re.sub(r'[،:؛.]+$', '', toks[i+1])
        if n2 in AUTH2 or n2.startswith('ال') and n2 in AUTH2: return 2
    return 0
STOP = set('''هو وهو هي وهي من في على عن به بها له لها وقيل قيل أيضا أيضاً وقد قد ما وما كل وكل إذا وإذا أي وأي إنه إن وإن أن وأن
ثم أو ذلك وذلك هذا هذه التي الذي فهو فهي لا ولا لم كذلك وكذلك مثل ومثل يقال ويقال قال وقال وأنشد أنشد فيه منه وفي ومن إلى حتى
غير وغير ليس وليس كان وكان كأنه كأنها بل بين عند والجمع الجمع والاسم الاسم جمع وجمعه والواحد واحدته وواحدته'''.split())
GENERIC = set('عليه كله عنه إليه وغيره واحد شيئا بكلمة أمرهم أمره ماله الله بالمكان فلانا إليها عليها منه منها بعضه كلها بعضهم أحد هذا ذاك '.split()) | set('الرجل القوم الشيء الأرض الأمر فلان الناس شيء رجل امرأة وناقة ورجل وامرأة أرض وأرض ناقة فرس وفرس بعير الإبل الماء الليل النهار الدهر الخير الشر الشعر الكلام المرأة الجمل الإنسان الأمة الشاة الدابة الدار الحي القدر'.split())
DESCR = set('رجل امرأة ناقة شاة فرس بعير أرض ماء ثوب سحاب شجرة نخلة ضرب'.split())
NAMEW = set(SINGLE) | set(AUTH2) | set(PRE)
def terms(body):
    t = re.sub(r'\s+', ' ', body.replace('\n', ' '))
    toks = t.split(' ')
    n = len(toks)
    attr_at = {}; j = 0
    while j < n:
        k = is_attr(toks, j)
        if k: attr_at[j] = k; j += k
        else: j += 1
    in_attr = set(x for a, l in attr_at.items() for x in range(a, a + l))
    out = []; cur = ''
    for i in range(n):
        if i in attr_at: cur = ' '.join(re.sub(r'[،:؛.]+$', '', x) for x in toks[i:i+attr_at[i]])
        if toks[i] != '-' or i < 1 or (i - 1) in in_attr: continue
        w1 = toks[i-1].strip('،:؛.()"')
        if not w1 or w1 in STOP or strip_pre(w1) in STOP or w1 in GENERIC or strip_pre(w1) in GENERIC: continue
        if re.search(r'[^\u0621-\u064a\u064b-\u0652 ]', w1) or len(strip_pre(w1)) < 2 or w1 in NAMEW: continue
        hw = w1
        if len(w1) > 3 and w1[0] in 'وف' and not w1.startswith(('فر','وا','فا')) : hw = w1[1:]
        elif w1.startswith('وا') and len(w1) > 4: hw = w1[1:]
        if i >= 2 and (i - 2) not in in_attr:
            w2 = toks[i-2].strip('،:؛.()"')
            if strip_pre(w2) in DESCR and not toks[i-2].endswith(('،', ':', '.')): hw = strip_pre(w2) + ' ' + w1
        if hw == w1 and w1.endswith('ا') and len(w1) < 4: continue
        # meaning text: up to 140 chars after the dash, cut at the next authority name
        end = i + 1; g = []
        while end < n and end not in in_attr and len(' '.join(g)) < 140: g.append(toks[end]); end += 1
        out.append((hw, cur, ' '.join(g).strip()))
    return out, toks

def extract(sections):
    """-> list of (entry_index_in_sections, term, authority, gloss). Over-frequent generic nouns are dropped."""
    full = collections.Counter(re.findall(r'[\u0621-\u064a]+', ' '.join(x['body'] for x in sections)))
    raw = []
    for si, x in enumerate(sections):
        for hw, a, g in terms(x['body'])[0]: raw.append((si, hw, a, g))
    cnt = collections.Counter(r[1] for r in raw)
    return [r for r in raw if not (cnt[r[1]] > 10 and full[r[1].split()[-1]] > 250) and len(r[3]) > 8]

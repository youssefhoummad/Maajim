"""محرك الآيات: الآية تُعرَف بنصّها، ويشهد لها سياقُ الاستشهاد.

الكثير من الآيات في هذه الكتب مطبوعٌ بلا علامة، فلا بدّ من نصّ المصحف نفسه. والمقارنة على الحروف
وحدها (بلا تشكيل ولا علامات قرآنية) كما يفعل البناء في كل شاهد. والشرط قويّ: آيةٌ كاملة، لا كلمة أو
كلمتان تتفقان اتفاقاً - ثلاث كلمات تتفق 25,118 مرة في لسان وحده، والآية الكاملة 707.

والسياق أوّل: لا تُوسم آية إلا إذا جاءت بعد صيغة استشهاد قرآني في السطر نفسه (أو في آخر السطر قبله)،
أو بين ﴿﴾، أو بعد سورة مسمّاة. ويُرفض إذا كان السياق سياقَ حديث أو ذكر - «قال النبي»، «ﷺ»، «كان
يقول»، «كان يقرأ»، «رواه»، «أخرجه» - لأن الكلمة قرآن والموضع ليس موضع استشهاد، وهذا اختياره.

والبسملة مستبعدة عن قصد: هي آية في المصحف وعنوانٌ في كل كتاب، فلا تصلح شاهداً على استشهاد.

وآيةٌ من ثلاث كلمات أو أقلّ تُشترط لها صيغةٌ في السطر نفسه تليها بثلاث كلمات، وأن تكون فريدة في نصّ
المصحف - وإلا وُسم «الرحمن» في كل سطر، و«العصر» في «صلاة العصر»، و«يس» و«طه» في تراجم المواد.
"""
import re

# صيغ الاستشهاد كما تطبعها الكتب، لا كما نتمنّاها: فيها verbs القراءة والاقتباس
CITE = ('التنزيل', 'القران', 'قوله', 'قولها', 'قولهم', 'تعالي', 'قال الله', 'الايه', 'سوره',
        'انزل', 'نزل', 'عز وجل', 'قرئ', 'قرا', 'من قراها', 'يقال', 'فيقال', 'ذكر الله', 'في التزيل')
# الرفض على الإسناد لا على الاسم: مجرّد كلمة «الحديث» في السطر ليست سياقاً يدلّ على حديث
REFUSE = ('قال النبي', 'صلي الله عليه وسلم', 'ﷺ', 'في الحديث', 'الحديث الذي', 'كان يقول',
          'كان يقرا', 'اذكار', 'اعوذ', 'رواه', 'اخرجه', 'روي عن النبي', 'عن النبي')
MARKS = '﴿﴾{}'


def _rx(words):
    return re.compile('|'.join(re.escape(w) for w in words))


CITE_RX = _rx(CITE)
REFUSE_RX = _rx(REFUSE)


def index(verses, text, basmala):
    """فهرس الآيات: أول كلمتين ← الآيات، وكلمة واحدة ← الآيات المفردة، ومجموعة الفريدات."""
    two, one, unique = {}, set(), set()
    for v in verses:
        if v == basmala:
            continue          # عنوان كل كتاب، لا شاهد استشهاد
        w = v.split()
        if len(w) == 1:
            one.add(v)
        else:
            two.setdefault(' '.join(w[:2]), []).append(v)
        if text.count(' ' + v + ' ') == 1:
            unique.add(v)
    return two, one, unique


def spans(line, prev_line, two, one, unique, match_norm, app_norm):
    """(الآيات, صيغةُ الاستشهاد) في سطر واحد. لا تُرجع شيئاً حيث لا سياق."""
    nl = app_norm(line)
    prev = app_norm(prev_line or '')
    if REFUSE_RX.search(nl) or REFUSE_RX.search(prev):
        return []
    words = match_norm(line).split()
    if not words:
        return []
    starts = [len(match_norm(nl[:m.end()]).split()) for m in CITE_RX.finditer(nl)]
    prev_ends = bool(re.search(r'(?:' + CITE_RX.pattern + r')[^.]{0,40}$', prev))
    out = []
    for i in range(len(words)):
        cands = list(two.get(' '.join(words[i:i + 2]), ()))
        if words[i] in one:
            cands.append(words[i])
        for v in cands:
            n = len(v.split())
            if i + n > len(words) or ' '.join(words[i:i + n]) != v:
                continue
            same = any(0 <= i - s <= (3 if n <= 3 else 6) for s in starts)
            near_prev = i <= 6 and prev_ends
            if not (same or near_prev):
                continue
            if n <= 3 and (not same or v not in unique):
                continue
            out.append(v)
    return out

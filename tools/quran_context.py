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
        'انزل', 'نزل', 'عز وجل', 'قرئ', 'قرا', 'من قراها', 'يقال', 'فيقال', 'ذكر الله', 'في التزيل',
        # «ومثله:»، «ومثل قوله:»، «وكقوله:» - الصيغة التي يقدّم بها الكتاب آيةً ثانية بعد آية،
        # وكانت غير معروفة فتُرفض الآية لأن لا صيغة قبلها.
        'ومثله', 'مثله', 'ومثل قوله', 'مثل قوله', 'وكقوله', 'كقوله', 'ومثل ذلك', 'ونحوه')
# الرفض على الإسناد لا على الاسم: مجرّد كلمة «الحديث» في السطر ليست سياقاً يدلّ على حديث
REFUSE = ('قال النبي', 'صلي الله عليه وسلم', 'ﷺ', 'في الحديث', 'الحديث الذي', 'كان يقول',
          'كان يقرا', 'اذكار', 'اعوذ', 'رواه', 'اخرجه', 'روي عن النبي', 'عن النبي')
# صيغٌ تصرّح بأن ما بعدها قرآن - «قال تعالى»، «وفي التنزيل»، «قوله عز وجل» - فهي تغلب كلمةَ
# «ﷺ» أو «رواه» الواقعة في مقدّمة الكلام، بخلاف «قوله» و«ومثله» فهي محتملة.
STRONG = ('تعالي', 'التنزيل', 'في التزيل', 'قال الله', 'عز وجل', 'عز اسمه', 'القران', 'الايه',
          'سوره', 'انزل', 'نزل', 'قرئ', 'قرا')
MARKS = '﴿﴾{}'


def _rx(words):
    return re.compile('|'.join(re.escape(w) for w in words))


CITE_RX = _rx(CITE)
REFUSE_RX = _rx(REFUSE)
STRONG_RX = _rx(STRONG)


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


# الرفض بالسياق لا بالسطر: لسان يطبع المادة كلها في سطر واحد، فكلمة «رواه» أو «ﷺ» في آخر الفقرة
# كانت تُسقط آيةً في أولها. الحدّ هنا: الكلمة الرافضة ترفض الآية إذا وقعت في مقدّمة الاستشهاد أو
# داخله - لا إذا وقعت في جملة أخرى من السطر نفسه.
REFUSE_BEFORE = 10      # كلمات قبل صيغة الاستشهاد تُعدّ مقدّمةً له
REFUSE_AFTER = 3        # كلمات بعد آخر كلمة من الآية تُعدّ داخلةً في الاستشهاد


def spans(line, prev_line, two, one, unique, match_norm, app_norm):
    """(الآيات, صيغةُ الاستشهاد) في سطر واحد. لا تُرجع شيئاً حيث لا سياق."""
    nl = app_norm(line)
    prev = app_norm(prev_line or '')
    words = match_norm(line).split()
    refuse_at = [len(match_norm(nl[:m.start()]).split()) for m in REFUSE_RX.finditer(nl)]
    prev_words = match_norm(prev).split()
    prev_refuse = [len(match_norm(prev[:m.start()]).split()) for m in REFUSE_RX.finditer(prev)]
    if not words:
        return []
    starts = [len(match_norm(nl[:m.end()]).split()) for m in CITE_RX.finditer(nl)]
    strong = [len(match_norm(nl[:m.end()]).split()) for m in STRONG_RX.finditer(nl)]
    prev_ends = bool(re.search(r'(?:' + CITE_RX.pattern + r')[^.]{0,40}$', prev))
    out = []
    accepted = []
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
            # آيةٌ تلي آيةً مقبولة في السطر نفسه: تتمّة الاقتباس، لا استشهادٌ جديد
            adjacent = any(ai + an <= i <= ai + an + 3 for ai, an in accepted)
            if not (same or near_prev or adjacent):
                continue
            # سياق حديث أو ذكر: يُرفض إذا كان في مقدّمة هذا الاستشهاد أو داخله
            lead = max([s for s in starts if s <= i], default=None)
            strong_lead = max([s for s in strong if s <= i], default=None)
            # صيغةٌ صريحة أقربُ من كل صيغة محتملة تغلب كلمة الحديث البعيدة
            guarded = not (strong_lead is not None and lead is not None and strong_lead == lead)
            lo = (lead - REFUSE_BEFORE) if lead is not None else (i - 8)
            if guarded and any(lo <= r <= i + n + REFUSE_AFTER for r in refuse_at):
                continue
            if prev_refuse and i <= 6 and any(r >= len(prev_words) - 14 for r in prev_refuse):
                continue
            if n <= 3 and (not same or v not in unique) and not adjacent:
                continue
            out.append(v)
            accepted.append((i, n))
    return out

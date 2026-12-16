"""سياق البيت: هل هذا الكلام بيتُ شعر وإن لم تشهد عليه المدوّنة؟

المدوّنة تشهد على 18 ألف بيت، ولا تحوي ما يطبع في هذه الكتب من شواهد لا تُحصى. فالحكم هنا للسياق:
ما الذي جاء قبل البيت، وهل هو من صيغ الاستشهاد - «وأنشد»، «وقال»، «وتمثل»، «وقول الشاعر»، أو اسم
شاعر في آخر السطر - أو بحرٌ مسمّى في النص. والبحر والقافية والشكل شهودٌ مؤكِّدة لا حاكمة.

والمنع أولاً: البيت لا يحمل «؛» ولا «:»، ولا يبدأ بأداة شرح («أي»، «معناه»، «قولهم»، «ومنه»،
«يعني»، «والجمع»، «الواحد»، «مصدر»)، ولا يحمل ألفاظ المعجم («الجمع»، «الواحد»، «مصدر»، «جماعة»)،
ولا يحمل حاشية المحقق («[[» أو «هكذا في الأصل»)، ولا ينتهي شطره بحرف عطف معلّق.

والفاصلة ليست علامة نثر: 92% من الأبيات التي تشهد عليها المدوّنة في لسان تحمل فاصلة داخل الشطر.
"""
import re

# الحروف تُطابق مع تشكيلها: النص المطبوع مشكول في بعض الكتب دون بعض
_D = '[\u0610-\u061A\u064B-\u065F\u0670\u06D6-\u06ED]*'


def _fuzzy(s):
    return ''.join(re.escape(c) + _D for c in s)


INTRODUCERS = ['وأنشد', 'أنشد', 'وأنشدنا', 'أنشدنا', 'وقال', 'قال', 'وتمثل', 'تمثل',
               'وقول الشاعر', 'قول الشاعر', 'وقوله', 'يقول', 'وقال الشاعر', 'قال الشاعر',
               'وقال الراجز', 'قال الراجز', 'وأنشد غيره', 'وأنشد أيضاً']
BUHUR = ['الطويل', 'المديد', 'البسيط', 'الوافر', 'الكامل', 'الهزج', 'الرجز', 'الرمل', 'السريع',
         'المنسرح', 'الخفيف', 'المضارع', 'المقتضب', 'المجتث', 'المتقارب', 'المتدارك']
# «من الرمل» في معجم رملٌ لا بحر، فلا يُقبل اسمُ بحرٍ يكون أيضاً كلمةً عادية
BUHUR_NAMED = [b for b in BUHUR if b != 'الرمل']

INTRO_END = re.compile(r'(?:' + '|'.join(_fuzzy(x) for x in INTRODUCERS) + r')\s*:?\s*$')

# عائلة الاستشهاد لا أعيانُه: فعلُ القول أو مصدرُه، ثم صاحبُه إن ذُكر - «قال الراجز»، «قول الراجز»،
# «قول الشاعر»، «قول الآخر»، «يقول الأعرابي». القائمة أعلاه تُبقي ما طُبع، وهذا يغطي ما لم يُطبع بعد.
_SAY = ['قال', 'قول', 'يقول', 'أنشد', 'إنشاد', 'تمثل', 'يتمثل', 'ذكر']
_WHO = ['شاعر', 'راجز', 'آخر', 'آخرين', 'أعرابي', 'شعراء', 'رجل', 'رجلين', 'غيرهم']
_QAL = r'(?:^|[\s.؛،])(?:' + _fuzzy('و') + r')?(?:' + '|'.join(_fuzzy(x) for x in _SAY) + r')'
INTRO_FAMILY = re.compile(
    # صاحبُ القول مذكور: «قول الراجز»، «قول الآخر»، «يقول الأعرابي»
    _QAL + r'\s*(?:' + _fuzzy('ال') + r')?(?:' + '|'.join(_fuzzy(x) for x in _WHO) + r')\s*[:.]?\s*$'
    # أو بلا صاحب، بشرط النقطتين: «وقال:»، «ومن قوله:» - والشرط يمنع «كما يقول» و«وذكر» آخر السطر
    + r'|' + _QAL + r'\s*:\s*$')
METRE_NAMED = re.compile(_fuzzy('من ') + '(?:' + '|'.join(_fuzzy(b) for b in BUHUR_NAMED) + r')\s*[:]?\s*$')
POET_LINE = re.compile(_fuzzy('قال ') + r'[^:؛]{2,30}' + _fuzzy(':') + r'\s*$')

GLOSS_OPEN = re.compile(r'^\s*(?:' + '|'.join(_fuzzy(x) for x in
    ['أي', 'معناه', 'معناها', 'قولهم', 'ومنها', 'ومنه', 'يعني', 'وقيل', 'قيل', 'والجمع',
     'الجمع', 'الواحد', 'الواحدة', 'مصدر', 'أصله', 'والأصل', 'القياس', 'ومعناه']) + r')')
FURNITURE = re.compile('|'.join(_fuzzy(x) for x in
    ['الجمع', 'الواحد', 'الواحدة', 'مصدر', 'يعني', 'قولهم', 'ومعناه', 'ومعناها',
     'والأصل', 'القياس', 'أصله', 'جماعة', 'أي:']))
# «؛» و«:» بنيةٌ لا ترقيم، وحاشية المحقق تُرفض، وحرف عطف معلّق آخر الشطر علامة قطع
STRUCTURAL = re.compile(r'[؛:]')
EDITOR_NOTE = re.compile(r'\[\[|\]\]|هكذا في الأصل|كذا في الأصل|كذا فى الأصل')
DANGLING = re.compile(r'(?:^|\s)(?:و|أو|ثم|ف)\s*$')


# حاشية المحقّق تُقطع لا تُرفض: «[[. في الصفحة السابقة: ...» تُلصق بآخر السطر، فتُطيل الشطر وتضع
# فيه نقطتين فتُسقط البيت. القطع يبقي البيت ويُذهب الحاشية.
NOTE = re.compile(r'\s*\[\[.*$', re.S)


def strip_note(s):
    return NOTE.sub('', s or '')


def judge(prev_line, sadr, ajuz):
    """(السياق, العبارة الحاملة, سبب المنع) - الأول None حين يُمنع.

    العبارة الحاملة هي ما في السطر السابق من صيغة الاستشهاد كما طُبعت: «وأنشد»، «قال ابن أحمر»،
    «من الطويل». تُعرض على البطاقة ليعرف القارئ من أين جاء البيت، فترجع بنصها لا برمز."""
    prev_line, sadr, ajuz = strip_note(prev_line), strip_note(sadr), strip_note(ajuz)
    if STRUCTURAL.search(sadr) or STRUCTURAL.search(ajuz):
        return None, None, 'structural punctuation'
    if EDITOR_NOTE.search(sadr) or EDITOR_NOTE.search(ajuz):
        return None, None, 'editor note'
    if DANGLING.search(sadr) or DANGLING.search(ajuz):
        return None, None, 'dangling conjunction'
    if GLOSS_OPEN.match(sadr.strip()):
        return None, None, 'gloss opener'
    if FURNITURE.search(sadr) or FURNITURE.search(ajuz):
        return None, None, 'dictionary furniture'
    ws, wa = len(sadr.split()), len(ajuz.split())
    if not (2 <= ws <= 10 and 2 <= wa <= 10):
        return None, None, 'shape'
    lead = (prev_line or '').strip()
    for rx, sig in ((METRE_NAMED, 'named metre'), (POET_LINE, 'poet named'),
                    (INTRO_END, 'introducer'), (INTRO_FAMILY, 'introducer')):
        m = rx.search(lead)
        if m:
            carrier = m.group(0).strip().lstrip('،.؛ ').rstrip(':').strip()
            return sig, carrier, None
    return None, None, 'no signal'

package com.tvguide.app.util

/**
 * Recognises titles that do not name a programme, whatever source they come from.
 *
 * The schedule pipeline applies the same rules (collectors/titles.py); tests/title_cases.json
 * is checked against both, so change them together.
 */
object TitleRules {
    private val UNNAMED = Regex(
        listOf(
            "(?:ال)?(?:حلقه|جزء|موسم)(?: ?(?:رقم )?(?:[0-9]+|ال(?:اولي|اول|ثانيه|ثاني|ثالثه|ثالث|رابعه|رابع|خامسه|خامس|سادسه|سادس|سابعه|سابع|ثامنه|ثامن|تاسعه|تاسع|عاشره|عاشر|اخيره|اخير)))?(?: ?[:،,-]? ?(?:ال)?(?:حلقه|جزء|موسم) ?(?:رقم )?(?:[0-9]+|ال(?:اولي|اول|ثانيه|ثاني|ثالثه|ثالث|رابعه|رابع|خامسه|خامس|سادسه|سادس|سابعه|سابع|ثامنه|ثامن|تاسعه|تاسع|عاشره|عاشر|اخيره|اخير)))?",
            "(?:season ?[0-9]+,? ?)?(?:episode|ep[.]?|part|season) ?[0-9]+",
            "(?:ال)?(?:فيلم|فلم|افلام|برنامج|برامج|مسلسل|مسلسلات|فقره|فتره|سهره|عرض|مسرحيه)(?: (?:ال)?(?:عربي|عربيه|اجنبي|اجنبيه|هندي|هنديه|تركي|تركيه|وثائقي|وثائقيه|تسجيلي|تسجيليه|كوميدي|كوميديه|فكاهي|قصير|قصيره|دراما|درامي|عادي|ديني|دينيه|غنائي|غنائيه|رياضي|رياضيه|تلفزيوني|تليفزيوني|متنوع|متنوعه|منوعات|كرتون|اطفال|جديد|جديده))?",
            "(?:عربي|عربيه|اجنبي|اجنبيه|هندي|هنديه|تركي|تركيه|وثائقي|وثائقيه|تسجيلي|تسجيليه|كوميدي|كوميديه|فكاهي|قصير|قصيره|دراما|درامي|عادي|ديني|دينيه|غنائي|غنائيه|رياضي|رياضيه|تلفزيوني|تليفزيوني|متنوع|متنوعه|منوعات|كرتون|اطفال)",
            "(?:arabic |foreign )?(?:movie|film|programme|program|documentary)",
            "tba|tbc|to be (?:announced|confirmed)|untitled|unknown|no information(?: available)?",
            "(?:سيعلن|يعلن|سيتم الاعلان|يحدد)(?: عنه)? لاحقا|غير معروف|بدون (?:عنوان|اسم)",
        ).joinToString("|", "^(?:", ")$")
    )
    private val MARKS = Regex("[\\u064b-\\u0652\\u0640]")
    private val BRACKETS = Regex("\\[[^\\]]*\\]")
    private val SPACES = Regex("\\s+")

    /** True for a kind of programme or an episode number on its own: "فيلم عربي", "الحلقة 23". */
    fun isUnnamed(title: String?): Boolean {
        val t = (title ?: "").lowercase()
            .replace(MARKS, "")
            .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
            .replace('ة', 'ه').replace('ى', 'ي')
            .replace(BRACKETS, " ").replace(SPACES, " ").trim()
        return t.isEmpty() || UNNAMED.matches(t)
    }
}

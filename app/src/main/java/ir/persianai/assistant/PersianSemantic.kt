package ir.persianai.assistant

/** Explainable local semantic matching: intent and a unique concept are both required. */
internal object PersianSemantic {
    internal data class Result(val id: String, val response: String, val method: String)
    private val concepts = mapOf(
        "geo.tehran" to listOf("تهران","پایتخت ایران"), "geo.caspian" to listOf("دریای خزر","خزر"),
        "science.sky" to listOf("آسمان"), "science.boil" to listOf("جوش آب","جوشیدن آب","جوشش آب"),
        "science.freeze" to listOf("انجماد آب","یخ زدن آب"), "science.photosynthesis" to listOf("فتوسنتز","غذاسازی گیاهان"),
        "science.gravity" to listOf("گرانش","جاذبه"), "math.prime" to listOf("عدد اول"),
        "math.perimeter" to listOf("محیط مستطیل"), "math.area" to listOf("مساحت مستطیل"),
        "math.percent" to listOf("درصد"), "language.noun" to listOf("اسم"), "language.verb" to listOf("فعل"),
        "language.synonym" to listOf("مترادف","هم معنی"), "history.nowruz" to listOf("نوروز"),
        "calendar.year" to listOf("سال کبیسه"), "tech.cpu" to listOf("پردازنده","سی پی یو","cpu"),
        "tech.ram" to listOf("حافظه رم","ram"), "tech.offline" to listOf("آفلاین","offline"),
        "logic.evidence" to listOf("شواهد","مدرک"), "logic.inference" to listOf("استنتاج")
    )
    private val prefixes = listOf("لطفا","لطفاً","میشه بگی","میشه لطفا","میشه لطفا بگی","میشه لطفاً بگی","میشه","میتونی","می تونی","برایم","برام","بگو","توضیح بده","می خواهم بدانم","میخوام بدونم","می خواهم بدونم","یه کم","کمی")
    private val intents = listOf("چیست","چیستش","یعنی چه","یعنی چی","چه معنی دارد","چه معنایی دارد","چه معنایی داره","چه مفهومی دارد","چه مفهومی داره","چی هست","چی میشه","چه دمایی دارد","چه دمایی داره","چند درجه است","چند درجه هست","چرا آبی است","علت آبی بودن","چگونه است","چطوریه","چجوریه","چه کاربردی دارد","چه کاربردی داره","کجاست","چی کار میکنه","چه کاری انجام میده","چه کار میکند","چه کار می کنه","را توضیح بده","رو توضیح بده","را بگو","رو بگو","را تعریف کن","رو تعریف کن","درباره","در مورد","تعریف")
    private val temporal = setOf("امروز","فردا","دیروز","الان","کنونی","فعلی","جدیدترین","آخرین","لحظه")
    private fun phrase(s: String, p: String): Boolean = " $p " in " $s "
    private fun tokens(s: String): List<String> = s.split(" ").filter { it.isNotBlank() }
    internal fun resolve(raw: String): Result? {
        val normalized = PersianKnowledge.normalize(raw)
        if (normalized.isEmpty() || tokens(normalized).any { it in temporal || it.any(Char::isDigit) }) return null
        PersianKnowledge.find(normalized)?.let { return Result(it.id,it.response,"exact") }
        var q = normalized
        repeat(2) {
            val p = prefixes.sortedByDescending { it.length }.firstOrNull { q.startsWith("$it ") }
            if (p != null) q = q.removePrefix("$p ")
        }
        val candidates = PersianKnowledge.entries.mapNotNull { entry ->
            val names = concepts[entry.id] ?: return@mapNotNull null
            val matched = names.map(PersianKnowledge::normalize).filter { phrase(q,it) }.maxByOrNull { it.length }
                ?: return@mapNotNull null
            val remaining = q.replace(matched," ").replace(Regex("\\s+")," ").trim()
            val valid = intents.any { phrase(remaining,it) }
            val residual = intents.fold(remaining) { acc, intent -> acc.replace(Regex("(^| )"+Regex.escape(intent)+"(?= |$)")," ") }
                .split(" ").filter { it.isNotBlank() && it !in setOf("را","رو","در","به","از","یک","آن","این","میشه","لطفا","لطفاً","بگو","توضیح","بده") }
            if (valid && residual.isEmpty()) entry else null
        }
        val selected = candidates.distinctBy { it.id }.singleOrNull() ?: return null
        return Result(selected.id,selected.response,"semantic")
    }
}

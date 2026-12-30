package ir.persianai.assistant

/**
 * Conservative clarification layer. Never turns a fuzzy match into a factual answer.
 * A single spelling error can produce a question, not an assertion.
 */
internal object EhsanClarification {
    private val unsafe = setOf("نه", "نیست", "نیستند", "نبود", "نباشد", "نمی", "هرگز", "امروز", "فردا", "دیروز", "اکنون", "امسال", "جدید", "آیا", "جز", "بدون", "بجز", "مگر", "بهترین", "بزرگترین", "کوچکترین")
    internal fun suggestions(raw: String): List<PersianKnowledge.Entry> {
        val q = PersianKnowledge.normalize(raw)
        if (q.length !in 4..100 || q.any { it.isDigit() }) return emptyList()
        val words = q.split(" ")
        if (words.any { it in unsafe || it.startsWith("نمی") || it.startsWith("غیر") }) return emptyList()
        val matches = PersianKnowledge.entries.mapNotNull { entry ->
            val aliases = entry.aliases.filter { alias ->
                val a = alias.split(" ")
                if (a.size != words.size || alias == q) return@filter false
                val diffs = a.zip(words).filter { (x,y) -> x != y }
                diffs.size == 1 && diffs.all { (x,y) -> x.length >= 4 && y.length >= 4 && distanceOne(x,y) }
            }
            if (aliases.isEmpty()) null else entry
        }.distinctBy { it.id }
        return if (matches.size == 1) matches else emptyList()
    }
    private fun distanceOne(a: String, b: String): Boolean {
        if (kotlin.math.abs(a.length-b.length) > 1 || a == b) return false
        if (a.length == b.length) return a.indices.count { a[it] != b[it] } == 1
        val short = if (a.length < b.length) a else b
        val long = if (a.length < b.length) b else a
        var i=0
        var j=0
        var edits=0
        while (i<short.length && j<long.length) {
            if (short[i]==long[j]) { i++; j++ } else { edits++; j++ }
            if (edits>1) return false
        }
        return true
    }
}

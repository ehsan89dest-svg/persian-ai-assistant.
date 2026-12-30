package ir.persianai.assistant

/** Small deterministic reasoning module; does not execute device actions. */
internal object EhsanReasoning {
    private val relations = listOf(
        Triple("ساعت", "دقیقه", 60L), Triple("دقیقه", "ثانیه", 60L),
        Triple("کیلومتر", "متر", 1000L), Triple("کیلوگرم", "گرم", 1000L),
        Triple("متر", "سانتی متر", 100L), Triple("لیتر", "میلی لیتر", 1000L)
    )
    fun answer(raw: String): String? {
        val s = PersianKnowledge.normalize(raw).replace("سانتی‌متر","سانتی متر").replace("میلی‌لیتر","میلی لیتر")
        val m = Regex("^(?:تبدیل کن |تبدیل )?(\\d{1,9}) (ساعت|دقیقه|کیلومتر|کیلوگرم|متر|لیتر) (?:به )?(دقیقه|ثانیه|متر|گرم|سانتی متر|میلی لیتر)(?: چقدر است| چند است)?$").matchEntire(s) ?: return null
        val n = m.groupValues[1].toLong()
        val a = m.groupValues[2]; val b = m.groupValues[3]
        val factor = relations.firstOrNull { it.first == a && it.second == b }?.third ?: return null
        return "$n $a برابر است با ${n * factor} $b."
    }
}
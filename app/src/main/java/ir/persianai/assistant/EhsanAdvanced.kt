package ir.persianai.assistant

import java.math.BigDecimal

/** Bounded, deterministic multi-step reasoning. Never performs external actions. */
internal object EhsanAdvanced {
    private val operators = mapOf("به علاوه" to "+", "جمع" to "+", "منهای" to "-", "تفریق" to "-", "ضربدر" to "*", "ضرب" to "*", "تقسیم بر" to "/", "تقسیم" to "/")
    fun answer(raw: String): String? {
        val text = PersianKnowledge.normalize(raw).map { c ->
            when(c) { in '۰'..'۹' -> ('0'.code+c.code-'۰'.code).toChar(); in '٠'..'٩' -> ('0'.code+c.code-'٠'.code).toChar(); else -> c }
        }.joinToString("")
        val m = Regex("^(?:اختلاف|جمع|حاصل)?\\s*(\\d{1,15}(?:\\.\\d+)?)\\s*(به علاوه|منهای|ضربدر|تقسیم بر|جمع|تفریق|ضرب|تقسیم)\\s*(\\d{1,15}(?:\\.\\d+)?)(?:\\s*چقدر است)?$").matchEntire(text) ?: return null
        val a = BigDecimal(m.groupValues[1]); val b = BigDecimal(m.groupValues[3])
        val op = operators[m.groupValues[2]] ?: return null
        if(op == "/" && b.compareTo(BigDecimal.ZERO)==0) return "تقسیم بر صفر تعریف نشده است."
        val result = when(op) { "+" -> a.add(b); "-" -> a.subtract(b); "*" -> a.multiply(b); "/" -> a.divide(b, 12, java.math.RoundingMode.HALF_UP); else -> return null }
        return "نتیجه: ${result.stripTrailingZeros().toPlainString()}"
    }
}
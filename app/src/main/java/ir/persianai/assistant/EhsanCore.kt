package ir.persianai.assistant

import java.math.BigDecimal
import java.math.MathContext

/** Deterministic local layer. It never executes phone actions or evaluates arbitrary code. */
object EhsanCore {
    private val knowledge = mapOf(
        "احسان" to "احسان هستهٔ محلی دستیار فارسی است؛ فرمان‌های گوشی جدا از پاسخ‌های دانشی پردازش می‌شوند.",
        "اینترنت" to "فرمان‌های محلی و محاسبات به اینترنت نیاز ندارند؛ جست‌وجوی گوگل نیازمند اتصال است.",
        "خاموش کردن گوشی" to "اندروید معمولاً اجازه خاموش‌کردن مستقیم به برنامه عادی نمی‌دهد؛ می‌توان منوی پاور را باز کرد."
    )
    private val greetings = setOf("سلام", "سلام احسان", "صبح بخیر", "عصر بخیر")
    fun answer(raw: String): String? {
        val text = raw.trim().replace('ي','ی').replace('ك','ک').replace('‌',' ').replace(Regex("\\s+"), " ")
        if (text in greetings) return "سلام! من احسان هستم. چه کاری انجام بدهم؟"
        if (text in setOf("تو کیستی", "تو کی هستی", "نام تو چیست")) return knowledge.getValue("احسان")
        if (text in setOf("آفلاین هستی", "آیا اینترنت لازم داری")) return knowledge.getValue("اینترنت")
        if (text in setOf("آیا می توانی گوشی را خاموش کنی", "می توانی گوشی را خاموش کنی")) return knowledge.getValue("خاموش کردن گوشی")
        if (text in setOf("قابلیت ها", "قابلیت‌ها", "چه کارهایی بلدی")) {
            return "من احسان هستم. می‌توانم فرمان‌های پشتیبانی‌شدهٔ گوشی را اجرا کنم، محاسبات پایه را دقیق انجام دهم و با مدل محلی به پرسش‌ها پاسخ بدهم. پیام‌ها برای تأیید تو آماده می‌شوند؛ خاموش‌کردن مستقیم گوشی در اختیار برنامه نیست."
        }
        val explicit = Regex("^(?:حساب کن|محاسبه کن|حاصل)\\s*[:：]?\\s*(.+)$").matchEntire(text)
        val candidate = explicit?.groupValues?.get(1) ?: text
        val normalized = candidate.map { ch ->
            when (ch) {
                in '۰'..'۹' -> ('0'.code + ch.code - '۰'.code).toChar()
                in '٠'..'٩' -> ('0'.code + ch.code - '٠'.code).toChar()
                '×','ض' -> '*'
                '÷' -> '/'
                '−' -> '-'
                '٫' -> '.'
                else -> ch
            }
        }.joinToString("").replace(Regex("\\s+"), "")
        if (!normalized.matches(Regex("[0-9+*/().%-]{1,120}")) || normalized.none { it in "+*/%" || it == '-' }) return null
        return try {
            val result = Parser(normalized).parse().stripTrailingZeros().toPlainString()
            "نتیجهٔ محاسبه: $result"
        } catch (_: ArithmeticException) {
            "محاسبه ممکن نیست؛ تقسیم بر صفر تعریف نشده است."
        } catch (_: IllegalArgumentException) {
            "عبارت ریاضی معتبر نیست. از عدد و عملگرهای +، −، ×، ÷ استفاده کن."
        }
    }

    private class Parser(private val s: String) {
        private var i = 0
        private val mc = MathContext.DECIMAL128
        fun parse(): BigDecimal {
            val v = expression()
            require(i == s.length)
            return v
        }
        private fun take(c: Char): Boolean {
            if (i < s.length && s[i] == c) { i++; return true }
            return false
        }
        private fun expression(): BigDecimal {
            var v = term()
            while (true) v = when {
                take('+') -> v.add(term(), mc)
                take('-') -> v.subtract(term(), mc)
                else -> return v
            }
        }
        private fun term(): BigDecimal {
            var v = atom()
            while (true) v = when {
                take('*') -> v.multiply(atom(), mc)
                take('/') -> v.divide(atom(), mc)
                take('%') -> v.remainder(atom(), mc)
                else -> return v
            }
        }
        private fun atom(): BigDecimal {
            if (take('-')) return atom().negate(mc)
            if (take('+')) return atom()
            if (take('(')) {
                val v = expression()
                require(take(')'))
                return v
            }
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            require(i > start)
            return s.substring(start, i).toBigDecimalOrNull() ?: throw IllegalArgumentException()
        }
    }
}

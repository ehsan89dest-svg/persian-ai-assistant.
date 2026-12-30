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
        var text = PersianKnowledge.normalize(raw)
        EhsanAdvanced.answer(raw)?.let { return it }
        EhsanReasoning.answer(raw)?.let { return it }
        if (text in greetings) return "سلام! من احسان هستم. چه کاری انجام بدهم؟"
        if (text in setOf("تو کیستی", "تو کی هستی", "نام تو چیست", "اسمت چیست")) return knowledge.getValue("احسان")
        if (text in setOf("آفلاین هستی", "آیا اینترنت لازم داری", "بدون اینترنت کار می کنی")) return knowledge.getValue("اینترنت")
        if (text in setOf("آیا می توانی گوشی را خاموش کنی", "می توانی گوشی را خاموش کنی")) return knowledge.getValue("خاموش کردن گوشی")
        if (text in setOf("قابلیت ها", "قابلیت‌های تو", "قابلیت‌ها", "چه کارهایی بلدی")) {
            return "من احسان هستم. فرمان‌های پشتیبانی‌شدهٔ گوشی، تماس و پیامِ نیازمند تأیید، زنگ و تایمر، کنترل چراغ‌قوه و صدا، جست‌وجوی وب، محاسبات و بانک دانش فارسی را پوشش می‌دهم. اگر فرمانی به مجوز یا تأیید اندروید نیاز داشته باشد، آن را جداگانه اعلام می‌کنم."
        }

        // Accept common spoken Persian operators and small number words.
        text = text.replace("به علاوه", "+").replace("بعلاوه", "+")
            .replace("منهای", "-").replace("ضربدر", "*")
            .replace("تقسیم بر", "/").replace("تقسیم‌بر", "/")
        val numberWords = mapOf(
            "صفر" to "0", "یک" to "1", "دو" to "2", "سه" to "3",
            "چهار" to "4", "پنج" to "5", "شش" to "6", "شیش" to "6",
            "هفت" to "7", "هشت" to "8", "نه" to "9", "ده" to "10"
        )
        for ((word, digit) in numberWords) {
            text = text.replace(Regex("(^| )" + Regex.escape(word) + "(?= |$)")) { m ->
                m.groupValues[1] + digit
            }
        }
        val digitText = text.map { ch ->
            when (ch) {
                in '۰'..'۹' -> ('0'.code + ch.code - '۰'.code).toChar()
                in '٠'..'٩' -> ('0'.code + ch.code - '٠'.code).toChar()
                '٫' -> '.'
                else -> ch
            }
        }.joinToString("")

        val percent = Regex("""^([+-]?\d+(?:\.\d+)?) درصد از ([+-]?\d+(?:\.\d+)?)$""")
            .matchEntire(digitText.trim())
        if (percent != null) {
            return try {
                val part = BigDecimal(percent.groupValues[1])
                val whole = BigDecimal(percent.groupValues[2])
                "نتیجه: " + part.multiply(whole).divide(BigDecimal("100"), MathContext.DECIMAL128)
                    .stripTrailingZeros().toPlainString()
            } catch (_: Exception) {
                "عبارت درصدی معتبر نیست."
            }
        }

        val explicit = Regex("^(?:حساب کن|محاسبه کن|حاصل)\\s*[:：]?\\s*(.+)$").matchEntire(digitText.trim())
        var candidate = explicit?.groupValues?.get(1) ?: digitText
        candidate = candidate.replace(Regex("\\s+"), "")
        val normalized = candidate.replace('×', '*').replace('÷', '/').replace('−', '-')
            .replace('ض', '*')
        if (!normalized.matches(Regex("[0-9+*/().%-]{1,120}")) ||
            normalized.none { it in "+*/%" || it == '-' }) return null
        return try {
            val result = Parser(normalized).parse().stripTrailingZeros().toPlainString()
            "نتیجهٔ محاسبه: $result"
        } catch (_: ArithmeticException) {
            "محاسبه ممکن نیست؛ تقسیم بر صفر تعریف نشده است."
        } catch (_: IllegalArgumentException) {
            "عبارت ریاضی معتبر نیست. از عدد و عملگرهای +، −، ×، ÷ استفاده کن."
        }
    }

    /** No external model or app is called for unsupported knowledge. */
    fun respond(raw: String): String {
        if (raw.isBlank()) return "لطفاً پرسش یا فرمانت را بنویس."
        answer(raw)?.let { return it }
        val text = PersianKnowledge.normalize(raw)
        PersianSemantic.resolve(text)?.let { return it.response }
        val rules = listOf(
            setOf("سلام خوبی", "سلام چطوری", "درود", "شب بخیر") to "سلام! من احسان هستم. چه کاری انجام بدهم؟",
            setOf("ممنون", "مرسی", "خیلی ممنون") to "خواهش می‌کنم.",
            setOf("خوبی", "چطوری", "حالت چطوره") to "آماده‌ام کمکت کنم.",
            setOf("اسمت چیه", "تو چی هستی", "احسان چیست") to "من احسان، هستهٔ اختصاصی دستیار فارسی هستم؛ بدون مدل زبانی خارجی پاسخ‌های پشتیبانی‌شده را تولید می‌کنم.",
            setOf("چگونه کار می کنی", "چطور کار می کنی") to "ابتدا فرمان گوشی تشخیص داده می‌شود؛ سپس احسان محاسبه و قواعد دانشی محلی را بررسی می‌کند. اگر پاسخ معتبر نداشته باشم، حدس نمی‌زنم.",
            setOf("فردا هوا چطور است", "هوا چطور است", "هوا چگونه است") to "به دادهٔ زندهٔ هواشناسی دسترسی ندارم؛ نمی‌توانم دمای امروز یا فردا را تأیید کنم.",
            setOf("چرا آسمان آبی است") to "نور خورشید در جو پراکنده می‌شود؛ نور آبی بیشتر از نور قرمز پراکنده می‌شود و آسمان معمولاً آبی دیده می‌شود.",
            setOf("آب در چند درجه می جوشد", "نقطه جوش آب چند است") to "آب خالص در فشار استاندارد در حدود ۱۰۰ درجهٔ سلسیوس می‌جوشد؛ با تغییر فشار، دمای جوش تغییر می‌کند.",
            setOf("پایتخت ایران چیست", "پایتخت ایران کجاست") to "تهران پایتخت ایران است.",
            setOf("دو به علاوه دو چند می شود", "دو به علاوه دو چند است") to "۲ + ۲ = ۴.",
            setOf("می توانی فکر کنی", "آیا هوش مصنوعی هستی") to "احسان یک سامانهٔ محلی مبتنی بر قواعد، محاسبات و فرمان‌هاست؛ دانش و استدلال آن محدود است و یک مدل زبانی عمومی نیست."
        )
        rules.firstOrNull { text in it.first }?.let { return it.second }
        val suggestions = EhsanClarification.suggestions(raw)
        if (suggestions.size == 1) return "منظورت این است: «${suggestions.first().aliases.sortedWith(compareBy<String> { it.length }.thenBy { it }).first()}»؟ اگر بله، همان را بنویس تا پاسخ دقیق بدهم."
        return "این پرسش خارج از دانش فعلی احسان است و نمی‌خواهم پاسخ نادرست بسازم. می‌توانی پرسش را کوتاه‌تر کنی یا یکی از قابلیت‌های محلی و محاسبات را امتحان کنی."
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

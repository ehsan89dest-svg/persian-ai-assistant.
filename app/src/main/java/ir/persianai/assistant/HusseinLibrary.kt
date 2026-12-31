package ir.persianai.assistant

/**
 * Hussein: a small, offline-first Persian knowledge library.
 * Keep short answers and app how-to instructions here; never store private user data.
 */
object HusseinLibrary {
    private fun normalize(value: String): String = value.trim()
        .replace(Regex("[\\u064B-\\u065F\\u0670\\u0640]"), "")
        .replace("ي", "ی")
        .replace("ك", "ک")
        .replace("‌", " ")
        .replace(Regex("[؟?!،؛,.]+"), " ")
        .replace(Regex("\\s+"), " ")
        .lowercase()

    fun answer(raw: String): String? {
        val text = normalize(raw)
        if (text.isBlank()) return null

        // Short standalone acknowledgements only: never swallow a longer command.
        if (text in listOf("مرسی", "ممنون", "متشکرم", "تشکر", "سپاس", "سپاسگزارم")) {
            return "خواهش می‌کنم. کار دیگری داری؟"
        }

        return when {
            text in listOf("سلام", "سلام علی", "سلام خوبی", "سلام چطوری", "درود", "صبح بخیر", "عصر بخیر", "شب بخیر") ->
                "سلام! آماده‌ام کمکت کنم. می‌توانی سؤال بپرسی یا یک کار روی گوشی درخواست کنی."

            text in listOf("خوبی", "حالت چطوره", "چه خبر", "خوبی علی") ->
                "ممنون، آماده‌ام. تو بگو چه کاری انجام بدهم."

            text in listOf("خداحافظ", "فعلا", "خدانگهدار") ->
                "خدانگهدار! هر زمان دوباره برنامه را باز کنی، آمادهٔ کمک هستم."

            text.contains("تو کی هستی") || text.contains("اسمت چیه") ->
                "من علی هستم؛ بخش گفت‌وگو و تصمیم‌گیری دستیار. حسین دانش و راهنماها را فراهم می‌کند و احمد کارهای پشتیبانی‌شدهٔ گوشی را انجام می‌دهد."

            text.contains("چه کار") && (text.contains("میتونی") || text.contains("می توانی") || text.contains("میتوانی") || text.contains("می تونی") || text.contains("بلدی")) ->
                "می‌توانم برنامه‌های نصب‌شده را باز کنم، جست‌وجوی وب را شروع کنم، چراغ‌قوه و صدای رسانه را کنترل کنم، زنگ و تایمر بسازم و کارهای پشتیبانی‌شده را مرحله‌به‌مرحله نشان بدهم. بعضی کارها به مجوز اندروید نیاز دارند."

            text.contains("در گوگل") && (text.contains("چطور") || text.contains("چگونه") || text.contains("جستجو") || text.contains("سرچ")) ->
                "برای جست‌وجو در گوگل، عبارتت را به علی بگو؛ مثلاً «در گوگل درباره منظومه شمسی جست‌وجو کن». احمد برنامهٔ جست‌وجو یا مرورگر را باز می‌کند."

            text.contains("در بله") && (text.contains("پیام") || text.contains("چت")) && (text.contains("چطور") || text.contains("چگونه") || text.contains("راهنما")) ->
                "برای پیام در بله، گفت‌وگو را در برنامه باز کن و متن را بنویس. ارسال نهایی پیام باید در خود بله و با تأیید تو انجام شود. در این نسخه احمد هنوز دکمه‌های داخل بله را به‌صورت خودکار کنترل نمی‌کند."

            text.contains("اینستاگرام") && (text.contains("ویدئو") || text.contains("ویدیو")) && (text.contains("چطور") || text.contains("چگونه") || text.contains("راهنما")) ->
                "برای دیدن یک ویدئوی مشخص در اینستاگرام، ابتدا صفحهٔ مربوط را باز کن. انتخاب خودکار آیتم شماره‌دار به نسخهٔ برنامه و سرویس دسترس‌پذیریِ تأییدشده وابسته است؛ این قابلیت هنوز در این نسخه فعال نیست."

            text in listOf("همیشه گوش بده", "همیشه گوش کن", "همیشه آماده شنیدن باش", "همیشه گوش", "همیشه آماده شنیدن") ->
                "گوی علی در زمان بازبودن برنامه آمادهٔ دریافت فرمان با لمس است. شنیدن دائمی در پس‌زمینه به سرویس پیش‌زمینه، اعلان دائمی و محدودیت‌های حریم خصوصی اندروید وابسته است و در این نسخه فعال نیست."

            else -> null
        }
    }
}

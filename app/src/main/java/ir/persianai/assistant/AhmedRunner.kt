package ir.persianai.assistant

/**
 * Ahmad: executes only actions already supported by Android and AssistantEngine.
 * Progress callbacks feed the live activity panel.
 */
class AhmedRunner(private val deviceEngine: AssistantEngine) {
    fun execute(command: String, onStep: (String) -> Unit): String {
        onStep("احمد فرمان را دریافت کرد.")
        onStep("بررسی مقصد و مجوزهای لازم.")

        val result = try {
            deviceEngine.execute(command)
        } catch (_: SecurityException) {
            "برای اجرای این کار، مجوز لازم از اندروید داده نشده است."
        } catch (_: Exception) {
            "اجرای کار ممکن نشد؛ برنامه یا مجوز مربوط را بررسی کن."
        }

        val asksForFourthVideo =
            command.contains("اینستاگرام") &&
                (command.contains("چهارم") || command.contains("4")) &&
                (command.contains("ویدئو") || command.contains("ویدیو"))

        if (asksForFourthVideo && result.contains("باز شد")) {
            onStep("اینستاگرام باز شد؛ تشخیص و لمس خودکار ویدئوی چهارم هنوز در این نسخه فعال نیست.")
            return result + "\n\nدر این نسخه فقط برنامهٔ اینستاگرام باز می‌شود؛ انتخاب خودکار ویدئوی چهارم هنوز پیاده‌سازی نشده است."
        }

        onStep("نتیجهٔ اجرای فرمان دریافت شد.")
        return result
    }
}

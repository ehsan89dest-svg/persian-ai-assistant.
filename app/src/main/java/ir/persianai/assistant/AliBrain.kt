package ir.persianai.assistant

enum class AliRoute {
    QUICK_ANSWER,
    PHONE_ACTION,
    CHATGPT
}

data class AliDecision(
    val route: AliRoute,
    val explanation: String,
    val answer: String? = null
)

/**
 * Ali: analyze the request, choose the right library, then hand it to the executor.
 */
class AliBrain {
    fun analyze(request: String, deviceEngine: AssistantEngine): AliDecision {
        val clean = request.trim()
        val localAnswer = HusseinLibrary.answer(clean)
        if (localAnswer != null) {
            return AliDecision(
                route = AliRoute.QUICK_ANSWER,
                explanation = "حسین پاسخ کوتاه و راهنمای آفلاین را پیدا کرد.",
                answer = localAnswer
            )
        }

        if (deviceEngine.handlesLocally(clean)) {
            return AliDecision(
                route = AliRoute.PHONE_ACTION,
                explanation = "درخواست به فرمان‌های قابل اجرای گوشی مربوط است."
            )
        }

        return AliDecision(
            route = AliRoute.CHATGPT,
            explanation = "پرسش تحلیلی یا آزاد است؛ متن آن به برنامهٔ ChatGPT فرستاده می‌شود."
        )
    }
}

package ir.persianai.assistant

/**
 * Strict confirmation gate for sending a prepared message.
 * Generic words such as "بفرست" or "ارسال کن" are never sufficient.
 */
internal object MessageConfirmation {
    private fun normalize(value: String): String =
        value.trim()
            .replace('ي', 'ی')
            .replace('ك', 'ک')
            .replace('‌', ' ')
            .replace(Regex("[،,.!?؟!]+"), " ")
            .replace(Regex("\\s+"), " ")
            .lowercase()

    fun isSendConfirmation(value: String): Boolean = normalize(value) in setOf(
        "تأیید ارسال",
        "تایید ارسال",
        "ارسال را تأیید می کنم",
        "ارسال را تایید می کنم",
        "ارسال رو تأیید می کنم",
        "ارسال رو تایید می کنم",
        "بله تأیید می کنم",
        "بله تایید می کنم"
    )

    fun isCancellation(value: String): Boolean = normalize(value) in setOf(
        "لغو ارسال",
        "لغو پیام",
        "بیخیال",
        "بی خیال",
        "منصرف شدم"
    )
}

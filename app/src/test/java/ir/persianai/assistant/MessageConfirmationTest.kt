package ir.persianai.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageConfirmationTest {
    @Test
    fun explicitConfirmationIsAccepted() {
        assertTrue(MessageConfirmation.isSendConfirmation("تأیید ارسال"))
        assertTrue(MessageConfirmation.isSendConfirmation("بله، تأیید می‌کنم"))
    }

    @Test
    fun genericSendWordsAreNotConfirmation() {
        assertFalse(MessageConfirmation.isSendConfirmation("بفرست"))
        assertFalse(MessageConfirmation.isSendConfirmation("ارسال کن"))
        assertFalse(MessageConfirmation.isSendConfirmation("این پیام را بفرست"))
    }

    @Test
    fun cancellationIsRecognized() {
        assertTrue(MessageConfirmation.isCancellation("لغو ارسال"))
        assertFalse(MessageConfirmation.isCancellation("ارسال کن"))
    }
}

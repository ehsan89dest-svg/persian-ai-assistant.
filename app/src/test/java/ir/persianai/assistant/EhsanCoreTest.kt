package ir.persianai.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EhsanCoreTest {
    @Test fun ehsanOnlyAndUnknown() {
        assertTrue(EhsanCore.respond("اسمت چیه").contains("احسان"))
        assertTrue(EhsanCore.respond("فردا هوا چطور است").contains("دسترسی ندارم"))
        assertTrue(EhsanCore.respond("موضوع ناشناخته ۹۹").contains("خارج از دانش"))
        assertTrue(EhsanCore.respond("حاصل ۱۲×۳").contains("36"))
    }

    @Test
    fun parsesPersianDigitsAndMultiplication() {
        assertEquals("نتیجهٔ محاسبه: 36", EhsanCore.answer("حاصل ۱۲×۳"))
    }

    @Test
    fun supportsPrecedenceAndParentheses() {
        assertEquals("نتیجهٔ محاسبه: 14", EhsanCore.answer("حساب کن (۲+۳)×۴-۶"))
    }

    @Test fun parsesSpokenPersianArithmetic() {
        assertEquals("نتیجهٔ محاسبه: 4", EhsanCore.answer("دو به علاوه دو"))
    }

    @Test fun calculatesPercentOfNumber() {
        assertEquals("نتیجه: 20", EhsanCore.answer("۲۵ درصد از ۸۰"))
    }

    @Test
    fun reportsDivisionByZero() {
        assertEquals("محاسبه ممکن نیست؛ تقسیم بر صفر تعریف نشده است.", EhsanCore.answer("حاصل ۸÷۰"))
    }

    @Test
    fun answersGreetingAndIdentityOffline() {
        assertTrue(EhsanCore.answer("سلام")!!.contains("سلام"))
        assertTrue(EhsanCore.answer("تو کی هستی")!!.contains("احسان"))
    }

    @Test
    fun unknownLiveQuestionIsNotInvented() {
        assertNull(EhsanCore.answer("فردا هوا چطور است"))
    }
}

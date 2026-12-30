package ir.persianai.assistant

import org.junit.Assert.*
import org.junit.Test

class EhsanClarificationTest {
    @Test fun typoOnlyAsks() {
        val s = EhsanClarification.suggestions("فتوسنتز چست")
        assertEquals("science.photosynthesis", s.single().id)
        assertTrue(EhsanCore.respond("فتوسنتز چست").contains("منظورت"))
    }
    @Test fun noGuessForNegationOrLiveData() {
        assertTrue(EhsanClarification.suggestions("فتوسنتز نیست").isEmpty())
        assertTrue(EhsanClarification.suggestions("فتوسنتز امروز").isEmpty())
        assertTrue(EhsanClarification.suggestions("پایتخت ایران 2").isEmpty())
        assertTrue(EhsanClarification.suggestions("پایتخت ایران چیست").isEmpty())
    }
    @Test fun rejectsUnrelatedText() {
        assertTrue(EhsanClarification.suggestions("چیزی کاملا ناشناخته").isEmpty())
    }
}

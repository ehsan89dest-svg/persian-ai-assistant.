package ir.persianai.assistant

import org.junit.Assert.*
import org.junit.Test

class PersianKnowledgeTest {
    @Test fun uniqueIdsAndAliases() {
        assertEquals(PersianKnowledge.entries.size, PersianKnowledge.entries.map { it.id }.toSet().size)
        val aliases = PersianKnowledge.entries.flatMap { it.aliases }
        assertEquals(aliases.size, aliases.toSet().size)
    }
    @Test fun arabicPersianNormalization() {
        assertEquals("math.prime", PersianKnowledge.find("عدد اول چیست؟")?.id)
        assertEquals("science.boil", PersianKnowledge.find("نقطه‌جوش آب")?.id)
    }
    @Test fun unknownDoesNotGuess() {
        assertNull(PersianKnowledge.find("هوا فردا چطور است"))
        assertNull(PersianKnowledge.find("عدد اول ۹۹۹۹ چیست"))
    }
    @Test fun expandedBranchesContainSchoolScienceLanguageAndTechnology() {
        assertTrue(PersianKnowledge.entries.size >= 70)
        assertEquals("math.pythagoras", PersianKnowledge.find("قضیه فیثاغورس چیست")?.id)
        assertEquals("tech.ai", PersianKnowledge.find("هوش مصنوعی چیست")?.id)
        assertEquals("science.atom", PersianKnowledge.find("اتم چیست")?.id)
    }
    @Test fun topicSearch() {
        assertTrue(PersianKnowledge.search("فرمول مساحت مستطیل").any { it.id == "math.area" })
    }
}

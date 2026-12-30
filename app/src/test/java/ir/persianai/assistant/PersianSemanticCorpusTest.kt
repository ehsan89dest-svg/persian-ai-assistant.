package ir.persianai.assistant

import org.junit.Assert.*
import org.junit.Test

/** Hand-authored evaluation corpus; IDs are expected independently of matcher scores. */
class PersianSemanticCorpusTest {
    private val positive = listOf(
        "میشه بگی پایتخت ایران چی هست" to "geo.tehran",
        "لطفا پایتخت ایران رو بگو" to "geo.tehran",
        "برام درباره دریای خزر توضیح بده" to "geo.caspian",
        "دریای خزر کجاست" to "geo.caspian",
        "علت آبی بودن آسمان" to "science.sky",
        "چرا آسمان آبی است" to "science.sky",
        "بگو جوش آب چه دمایی داره" to "science.boil",
        "جوشیدن آب چند درجه است" to "science.boil",
        "یخ زدن آب چند درجه هست" to "science.freeze",
        "انجماد آب رو توضیح بده" to "science.freeze",
        "برام درباره فتوسنتز توضیح بده" to "science.photosynthesis",
        "فتوسنتز چه معنایی داره" to "science.photosynthesis",
        "جاذبه یعنی چی" to "science.gravity",
        "گرانش چی هست" to "science.gravity",
        "عدد اول را تعریف کن" to "math.prime",
        "عدد اول یعنی چی" to "math.prime",
        "محیط مستطیل رو توضیح بده" to "math.perimeter",
        "مساحت مستطیل را بگو" to "math.area",
        "درصد چه مفهومی داره" to "math.percent",
        "درصد یعنی چی" to "math.percent",
        "اسم یعنی چی" to "language.noun",
        "فعل چه معنایی دارد" to "language.verb",
        "مترادف را تعریف کن" to "language.synonym",
        "هم معنی یعنی چی" to "language.synonym",
        "نوروز چه مفهومی داره" to "history.nowruz",
        "نوروز رو توضیح بده" to "history.nowruz",
        "سال کبیسه یعنی چی" to "calendar.year",
        "سال کبیسه چیست" to "calendar.year",
        "سی پی یو چی هست" to "tech.cpu",
        "cpu چه کاری انجام میده" to "tech.cpu",
        "ram چه کاربردی داره" to "tech.ram",
        "حافظه رم رو توضیح بده" to "tech.ram",
        "آفلاین یعنی چی" to "tech.offline",
        "offline چه معنایی داره" to "tech.offline",
        "شواهد را تعریف کن" to "logic.evidence",
        "استنتاج یعنی چی" to "logic.inference",
        "اتم یعنی چی" to "science.atom",
        "مولکول چیست" to "science.molecule",
        "عنصر شیمیایی چیست" to "science.element",
        "نیرو چه اثری دارد" to "science.force",
        "انرژی یعنی چه" to "science.energy",
        "جریان الکتریکی چیست" to "science.electricity",
        "صوت چیست" to "science.sound",
        "چرخه آب چیست" to "science.watercycle",
        "تبخیر یعنی چی" to "science.evaporation",
        "میعان چیست" to "science.condensation",
        "سلول چیست" to "science.cell",
        "دی ان ای چیست" to "science.dna",
        "کسر چیست" to "math.fraction",
        "میانگین حسابی چیست" to "math.mean",
        "قضیه فیثاغورس چیست" to "math.pythagoras",
        "مساحت دایره چیست" to "math.circle",
        "حجم مکعب یعنی چه" to "math.cube",
        "صفت چیست" to "language.adjective",
        "ضمیر چیست" to "language.pronoun",
        "متضاد چیست" to "language.antonym",
        "تشبیه چیست" to "language.simile",
        "سیستم عامل چیست" to "tech.os",
        "مرورگر اینترنت چیست" to "tech.browser",
        "الگوریتم چیست" to "tech.algorithm",
        "رمزنگاری چیست" to "tech.encryption",
        "هوش مصنوعی چیست" to "tech.ai",
        "سیستم دودویی چیست" to "tech.binary"
    )
    private val negative = listOf(
        "هوا فردا چطور است","دمای جوش آب در تهران امروز چند است",
        "آیا ۳ عدد اول است","عدد اول بعد از ۹۹۹ چیست","مساحت مستطیل با طول ۳ و عرض ۴",
        "محیط مستطیل با ضلع ۵","درصد ۲۵ از ۸۰","نوروز امسال چه روزی است",
        "سال کبیسه بعدی کی است","رم گوشی من چند است","پردازنده گوشی من چیست",
        "آسمان امروز چه رنگی است","فتوسنتز در این گیاه چقدر است","جاذبه ماه چقدر است",
        "اسم علی چیست","فعل جمله چیست","مترادف شادی چیست","تهران تا خزر چند کیلومتر است",
        "مقایسه رم و پردازنده","سلام","موضوع ناشناخته","آخرین اخبار تهران","",
        "امروز دمای آب چند است",
        "مساحت دایره با شعاع ۳ چقدر است",
        "عدد اول بعد از ۹۹۹ چیست",
        "میزان انرژی این وسیله چقدر است",
        "چرا گوشی من خاموش شده",
        "آیا باتری گوشی من سالم است",
        "نام همه اقیانوس ها را بگو",
        "آب و هوا در برلین امروز",
        "چند سلول در بدن من وجود دارد"
    )
    @Test fun corpusHasIndependentPositiveAndNegativeCases() {
        assertTrue(positive.size >= 30)
        assertTrue(negative.size >= 20)
        assertEquals(positive.size,positive.map { it.first }.toSet().size)
        assertTrue(positive.map { it.second }.toSet().all { id -> PersianKnowledge.entries.any { it.id == id } })
    }
    @Test fun recallAndSafety() {
        val misses = positive.filter { (q,id) -> PersianSemantic.resolve(q)?.id != id }
        val falseAnswers = negative.filter { PersianSemantic.resolve(it) != null }
        assertTrue("Positive failures: $misses", misses.isEmpty())
        assertTrue("Unsafe answers: $falseAnswers", falseAnswers.isEmpty())
    }
    @Test fun exactAndSemanticAreExplainable() {
        assertEquals("exact",PersianSemantic.resolve("فتوسنتز چیست")?.method)
        assertEquals("semantic",PersianSemantic.resolve("فتوسنتز چه معنایی داره")?.method)
    }
    @Test fun noAmbiguousKnowledgeAliases() {
        val all = PersianKnowledge.entries.flatMap { it.aliases }
        assertEquals(all.size,all.toSet().size)
    }
}

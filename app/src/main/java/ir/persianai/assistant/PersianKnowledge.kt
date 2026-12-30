package ir.persianai.assistant

import java.util.Locale

/** Curated offline facts; aliases are explicit, not probabilistic guesses. */
internal object PersianKnowledge {
    internal data class Entry(val id: String, val topic: String, val aliases: Set<String>, val response: String)
    internal fun normalize(s: String): String = s.lowercase(Locale.ROOT)
        .replace('ي','ی').replace('ك','ک').replace('‌',' ')
        .replace(Regex("[؟?!！،,.؛:]+"), " ").replace(Regex("\\s+"), " ").trim()
    private fun e(id: String, topic: String, aliases: String, response: String) =
        Entry(id, topic, aliases.split("|").map(::normalize).toSet(), response)
    internal val entries = listOf(
        e("geo.tehran","جغرافیا","پایتخت ایران|پایتخت ایران چیست|پایتخت ایران کجاست|مرکز ایران کجاست","تهران پایتخت ایران است."),
        e("geo.continents","جغرافیا","چند قاره داریم|تعداد قاره ها|تعداد قاره های جهان","در تقسیم‌بندی رایج، زمین هفت قاره دارد."),
        e("geo.caspian","جغرافیا","دریای خزر کجاست|خزر کجاست|بزرگترین دریاچه جهان","دریای خزر در شمال ایران قرار دارد و بزرگ‌ترین پهنهٔ آبی محصور جهان است."),
        e("science.sky","علوم","چرا آسمان آبی است|علت آبی بودن آسمان|رنگ آسمان چرا آبی است","پراکندگی نور در جو باعث می‌شود نور آبی بیشتر از نور قرمز پراکنده شود."),
        e("science.boil","علوم","نقطه جوش آب|آب در چند درجه می جوشد|دمای جوش آب|آب چند درجه می جوشد","آب خالص در فشار استاندارد در حدود ۱۰۰ درجهٔ سلسیوس می‌جوشد؛ با تغییر فشار، دمای جوش تغییر می‌کند."),
        e("science.freeze","علوم","نقطه انجماد آب|آب چند درجه یخ می زند|دمای انجماد آب","آب خالص در فشار استاندارد حدود صفر درجهٔ سلسیوس منجمد می‌شود."),
        e("science.photosynthesis","زیست","فتوسنتز چیست|فتوسنتز یعنی چه|غذاسازی گیاهان چیست","فتوسنتز فرایندی است که گیاهان و برخی جانداران با نور، آب و کربن‌دی‌اکسید مواد قندی تولید می‌کنند."),
        e("science.gravity","علوم","گرانش چیست|جاذبه چیست|نیروی گرانش چیست","گرانش پدیده‌ای است که اجسام دارای جرم را به سوی یکدیگر جذب می‌کند."),
        e("math.prime","ریاضی","عدد اول چیست|اعداد اول یعنی چه|عدد اول یعنی چه","عدد اول طبیعی بزرگ‌تر از یک است و دقیقاً دو مقسوم‌علیه مثبت دارد: یک و خودش."),
        e("math.perimeter","ریاضی","محیط مستطیل|فرمول محیط مستطیل|محیط مستطیل چیست","محیط مستطیل برابر دو برابر مجموع طول و عرض است."),
        e("math.area","ریاضی","مساحت مستطیل|فرمول مساحت مستطیل|مساحت مستطیل چیست","مساحت مستطیل برابر طول ضربدر عرض است."),
        e("math.percent","ریاضی","درصد چیست|درصد یعنی چه|معنی درصد","درصد یعنی مقدار به ازای هر صد واحد؛ مثلاً ۲۵ درصد برابر یک‌چهارم است."),
        e("language.noun","فارسی","اسم چیست|اسم در فارسی چیست|اسم یعنی چه","اسم واژه‌ای است که برای نامیدن شخص، چیز، مکان یا مفهوم به کار می‌رود."),
        e("language.verb","فارسی","فعل چیست|فعل در فارسی چیست|فعل یعنی چه","فعل واژه‌ای است که انجام کار یا حالت را با زمان و شخص بیان می‌کند."),
        e("language.synonym","فارسی","مترادف چیست|هم معنی یعنی چه|هم معنی چیست","مترادف واژه‌ای است که معنای یکسان یا نزدیک به واژه‌ای دیگر دارد."),
        e("history.nowruz","فرهنگ","نوروز چیست|عید نوروز چیست|نوروز یعنی چه","نوروز جشن آغاز سال نو خورشیدی و یکی از آیین‌های کهن فرهنگی است."),
        e("calendar.year","تقویم","سال کبیسه چیست|سال کبیسه یعنی چه","سال کبیسه در تقویم هجری خورشیدی ۳۶۶ روز دارد؛ قواعد تقویم تعیین می‌کنند کدام سال کبیسه است."),
        e("tech.cpu","فناوری","پردازنده چیست|سی پی یو چیست|cpu چیست","پردازنده بخش اصلی اجرای دستورهای رایانه است و با حافظه و دیگر اجزا همکاری می‌کند."),
        e("tech.ram","فناوری","رم چیست|حافظه رم چیست|ram چیست","رم حافظهٔ کاری موقت دستگاه است که داده‌های مورد نیاز برنامه‌های فعال را نگه می‌دارد."),
        e("tech.offline","فناوری","آفلاین یعنی چه|آفلاین چیست|offline یعنی چه","آفلاین یعنی انجام کار بدون اتصال شبکه؛ همهٔ کارها لزوماً آفلاین نیستند."),
        e("logic.evidence","تفکر","مدرک چیست|شواهد چیست|شاهد یعنی چه","شواهد اطلاعاتی هستند که می‌توانند از یک ادعا پشتیبانی کنند؛ باید اعتبارشان بررسی شود."),
        e("logic.inference","تفکر","استنتاج چیست|استنتاج یعنی چه","استنتاج رسیدن به نتیجه بر پایهٔ مقدمات است؛ نتیجه به درستی مقدمات وابسته است.")
    )
    private val byAlias: Map<String,List<Entry>> = entries.flatMap { entry ->
        entry.aliases.map { it to entry }
    }.groupBy({it.first},{it.second})
    internal fun find(raw: String): Entry? {
        val key = normalize(raw)
        val candidates = byAlias[key].orEmpty().distinctBy { it.id }
        return candidates.singleOrNull()
    }
    internal fun search(raw: String): List<Entry> {
        val words = normalize(raw).split(" ").filter { it.length >= 2 }.toSet()
        if (words.isEmpty()) return emptyList()
        return entries.mapNotNull { entry ->
            val score = entry.aliases.maxOf { alias -> alias.split(" ").count { it in words } }
            if (score >= 2) entry to score else null
        }.sortedByDescending { it.second }.map { it.first }
    }
}

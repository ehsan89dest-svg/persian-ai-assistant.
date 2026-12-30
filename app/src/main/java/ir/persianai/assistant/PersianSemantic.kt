package ir.persianai.assistant

/** Explainable offline semantic matching. It answers only when one curated concept is unambiguous. */
internal object PersianSemantic {
    internal data class Result(val id: String, val response: String, val method: String)

    private val prefixes = listOf(
        "میشه لطفاً بگی", "میشه لطفا بگی", "میشه بگی", "لطفاً توضیح بده",
        "لطفا توضیح بده", "لطفاً بگو", "لطفا بگو", "میشه لطفا", "میشه لطفاً",
        "لطفا", "لطفاً", "میشه", "میتونی", "می تونی", "برام", "برای من",
        "بگو", "توضیح بده", "می خواهم بدانم", "میخوام بدونم", "می خواهم بدونم",
        "یه کم", "کمی"
    )
    private val intents = listOf(
        "چه معنایی داره", "چه معنایی دارد", "چه مفهومی داره", "چه مفهومی دارد",
        "چه کاربردی داره", "چه کاربردی دارد", "چه کاری انجام میده", "چه کاری انجام می دهد",
        "چه کار میکند", "چه کار می کنه", "چه دمایی داره", "چه دمایی دارد",
        "چند درجه است", "چند درجه هست", "چند است", "کدام است", "کدامند",
        "چیستش", "چیست", "چی هست", "چیه", "یعنی چه", "یعنی چی",
        "چرا", "چگونه است", "چگونه کار می کند", "چطور کار می کند", "چطور کار میکنه",
        "چطوری کار می کند", "چطوریه", "چجوریه", "کجاست", "کیست", "کیه",
        "چه کسی است", "را توضیح بده", "رو توضیح بده", "توضیح بده",
        "را بگو", "رو بگو", "را تعریف کن", "رو تعریف کن", "تعریف کن",
        "در مورد", "درباره"
    )
    private val aliasEndings = listOf(
        " چه معنایی دارد", " چه معنایی داره", " چه مفهومی دارد", " چه مفهومی داره",
        " چه کاربردی دارد", " چه کاربردی داره", " چگونه کار می کند", " چطور کار می کند",
        " چه کاری انجام می دهد", " چه کاری انجام میده", " چند درجه است", " چند درجه هست",
        " کدام است", " چیست", " یعنی چه", " یعنی چی", " کجاست", " چیستش"
    )
    private val temporal = setOf("امروز","فردا","دیروز","الان","کنونی","فعلی","جدیدترین","آخرین","لحظه","امشب")
    private val stopWords = setOf(
        "را","رو","در","به","از","یک","آن","این","میشه","لطفا","لطفاً","بگو",
        "توضیح","بده","درباره","مورد","من","برای","چی"
    )

    private fun phrase(s: String, p: String): Boolean = " $p " in " $s "
    private fun tokens(s: String): List<String> = s.split(" ").filter { it.isNotBlank() }

    private fun termsFromAlias(alias: String): Set<String> {
        val result = linkedSetOf(alias)
        for (ending in aliasEndings) {
            if (alias.endsWith(ending) && alias.length > ending.length) {
                result.add(alias.removeSuffix(ending).trim())
            }
        }
        return result.filter { it.isNotBlank() }.toSet()
    }

    internal fun resolve(raw: String): Result? {
        val normalized = PersianKnowledge.normalize(raw)
        if (normalized.isEmpty() || tokens(normalized).any { it in temporal || it.any(Char::isDigit) }) return null
        PersianKnowledge.find(normalized)?.let { return Result(it.id, it.response, "exact") }

        var query = normalized
        repeat(3) {
            val prefix = prefixes.sortedByDescending { it.length }
                .firstOrNull { query.startsWith("$it ") }
            if (prefix != null) query = query.removePrefix("$prefix ").trim()
        }

        val candidates = PersianKnowledge.entries.mapNotNull { entry ->
            val matched = entry.aliases
                .flatMap(::termsFromAlias)
                .filter { term -> phrase(query, term) || query == term }
                .maxByOrNull { it.length } ?: return@mapNotNull null

            val remaining = query.replace(matched, " ")
                .replace(Regex("\\s+"), " ").trim()
            val foundIntent = intents.any { phrase(remaining, it) }
            if (!foundIntent) return@mapNotNull null

            var residue = remaining
            for (intent in intents.sortedByDescending { it.length }) {
                residue = residue.replace(
                    Regex("(^| )" + Regex.escape(intent) + "(?= |$)"), " "
                )
            }
            val unknownWords = tokens(residue).filter { it !in stopWords }
            if (unknownWords.isEmpty()) entry else null
        }.distinctBy { it.id }

        val selected = candidates.singleOrNull() ?: return null
        return Result(selected.id, selected.response, "semantic")
    }
}

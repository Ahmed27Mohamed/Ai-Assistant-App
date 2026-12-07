

object MemoryExtractor {

    data class Extracted(
        val name: String? = null,
        val governorate: String? = null,
        val area: String? = null,
        val interests: List<String> = emptyList()
    )

    fun extract(text: String): Extracted {
        val t = text.trim()

        val name = run {
            val patterns = listOf(
                Regex("""\bانا\s+اسمي\s+([^\n،,.]{2,40})"""),
                Regex("""\bاسمي\s*[:：]?\s*([^\n،,.]{2,40})"""),
                Regex("""\b(أنا)\s+([^\n،,.]{2,25})""")
            )
            patterns.firstNotNullOfOrNull { it.find(t)?.groupValues?.lastOrNull() }
        }?.trim()

        val governorate = Regex("""\b(انا من|من)\s+([^\n،,.]{2,30})""")
            .find(t)?.groupValues?.getOrNull(2)?.trim()

        val area = Regex("""\b(ساكن في|في)\s+([^\n،,.]{2,40})""")
            .find(t)?.groupValues?.getOrNull(2)?.trim()

        val interests = Regex("""\bبحب\s+([^\n]{3,120})""")
            .find(t)?.groupValues?.getOrNull(1)
            ?.split("و", ",", "،")
            ?.map { it.trim() }
            ?.filter { it.length >= 2 }
            ?.distinct()
            ?: emptyList()

        return Extracted(name, governorate, area, interests)
    }
}
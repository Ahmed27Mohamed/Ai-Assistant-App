

class BrainResponder(
    private val dao: BrainDao
) {

    suspend fun generateReply(
        userText: String
    ): String {

        val cleanInput = userText.trim()

        if (cleanInput.isBlank()) {
            return "قولّي حاجة وأنا هحاول أساعدك 😊"
        }

        val allQuestions = dao.getAllUserMessages()

        if (allQuestions.isEmpty()) {
            return "لسه معنديش معرفة محفوظة. احفظ محادثات الأول 🧠"
        }

        var bestMessage: BrainMessageEntity? = null
        var bestScore = 0.0

        for (item in allQuestions) {

            val score = similarity(
                cleanInput,
                item.text
            )

            if (score > bestScore) {
                bestScore = score
                bestMessage = item
            }
        }

        // لو التشابه ضعيف
        if (bestMessage == null || bestScore < 0.25) {
            return randomFallback()
        }

        val nextReply = dao.getNextAiReply(
            brainId = bestMessage.brainId,
            timestamp = bestMessage.timestamp
        )

        return nextReply?.text ?: randomFallback()
    }

    private fun similarity(
        a: String,
        b: String
    ): Double {

        val text1 = normalize(a)
        val text2 = normalize(b)

        if (text1 == text2) return 1.0

        val words1 = text1.split(" ").filter { it.isNotBlank() }.toSet()
        val words2 = text2.split(" ").filter { it.isNotBlank() }.toSet()

        val common = words1.intersect(words2).size
        val total = max(words1.size, words2.size)

        val wordScore =
            if (total == 0) 0.0
            else common.toDouble() / total.toDouble()

        val charScore =
            levenshteinSimilarity(text1, text2)

        return (wordScore * 0.7) + (charScore * 0.3)
    }

    private fun normalize(
        text: String
    ): String {

        return text.lowercase()
            .replace("أ", "ا")
            .replace("إ", "ا")
            .replace("آ", "ا")
            .replace("ة", "ه")
            .replace("ى", "ي")
            .replace("ؤ", "و")
            .replace("ئ", "ي")
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun levenshteinSimilarity(
        a: String,
        b: String
    ): Double {

        val distance = levenshtein(a, b)
        val maxLen = max(a.length, b.length)

        if (maxLen == 0) return 1.0

        return 1.0 - (distance.toDouble() / maxLen.toDouble())
    }

    private fun levenshtein(
        lhs: String,
        rhs: String
    ): Int {

        val dp = Array(lhs.length + 1) {
            IntArray(rhs.length + 1)
        }

        for (i in 0..lhs.length) {
            dp[i][0] = i
        }

        for (j in 0..rhs.length) {
            dp[0][j] = j
        }

        for (i in 1..lhs.length) {
            for (j in 1..rhs.length) {

                val cost =
                    if (lhs[i - 1] == rhs[j - 1]) 0 else 1

                dp[i][j] = min(
                    min(
                        dp[i - 1][j] + 1,
                        dp[i][j - 1] + 1
                    ),
                    dp[i - 1][j - 1] + cost
                )
            }
        }

        return dp[lhs.length][rhs.length]
    }

    private fun randomFallback(): String {

        val replies = listOf(
            "مش متأكد أرد أقول إيه 😄",
            "قولّي بطريقة تانية يمكن أفهمك أكتر 👌",
            "لسه معرفتي الأوفلاين محدودة 🧠",
            "احفظ محادثات أكتر وأنا هبقى أذكى 😉",
            "محتاج بيانات أكتر عشان أساعدك"
        )

        return replies.random()
    }
}
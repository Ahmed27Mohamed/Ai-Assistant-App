interface AIEngine {
    suspend fun reply(text: String, history: List<ChatMessage2>): String
}
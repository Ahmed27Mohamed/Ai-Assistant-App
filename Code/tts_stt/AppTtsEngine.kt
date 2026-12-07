interface AppTtsEngine {
    fun speak(text: String, onDone: (() -> Unit)? = null)
    fun speakWithStyle(
        text: String,
        style: GoogleTTSManager.VoiceStyle,
        onDone: (() -> Unit)? = null
    )
    fun stop()
    fun isSpeaking(): Boolean
    fun applyDialect(dialect: GoogleTTSManager.VoiceDialect)
    fun applyGender(isFemale: Boolean)
    fun wasLastPlaybackFromCache(): Boolean
}
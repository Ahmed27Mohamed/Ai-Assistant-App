class GoogleTtsEngineAdapter(
    private val manager: GoogleTTSManager
) : AppTtsEngine {

    override fun speak(text: String, onDone: (() -> Unit)?) {
        manager.speak(text, onDone)
    }

    override fun speakWithStyle(
        text: String,
        style: GoogleTTSManager.VoiceStyle,
        onDone: (() -> Unit)?
    ) {
        manager.speakWithStyle(text, style, onDone)
    }

    override fun stop() {
        manager.stop()
    }

    override fun isSpeaking(): Boolean = manager.isSpeaking()

    override fun applyDialect(dialect: GoogleTTSManager.VoiceDialect) {
        val currentGender = manager.currentVoiceProfile.value.gender
        manager.setVoiceProfile(dialect, currentGender)
    }

    override fun applyGender(isFemale: Boolean) {
        manager.setVoice(isFemale)
    }

    override fun wasLastPlaybackFromCache(): Boolean {
        return false
    }
}
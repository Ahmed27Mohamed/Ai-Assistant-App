class TTSManager(context: Context) {

    private var tts: TextToSpeech? = null
    private val latch = CountDownLatch(1)

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {

                tts?.language = Locale("ar", "EG")

                // 🎯 اختيار أفضل صوت عربي متاح بدون الاعتماد على VOICE_QUALITY_HIGH
                val bestVoice = tts?.voices
                    ?.filter { v ->
                        v.locale.language == "ar" &&
                                !v.isNetworkConnectionRequired &&
                                !v.name.contains("network", true)
                    }
                    ?.maxByOrNull { v ->
                        // quality أعلى + latency أقل = أفضل صوت ممكن
                        v.quality * 10 - v.latency
                    }

                bestVoice?.let { tts?.voice = it }

                // 🎵 إعدادات أساسية طبيعية
                tts?.setSpeechRate(0.88f)
                tts?.setPitch(1.02f)
            }
            latch.countDown()
        }
    }

    suspend fun speak(text: String, onDone: (() -> Unit)? = null) {
        latch.await()

        val finalText = humanizeText(text)
        val chunks = splitText(finalText)

        withContext(Dispatchers.Main) {
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) { onDone?.invoke() }
                override fun onError(utteranceId: String?) { onDone?.invoke() }
            })

            chunks.forEachIndexed { index, chunk ->
                applyEmotion(chunk)

                tts?.speak(
                    chunk,
                    if (index == 0) TextToSpeech.QUEUE_FLUSH
                    else TextToSpeech.QUEUE_ADD,
                    Bundle().apply {
                        putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
                    },
                    UUID.randomUUID().toString()
                )
            }
        }
    }

    private fun applyEmotion(text: String) {
        when {
            text.contains("😂") || text.contains("هههه") || text.contains("😂") -> {
                tts?.setPitch(1.15f)
                tts?.setSpeechRate(0.95f)
            }
            text.contains("؟") || text.contains("?") -> {
                tts?.setPitch(1.08f)
                tts?.setSpeechRate(0.90f)
            }
            text.contains("حزين") || text.contains("زعلان") || text.contains("😔") -> {
                tts?.setPitch(0.90f)
                tts?.setSpeechRate(0.82f)
            }
            text.contains("مهم") || text.contains("ركز") -> {
                tts?.setPitch(1.0f)
                tts?.setSpeechRate(0.85f)
            }
            else -> {
                tts?.setPitch(1.02f)
                tts?.setSpeechRate(0.88f)
            }
        }
    }

    private fun splitText(text: String, maxLength: Int = 130): List<String> {
        val result = mutableListOf<String>()
        var buffer = ""

        text.split(" ").forEach { word ->
            if ((buffer + word).length > maxLength) {
                result.add(buffer.trim() + "…")
                buffer = word
            } else {
                buffer += " $word"
            }
        }

        if (buffer.isNotBlank()) result.add(buffer.trim())
        return result
    }

    private fun humanizeText(text: String): String {
        return text
            .replace("...", "…")
            .replace(".", "… ")
            .replace("؟", "؟… ")
            .replace("!", "!… ")
            .replace("،", "، ")
            .replace("\n", " ")
            .replace("AI", "إيه آي")
            .replace("GPT", "جي بي تي")
            .replace("CPU", "سي بي يو")
            .replace("RAM", "رام")
            .trim()
    }

    fun stop() {
        tts?.stop()
    }

    fun release() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
    }
}
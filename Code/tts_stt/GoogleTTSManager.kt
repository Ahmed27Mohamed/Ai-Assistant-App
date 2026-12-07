class GoogleTTSManager private constructor(private val appContext: Context) {

    // 🔴 حط رابط الـ Cloudflare Worker بتاعك هنا
    private val WORKER_BASE_URL = ""
    companion object {
        private const val TAG = "GoogleTTS"
        private const val CONNECT_TIMEOUT = 30L
        private const val READ_TIMEOUT = 30L

        @Volatile
        private var instance: GoogleTTSManager? = null

        fun getInstance(context: Context): GoogleTTSManager =
            instance ?: synchronized(this) {
                instance ?: GoogleTTSManager(context.applicationContext).also { instance = it }
            }
    }

    enum class VoiceGender { MALE, FEMALE }

    enum class VoiceDialect {
        ARABIC_GENERAL, EGYPTIAN, SAUDI, EMIRATI, GULF, ENGLISH_US
    }

    enum class VoiceStyle {
        NORMAL, SOFT, EXCITED, ANGRY_LIGHT, FUN_LIGHT
    }

    data class VoiceProfile(
        val voiceName: String,
        val languageCode: String,
        val gender: VoiceGender,
        val dialect: VoiceDialect
    )

    data class AudioStyleConfig(
        val speakingRate: Double,
        val pitch: Double,
        val volumeGainDb: Double
    )

    interface TTSListener {
        fun onStart()
        fun onDone()
        fun onError(message: String)
    }

    private var listener: TTSListener? = null
    fun setListener(listener: TTSListener) {
        this.listener = listener
    }

    private var temporaryOnDone: (() -> Unit)? = null

    private val client = OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT, TimeUnit.SECONDS)
        .build()

    private var mediaPlayer: MediaPlayer? = null
    private var currentFile: File? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var currentJob: Job? = null

    // ✅ التعديل هنا: التوجيه للـ Worker
    private fun endpointUrl(): String = "$WORKER_BASE_URL/tts"

    private val defaultProfile = VoiceProfile(
        voiceName = "ar-XA-Wavenet-B",
        languageCode = "ar-XA",
        gender = VoiceGender.MALE,
        dialect = VoiceDialect.ARABIC_GENERAL
    )

    private val _currentVoiceProfile = MutableStateFlow(defaultProfile)
    val currentVoiceProfile: StateFlow<VoiceProfile> = _currentVoiceProfile.asStateFlow()

    private val _currentStyle = MutableStateFlow(VoiceStyle.NORMAL)
    val currentStyle: StateFlow<VoiceStyle> = _currentStyle.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeakingFlow: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    fun isSpeaking(): Boolean = _isSpeaking.value

    fun setVoiceProfile(dialect: VoiceDialect, gender: VoiceGender) {
        val profile = resolveVoiceProfile(dialect, gender)
        _currentVoiceProfile.value = profile
        if (_isSpeaking.value) stop()
    }

    fun setVoiceStyle(style: VoiceStyle) {
        _currentStyle.value = style
    }

    fun setVoice(isFemale: Boolean) {
        val gender = if (isFemale) VoiceGender.FEMALE else VoiceGender.MALE
        val currentDialect = _currentVoiceProfile.value.dialect
        setVoiceProfile(currentDialect, gender)
    }

    private fun resolveVoiceProfile(dialect: VoiceDialect, gender: VoiceGender): VoiceProfile {
        return when (dialect) {
            VoiceDialect.ENGLISH_US -> {
                if (gender == VoiceGender.FEMALE) {
                    VoiceProfile("en-US-Wavenet-F", "en-US", gender, dialect)
                } else {
                    VoiceProfile("en-US-Wavenet-D", "en-US", gender, dialect)
                }
            }
            else -> {
                if (gender == VoiceGender.FEMALE) {
                    VoiceProfile("ar-XA-Wavenet-A", "ar-XA", gender, dialect)
                } else {
                    VoiceProfile("ar-XA-Wavenet-B", "ar-XA", gender, dialect)
                }
            }
        }
    }

    private fun getStyleConfig(style: VoiceStyle): AudioStyleConfig {
        return when (style) {
            VoiceStyle.NORMAL -> AudioStyleConfig(1.0, 0.0, 0.0)
            VoiceStyle.SOFT -> AudioStyleConfig(0.92, -1.0, -2.0)
            VoiceStyle.EXCITED -> AudioStyleConfig(1.08, 2.0, 1.5)
            VoiceStyle.ANGRY_LIGHT -> AudioStyleConfig(1.10, -0.5, 2.0)
            VoiceStyle.FUN_LIGHT -> AudioStyleConfig(1.05, 2.5, 0.5)
        }
    }

    fun speak(text: String, onDone: (() -> Unit)? = null) {
        temporaryOnDone = onDone
        speakInternal(text)
    }

    fun speak(text: String) {
        temporaryOnDone = null
        speakInternal(text)
    }

    fun speakWithStyle(text: String, style: VoiceStyle, onDone: (() -> Unit)? = null) {
        setVoiceStyle(style)
        speak(text, onDone)
    }

    private fun speakInternal(text: String) {
        if (text.isBlank()) {
            listener?.onError("النص فاضي")
            temporaryOnDone?.invoke()
            temporaryOnDone = null
            return
        }

        currentJob?.cancel()
        stop(raiseCallbacks = false)

        currentJob = scope.launch {
            try {
                withContext(Dispatchers.Main) { listener?.onStart() }
                val file = requestTTS(text)
                withContext(Dispatchers.Main) { startPlayer(file) }
            } catch (e: CancellationException) {
                withContext(Dispatchers.Main) {
                    listener?.onError("اتلغى")
                    temporaryOnDone?.invoke()
                    temporaryOnDone = null
                }
            } catch (e: Exception) {
                Log.e(TAG, "TTS error", e)
                withContext(Dispatchers.Main) {
                    listener?.onError(e.message ?: "حصل خطأ")
                    temporaryOnDone?.invoke()
                    temporaryOnDone = null
                }
            }
        }
    }

    fun stop() = stop(raiseCallbacks = true)

    private fun stop(raiseCallbacks: Boolean) {
        if (_isSpeaking.value) _isSpeaking.value = false

        try { mediaPlayer?.stop() } catch (_: Exception) {}
        try { mediaPlayer?.release() } catch (_: Exception) {}
        mediaPlayer = null

        currentFile?.let { runCatching { if (it.exists()) it.delete() } }
        currentFile = null

        currentJob?.cancel()
        currentJob = null

        if (raiseCallbacks) {
            listener?.onDone()
            temporaryOnDone?.invoke()
            temporaryOnDone = null
        }
    }

    fun shutdown() {
        stop()
        scope.cancel()
        client.dispatcher.executorService.shutdown()
    }

    private fun startPlayer(file: File) {
        try { mediaPlayer?.release() } catch (_: Exception) {}

        try {
            mediaPlayer = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnPreparedListener {
                    _isSpeaking.value = true
                    start()
                }
                setOnCompletionListener {
                    _isSpeaking.value = false
                    runCatching { if (file.exists()) file.delete() }
                    listener?.onDone()
                    temporaryOnDone?.invoke()
                    temporaryOnDone = null
                }
                setOnErrorListener { _, _, _ ->
                    _isSpeaking.value = false
                    runCatching { if (file.exists()) file.delete() }
                    listener?.onError("مشكلة في تشغيل الصوت")
                    temporaryOnDone?.invoke()
                    temporaryOnDone = null
                    true
                }
                prepareAsync()
            }
            currentFile = file
        } catch (e: Exception) {
            listener?.onError(e.message ?: "Playback error")
            temporaryOnDone?.invoke()
            temporaryOnDone = null
        }
    }

    private suspend fun requestTTS(text: String): File = withContext(Dispatchers.IO) {
        val profile = _currentVoiceProfile.value
        val style = getStyleConfig(_currentStyle.value)

        val bodyJson = JSONObject().apply {
            put("input", JSONObject().put("text", text))
            put("voice", JSONObject().apply {
                put("languageCode", profile.languageCode)
                put("name", profile.voiceName)
            })
            put("audioConfig", JSONObject().apply {
                put("audioEncoding", "MP3")
                put("speakingRate", style.speakingRate)
                put("pitch", style.pitch)
                put("volumeGainDb", style.volumeGainDb)
            })
        }

        val request = Request.Builder()
            .url(endpointUrl())
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val response = client.newCall(request).awaitCancellable()
        response.use {
            val bodyStr = it.body?.string().orEmpty()
            if (!it.isSuccessful) throw IOException("TTS error ${it.code}: $bodyStr")

            val json = JSONObject(bodyStr)
            val audioBase64 = json.getString("audioContent")
            val audioBytes = Base64.decode(audioBase64, Base64.DEFAULT)

            val file = File(appContext.cacheDir, "g_tts_${System.currentTimeMillis()}.mp3")
            FileOutputStream(file).use { out -> out.write(audioBytes) }
            file
        }
    }

    private suspend fun Call.awaitCancellable(): Response =
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { cancel() }
            try {
                cont.resume(execute())
            } catch (e: IOException) {
                cont.resumeWithException(e)
            }
        }
}
class SpeechifyTTSManager private constructor(
    private val appContext: Context,
    private val apiKey: String = "",
    private val model: String = "",
    private val baseUrl: String = ""
) {
    companion object {
        private const val TAG = "SpeechifyTTS"
        private const val VOICE_GIRL = ""
        private const val VOICE_MAN = ""

        @Volatile
        private var instance: SpeechifyTTSManager? = null

        /**
         * الحصول على النسخة الوحيدة من المدير.
         * يجب استدعاؤها مرة واحدة على الأقل مع Application Context.
         */
        fun getInstance(context: Context): SpeechifyTTSManager {
            return instance ?: synchronized(this) {
                instance ?: SpeechifyTTSManager(context.applicationContext).also { instance = it }
            }
        }
    }

    private val cacheManager = TtsCacheManager(appContext)

    // بيانات الصوت
    private val voiceGirl: String = VOICE_GIRL
    private val voiceMan: String = VOICE_MAN

    // حالة الصوت الحالي (قابلة للمراقبة)
    private val _currentVoiceId = MutableStateFlow(voiceMan) // قيمة افتراضية
    val currentVoiceId: StateFlow<String> = _currentVoiceId.asStateFlow()

    // حالة التحدث
    private val _isSpeaking = MutableStateFlow(false)
    val isSpeakingFlow: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    // واجهة الاستماع للأحداث (للاستخدام العام)
    private var listener: TTSListener? = null

    // مستمع مؤقت لاستدعاء speak القديم
    private var temporaryOnDone: (() -> Unit)? = null

    // عميل HTTP مع مهلات مناسبة
    private val client = OkHttpClient.Builder()
        .connectTimeout(40, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(40, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    // مشغل الصوت
    private var mediaPlayer: MediaPlayer? = null
    private var currentFile: File? = null

    // كوروتين سكوب مرتبط بدورة حياة الكائن (يتم إلغاؤه عند الحاجة)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Job قيد التشغيل (يمكن إلغاؤه)
    private var currentRequestJob: Job? = null
    private var lastFromCache: Boolean = false

    fun wasLastPlaybackFromCache(): Boolean {
        return lastFromCache
    }
    fun setVoice(isFemale: Boolean) {
        val newVoice = if (isFemale) voiceGirl else voiceMan
        if (_currentVoiceId.value != newVoice) {
            _currentVoiceId.value = newVoice
            Log.d(TAG, "Voice changed to: $newVoice")
            if (_isSpeaking.value) {
                stop() // إيقاف التحدث الجاري إذا كان الصوت مختلفًا
            }
        }
    }

    fun getCurrentVoice(): String = _currentVoiceId.value

    /**
     * تعيين مستمع للأحداث (للاستخدام الحديث).
     */
    fun setListener(listener: TTSListener) {
        this.listener = listener
    }

    /**
     * دالة speak قديمة الطراز مع onDone (للتوافق مع الكود القديم)
     */
    fun speak(text: String, onDone: (() -> Unit)? = null) {
        // تخزين onDone مؤقتاً ليتم استدعاؤه عند الانتهاء
        this.temporaryOnDone = onDone
        // استدعاء الدالة الأساسية
        speakInternal(text)
    }

    /**
     * دالة speak الجديدة (بدون onDone) للاستخدام الحديث.
     */
    fun speak(text: String) {
        // إلغاء أي onDone سابق
        this.temporaryOnDone = null
        speakInternal(text)
    }

    /**
     * التنفيذ الداخلي المشترك لـ speak.
     */
    private fun speakInternal(text: String) {
        if (text.isBlank()) {
            listener?.onError("Text is empty")
            temporaryOnDone?.invoke()
            temporaryOnDone = null
            return
        }

        // إلغاء أي طلب سابق قيد التشغيل
        currentRequestJob?.cancel()
        stop()

        currentRequestJob = scope.launch {
            try {
                listener?.onStart()
                val result = requestTTS(text)
                withContext(Dispatchers.Main) {
                    lastFromCache = result.fromCache
                    startPlayer(result.file)
                }
            } catch (e: CancellationException) {
                Log.i(TAG, "TTS request cancelled")
                listener?.onError("Cancelled")
                withContext(Dispatchers.Main) {
                    temporaryOnDone?.invoke()
                    temporaryOnDone = null
                }
            } catch (e: Exception) {
                Log.e(TAG, "TTS error", e)
                withContext(Dispatchers.Main) {
                    listener?.onError(e.message ?: "Unknown error")
                    temporaryOnDone?.invoke()
                    temporaryOnDone = null
                }
            }
        }
    }

    /**
     * دالة isSpeaking القديمة (للتوافق مع الكود القديم)
     */
    fun isSpeaking(): Boolean = _isSpeaking.value

    /**
     * إيقاف التحدث الحالي.
     */
    fun stop() {
        if (_isSpeaking.value) {
            _isSpeaking.value = false
            mediaPlayer?.stop()
            releasePlayer()
            safeCleanup()
            temporaryOnDone?.invoke()
            temporaryOnDone = null
            listener?.onDone()
            currentRequestJob?.cancel()
            currentRequestJob = null
        }
    }

    // =================== واجهة المستمع ===================

    interface TTSListener {
        fun onStart()
        fun onDone()
        fun onError(message: String)
    }

    // =================== دوال داخلية ===================

    private fun releasePlayer() {
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        } finally {
            mediaPlayer = null
        }
    }

    private fun safeCleanup() {
        currentFile?.let {
            try {
                if (it.exists()) it.delete()
            } catch (_: Exception) {
            }
        }
        currentFile = null
    }

    private fun startPlayer(file: File) {
        releasePlayer()

        try {
            mediaPlayer = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnPreparedListener {
                    _isSpeaking.value = true
                    start()
                }
                setOnCompletionListener {
                    _isSpeaking.value = false
                    safeCleanup()
                    // استدعاء المستمع الدائم أولاً ثم المؤقت
                    listener?.onDone()
                    temporaryOnDone?.invoke()
                    temporaryOnDone = null
                }
                setOnErrorListener { _, what, extra ->
                    Log.e(TAG, "MediaPlayer error: $what, $extra")
                    _isSpeaking.value = false
                    safeCleanup()
                    listener?.onError("Playback error")
                    temporaryOnDone?.invoke()
                    temporaryOnDone = null
                    true
                }
                prepareAsync()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error starting player", e)
            safeCleanup()
            listener?.onError(e.message ?: "Playback start error")
            temporaryOnDone?.invoke()
            temporaryOnDone = null
        }
    }

    @Throws(IOException::class, CancellationException::class)
    private suspend fun requestTTS(text: String): TtsResult = withContext(Dispatchers.IO) {
        // التحقق من عدم الإلغاء قبل البدء
        ensureActive()

        val voiceId = _currentVoiceId.value
        if (voiceId.isBlank()) {
            throw IOException("No voice selected")
        }

        val cachedFile = cacheManager.getCachedFile(
            text = text,
            voice = voiceId,
            dialect = "ar"
        )

        if (cachedFile != null) {
            Log.d(TAG, "Playing from cache")
            return@withContext TtsResult(
                file = cachedFile,
                fromCache = true
            )
        }

        Log.d(TAG, "Requesting TTS with voice: $voiceId, text: $text")

        val bodyJson = JSONObject().apply {
            put("input", text)
            put("voice_id", voiceId)
            put("audio_format", "mp3")
            put("model", model)
            put("language", "ar")
        }

        val request = Request.Builder()
            .url(baseUrl)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
            .build()

        // تنفيذ الطلب مع دعم الإلغاء
        val response = client.newCall(request).awaitCancellable()

        if (!response.isSuccessful) {
            val errorBody = response.body?.string()
            throw IOException("Speechify error ${response.code}: $errorBody")
        }

        val body = response.body?.string() ?: throw IOException("Empty response")
        val json = JSONObject(body)
        val base64Audio = json.getString("audio_data")
        val audioBytes = Base64.decode(base64Audio, Base64.DEFAULT)

        // التحقق من الإلغاء قبل كتابة الملف
        ensureActive()

//        val file = File(appContext.cacheDir, "tts_${System.currentTimeMillis()}.mp3")
//        FileOutputStream(file).use { it.write(audioBytes) }
//
//        file
        val file = cacheManager.saveToCache(
            bytes = audioBytes,
            text = text,
            voice = voiceId,
            dialect = "ar"
        )

        TtsResult(
            file = file,
            fromCache = false
        )
    }

    private suspend fun Call.awaitCancellable(): Response {
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation {
                cancel()
            }
            try {
                val response = execute()
                continuation.resume(response) {}
            } catch (e: IOException) {
                continuation.resumeWithException(e)
            }
        }
    }
}

data class TtsResult(
    val file: File,
    val fromCache: Boolean
)
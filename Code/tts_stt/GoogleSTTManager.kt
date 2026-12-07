class GoogleSTTManager(
    private val context: Context,
    private val onResult: (String) -> Unit,
    private val onError: (String) -> Unit = {},
    private val saveWavForDebug: Boolean = true
) {

    private fun encodeKey(): String {
        val p1 = ""
        val p2 = ""
        val p3 = ""
        val key = p1 + p2 + p3
        return Base64.encodeToString(key.toByteArray(), Base64.NO_WRAP)
    }

    private fun apiKey(): String {
        val full = encodeKey()
        val decoded = String(
            Base64.decode(full, Base64.DEFAULT)
        )
        return decoded
    }

    companion object {
        private const val TAG = "GoogleSTT"
        private const val SAMPLE_RATE = 16000
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var audioRecord: AudioRecord? = null
    private var recordingJob: Job? = null
    private var isRecording = false

    private lateinit var pcmFile: File
    private var wavFile: File? = null

    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    fun startRecording() {
        if (isRecording) return

        val bufferSize = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(2048)

        pcmFile = File(context.cacheDir, "rec_${System.currentTimeMillis()}.pcm")
        wavFile = null

        audioRecord = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSize
        )

        audioRecord?.startRecording()
        isRecording = true

        recordingJob = scope.launch {
            val pcmData = ByteArray(bufferSize)
            FileOutputStream(pcmFile).use { out ->
                while (isRecording && isActive) {
                    val read = audioRecord?.read(pcmData, 0, pcmData.size) ?: 0
                    if (read > 0) out.write(pcmData, 0, read)
                }
            }
        }

        Log.d(TAG, "Recording started")
    }

    fun stopRecording() {
        scope.launch { stopAndTranscribe() }
    }

    private suspend fun stopAndTranscribe() {
        if (!isRecording) return

        isRecording = false

        try { audioRecord?.stop() } catch (_: Exception) {}
        try { audioRecord?.release() } catch (_: Exception) {}
        audioRecord = null

        recordingJob?.cancel()
        recordingJob = null

        Log.d(TAG, "Recording stopped")

        // ✅ لو عايز WAV للتشغيل/المراجعة
        if (saveWavForDebug) {
            wavFile = pcmToWav(pcmFile)
            Log.d(TAG, "WAV saved: ${wavFile?.absolutePath}")
        }

//        sendToGoogleSTT(pcmFile)
        sendToGoogleSTT(wavFile ?: pcmFile)
    }

    private fun endpointUrl(): String =
        "https://speech.googleapis.com/v1/speech:recognize?key=${apiKey()}"

    private suspend fun sendToGoogleSTT(file: File) = withContext(Dispatchers.IO) {
        try {
            val audioBytes = file.readBytes()
            val base64Audio = Base64.encodeToString(audioBytes, Base64.NO_WRAP)

            val config = JSONObject().apply {
                put("encoding", "LINEAR16")
                put("sampleRateHertz", SAMPLE_RATE)
                put("languageCode", "ar-EG") // ✅ مصري للتفريغ
                put("enableAutomaticPunctuation", true)

                put("alternativeLanguageCodes", JSONArray().apply {
                    put("ar")
                    put("ar-SA")
                })
            }

            val bodyJson = JSONObject().apply {
                put("config", config)
                put("audio", JSONObject().put("content", base64Audio))
            }

            val request = Request.Builder()
                .url(endpointUrl())
                .addHeader("Content-Type", "application/json")
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(request).execute().use { response ->
                val resBody = response.body?.string().orEmpty()

                Log.d("STT_CODE", response.code.toString())
                Log.d("STT_BODY", resBody)
                Log.d("STT_URL", endpointUrl())

                if (!response.isSuccessful) {
                    onError("STT error ${response.code}: $resBody")
                    cleanup()
                    return@use
                }

                val json = JSONObject(resBody)
                val results = json.optJSONArray("results")

                val transcript =
                    results
                        ?.optJSONObject(0)
                        ?.optJSONArray("alternatives")
                        ?.optJSONObject(0)
                        ?.optString("transcript", "")
                        ?.trim()
                        .orEmpty()

                if (transcript.isBlank()) onError("مسمعتش كلام واضح")
                else onResult(transcript)

                cleanup()
            }
        } catch (e: Exception) {
            onError(e.message ?: "Network error")
            cleanup()
        }
    }

    private fun pcmToWav(pcm: File): File {
        val pcmData = pcm.readBytes()
        val wav = File(context.cacheDir, pcm.nameWithoutExtension + ".wav")

        val totalDataLen = pcmData.size + 36
        val byteRate = SAMPLE_RATE * 2 // 16-bit mono

        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(totalDataLen)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1) // PCM
            putShort(1) // channels
            putInt(SAMPLE_RATE)
            putInt(byteRate)
            putShort(2) // block align
            putShort(16) // bits
            put("data".toByteArray())
            putInt(pcmData.size)
        }.array()

        FileOutputStream(wav).use { out ->
            out.write(header)
            out.write(pcmData)
        }
        return wav
    }

    fun shutdown() {
        try { audioRecord?.release() } catch (_: Exception) {}
        audioRecord = null
        isRecording = false
        recordingJob?.cancel()
        scope.cancel()
        cleanup()
    }

    private fun cleanup() {
        runCatching { if (::pcmFile.isInitialized && pcmFile.exists()) pcmFile.delete() }
        // لو عايز تمسح الـ wav كمان:
        // runCatching { wavFile?.let { if (it.exists()) it.delete() } }
    }
}
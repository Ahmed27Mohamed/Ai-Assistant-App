class WhisperSTTManager(
    private val context: Context,
    private val apiKey: String = "",
    private val onResult: (String) -> Unit,
    private val onError: (String) -> Unit = {}
) {

    companion object {
        private const val TAG = "WhisperSTT"
        private const val SAMPLE_RATE = 16000
    }

    private var audioRecord: AudioRecord? = null
    private var recordingJob: Job? = null
    private var isRecording = false
    private lateinit var audioFile: File

    /* =======================
       🎙️ START RECORD
       ======================= */
    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    fun startRecording() {
        if (isRecording) return

        val bufferSize = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )

        audioFile = File(context.cacheDir, "record_${System.currentTimeMillis()}.wav")

        audioRecord = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSize
        )

        audioRecord?.startRecording()
        isRecording = true

        recordingJob = CoroutineScope(Dispatchers.IO).launch {
            writeWavFile(bufferSize)
        }

        Log.d(TAG, "Recording started")
    }

    /* =======================
       ⏹️ STOP + SEND TO API
       ======================= */
    fun stopRecording() {
        if (!isRecording) return

        isRecording = false
        audioRecord?.stop()
        audioRecord?.release()
        audioRecord = null

        recordingJob?.cancel()
        recordingJob = null

        Log.d(TAG, "Recording stopped")

        sendToWhisper()
    }

    /* =======================
       🧾 WRITE WAV FILE
       ======================= */
    private suspend fun writeWavFile(bufferSize: Int) {
        val pcmData = ByteArray(bufferSize)
        val pcmStream = FileOutputStream(audioFile)

        while (isRecording) {
            val read = audioRecord?.read(pcmData, 0, pcmData.size) ?: 0
            if (read > 0) {
                pcmStream.write(pcmData, 0, read)
            }
        }

        pcmStream.close()
        addWavHeader(audioFile)
    }

    /* =======================
       🎼 WAV HEADER
       ======================= */
    private fun addWavHeader(file: File) {
        val pcmData = file.readBytes()
        val totalDataLen = pcmData.size + 36
        val byteRate = SAMPLE_RATE * 2

        val header = ByteBuffer.allocate(44)
        header.order(ByteOrder.LITTLE_ENDIAN)

        header.put("RIFF".toByteArray())
        header.putInt(totalDataLen)
        header.put("WAVE".toByteArray())
        header.put("fmt ".toByteArray())
        header.putInt(16)
        header.putShort(1)
        header.putShort(1)
        header.putInt(SAMPLE_RATE)
        header.putInt(byteRate)
        header.putShort(2)
        header.putShort(16)
        header.put("data".toByteArray())
        header.putInt(pcmData.size)

        FileOutputStream(file).use {
            it.write(header.array())
            it.write(pcmData)
        }
    }

    /* =======================
       🌍 SEND TO WHISPER
       ======================= */
    private fun sendToWhisper() {
        val client = OkHttpClient()

        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                audioFile.name,
                audioFile.asRequestBody("audio/wav".toMediaType())
            )
            .addFormDataPart("model", "whisper-large-v3")
            .addFormDataPart("language", "ar")
            .build()

        val request = Request.Builder()
            .url("https://api.groq.com/openai/v1/audio/transcriptions")
            .addHeader("Authorization", "Bearer $apiKey")
            .post(body)
            .build()

        client.newCall(request).enqueue(object : Callback {

            override fun onFailure(call: Call, e: IOException) {
                onError(e.message ?: "Network error")
            }

            override fun onResponse(call: Call, response: Response) {
                val res = response.body?.string() ?: return
                val text = JSONObject(res).optString("text", "")
                onResult(text)
                audioFile.delete()
            }
        })
    }
}
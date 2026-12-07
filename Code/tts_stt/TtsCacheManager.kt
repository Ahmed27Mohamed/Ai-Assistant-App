class TtsCacheManager(private val context: Context) {

    private val cacheDir: File
        get() = File(context.cacheDir, "tts_cache").apply { mkdirs() }

    private val maxCacheSize = 100L * 1024L * 1024L

    fun cleanIfNeeded() {
        val files = cacheDir.listFiles()?.toList() ?: return

        var totalSize = files.sumOf { it.length() }

        if (totalSize <= maxCacheSize) return

        val sortedFiles = files.sortedBy { it.lastModified() }

        for (file in sortedFiles) {
            if (totalSize <= maxCacheSize) break

            val fileSize = file.length()

            if (file.delete()) {
                totalSize -= fileSize
            }
        }
    }

    fun getCachedFile(
        text: String,
        voice: String,
        dialect: String
    ): File? {

        val file = File(cacheDir, buildName(text, voice, dialect))
        return if (file.exists()) file else null
    }

    fun saveToCache(
        bytes: ByteArray,
        text: String,
        voice: String,
        dialect: String
    ): File {

        val file = File(cacheDir, buildName(text, voice, dialect))
        file.writeBytes(bytes)
        cleanIfNeeded()
        return file
    }

    private fun buildName(
        text: String,
        voice: String,
        dialect: String
    ): String {

        val raw = "$text-$voice-$dialect"

        val hash = MessageDigest
            .getInstance("MD5")
            .digest(raw.toByteArray())
            .joinToString("") {
                "%02x".format(it)
            }

        return "$hash.mp3"
    }
}
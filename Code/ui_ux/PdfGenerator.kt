
object PdfGenerator {

    data class GeneratedFile(
        val fileName: String,
        val fileBytes: ByteArray
    )

    fun generateSmartFileName(prompt: String): String {

        val clean = prompt
            .replace(Regex("[^\\p{L}\\p{N} ]"), "")
            .trim()
            .split(" ")
            .take(5)
            .joinToString("_")

        val time = System.currentTimeMillis()

        return if (clean.isNotBlank()) {
            "${clean}_$time.pdf"
        } else {
            "Snappy_Document_$time.pdf"
        }
    }

    fun createPdfFromText(
        context: Context,
        prompt: String,
        content: String
    ): GeneratedFile {

        val document = PdfDocument()

        val pageWidth = 595
        val pageHeight = 842

        val paint = Paint().apply {
            color = android.graphics.Color.BLACK
            textSize = 14f
            isAntiAlias = true
        }

        val linesPerPage = 28

        val lines = content.chunked(80)

        var pageNumber = 1
        var lineIndex = 0

        while (lineIndex < lines.size) {

            val pageInfo = PdfDocument.PageInfo.Builder(
                pageWidth,
                pageHeight,
                pageNumber
            ).create()

            val page = document.startPage(pageInfo)

            val canvas = page.canvas

            var y = 50

            repeat(linesPerPage) {

                if (lineIndex >= lines.size) return@repeat

                canvas.drawText(
                    lines[lineIndex],
                    40f,
                    y.toFloat(),
                    paint
                )

                y += 25

                lineIndex++
            }

            document.finishPage(page)

            pageNumber++
        }

        val outputStream = ByteArrayOutputStream()

        document.writeTo(outputStream)

        document.close()

        return GeneratedFile(
            fileName = generateSmartFileName(prompt),
            fileBytes = outputStream.toByteArray()
        )
    }

    fun savePdfToDownloads(
        context: Context,
        generatedFile: GeneratedFile
    ) {

        val values = ContentValues().apply {

            put(
                MediaStore.Downloads.DISPLAY_NAME,
                generatedFile.fileName
            )

            put(
                MediaStore.Downloads.MIME_TYPE,
                "application/pdf"
            )

            put(
                MediaStore.Downloads.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS
            )
        }

        val uri = context.contentResolver.insert(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            values
        )

        uri?.let {

            context.contentResolver.openOutputStream(it)?.use { output ->
                output.write(generatedFile.fileBytes)
            }

            Toast.makeText(
                context,
                "تم حفظ الملف في Downloads",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
class MlKitOcrEngine {

    private val recognizer = TextRecognition.getClient(
        TextRecognizerOptions.DEFAULT_OPTIONS
    )

    suspend fun extractText(
        context: Context,
        imageUri: Uri
    ): String = suspendCancellableCoroutine { continuation ->

        try {

            val input = context.contentResolver.openInputStream(imageUri)
                ?: run {
                    continuation.resume("")
                    return@suspendCancellableCoroutine
                }

            val bitmap = BitmapFactory.decodeStream(input)
            input.close()

            val image = InputImage.fromBitmap(bitmap, 0)

            recognizer.process(image)
                .addOnSuccessListener {

                    continuation.resume(it.text.trim())

                }
                .addOnFailureListener {

                    continuation.resume("")

                }

        } catch (e: Exception) {

            continuation.resume("")

        }

    }
}
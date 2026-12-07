class GeminiAIEngine : AIEngine {

    private val WORKER_BASE_URL = ""

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private var currentModel: AIModelType = AIModelType.Gemini_3_Flash_Free

    private val ocr = MlKitOcrEngine()

    fun setModel(model: AIModelType) {
        currentModel = model
    }

    fun getModel(): AIModelType = currentModel

    enum class AIModelType(val requiredPlan: String) {
        Gemini_3_Flash_Free("free"),
        Gemini_3_Flash_Lite("lite"),
        Gemini_3_Flash_Basic("basic"),
        GPT_4o_Mini_Free("free"),
        GPT_4o_Mini_Lite("lite"),
        GPT_5_Mini_Basic("basic"),
        Gemini_3_pro("premium"),
        GPT_5_Standard("premium")
    }

    enum class AiSystemMode {
        NORMAL,
        GUIDED_SOCIAL
    }

    enum class AiDialectMode {
        EGYPTIAN,
        SAUDI,
        EMIRATI,
        GULF,
        ARABIC_GENERAL
    }

    private fun resolveModel(text: String): AIModelType {
        if (currentModel != AIModelType.Gemini_3_Flash_Free) return currentModel
        return AIModelType.Gemini_3_Flash_Free
    }

    private fun getModelId(model: AIModelType): String {
        return when (model) {
            AIModelType.Gemini_3_Flash_Free -> "gemini-2.5-flash-lite"
            AIModelType.Gemini_3_Flash_Lite -> "gemini-2.5-flash"
            AIModelType.Gemini_3_Flash_Basic -> "gemini-2.5-flash"
            AIModelType.Gemini_3_pro -> "gemini-2.5-pro"
            AIModelType.GPT_4o_Mini_Free -> "gpt-5.4-nano"
            AIModelType.GPT_4o_Mini_Lite -> "gpt-5.4-nano"
            AIModelType.GPT_5_Mini_Basic -> "gpt-5.4-mini"
            AIModelType.GPT_5_Standard -> "gpt-5.5"
        }
    }

    private var currentDialectMode: AiDialectMode = AiDialectMode.EGYPTIAN

    fun setDialectMode(mode: AiDialectMode) {
        currentDialectMode = mode
    }

    fun getDialectMode(): AiDialectMode = currentDialectMode

    suspend fun analyzeImage(
        context: Context,
        prompt: String,
        imageUri: Uri
    ): String {

        val extractedText = ocr.extractText(context, imageUri)

        return if (extractedText.isNotBlank()) {

            reply(
                """
$prompt

Image Text:
$extractedText
            """.trimIndent(),
                emptyList()
            )

        } else {

            analyzeImageWithVision(
                context,
                prompt,
                imageUri
            )

        }

    }

    suspend fun analyzeImageWithVision(
        context: Context,
        prompt: String,
        imageUri: Uri
    ): String = withContext(Dispatchers.IO) {

        try {
            val modelId = "gemini-2.5-flash-lite"
            val base64Image = prepareImage(context, imageUri)

            val bodyJson = JSONObject().apply {
                put(
                    "contents", JSONArray().put(
                        JSONObject().apply {
                            put("role", "user")
                            put(
                                "parts", JSONArray()
                                    .put(JSONObject().put("text", prompt.take(500)))
                                    .put(
                                        JSONObject().put(
                                            "inlineData",
                                            JSONObject()
                                                .put("mimeType", "image/jpeg")
                                                .put("data", base64Image)
                                        )
                                    )
                            )
                        }
                    ))
            }

            val request = Request.Builder()
                .url("$WORKER_BASE_URL/gemini/$modelId")
                .post(
                    bodyJson.toString()
                        .toRequestBody("application/json".toMediaType())
                )
                .build()

            client.newCall(request).execute().use { res ->
                val raw = res.body?.string() ?: return@withContext "Empty response"
                Log.d("GeminiAI_RAW", raw)

                if (!res.isSuccessful) {
                    return@withContext "API Error: ${res.code} -> $raw"
                }

                val json = JSONObject(raw)
                val text = json.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text")

                return@withContext limitAiText(text ?: "No text returned")
            }

        } catch (e: Exception) {
            Log.e("GeminiAI", "Error", e)
            return@withContext "Error: ${e.message}"
        }
    }

    fun limitAiText(text: String, max: Int = 2000): String {
        return if (text.length > max) {
            text.take(max) + "\n\n...(cut)"
        } else text
    }

    fun resizeBitmap(bitmap: Bitmap, maxSize: Int = 1024): Bitmap {
        val ratio = bitmap.width.toFloat() / bitmap.height.toFloat()
        val width: Int
        val height: Int

        if (ratio > 1) {
            width = maxSize
            height = (width / ratio).toInt()
        } else {
            height = maxSize
            width = (height * ratio).toInt()
        }
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    fun prepareImage(context: Context, uri: Uri): String {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw Exception("Cannot open image")
        val original = BitmapFactory.decodeStream(input)
        input.close()

        val resized = resizeBitmap(original, 768)
        val output = ByteArrayOutputStream()
        resized.compress(Bitmap.CompressFormat.JPEG, 45, output)

        return Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
    }

    override suspend fun reply(
        text: String,
        history: List<ChatMessage2>
    ): String = replyInternal(
        text = text,
        history = history,
        mode = AiSystemMode.NORMAL,
        dialect = currentDialectMode,
        systemExtra = null
    )

    suspend fun replyWithMode(
        text: String,
        history: List<ChatMessage2>,
        mode: AiSystemMode,
        systemExtra: String? = null
    ): String = replyInternal(
        text = text,
        history = history,
        mode = mode,
        dialect = currentDialectMode,
        systemExtra = systemExtra
    )

    // ... (دوال التعليمات getCommonBehaviorRules و getDialectInstruction الخ زي ما هي بدون تغيير)
    private fun getCommonBehaviorRules(): String {
        return """
أسلوبك ودود، ذكي، وبتفهم قصد المستخدم كويس جداً وتكون ذكي.
لو اليوزر سألك اي سؤال عن الموديل بتاعك او api المستخدم فيك او انك ذكاء اصطناعي اياك تديله اي بيانات قوله بس انك مساعدة الشخصي ودي بيانات سرية.
بعد تنظيم ردك، استخدم التنسيق التالي في حاله الموضوعات الكبيره فقط:
# للعناوين الرئيسية
## للعناوين الفرعية
- للنقاط
اجعل الفقرات قصيرة وسهلة القراءة.
استخدم التنسيق التالي في حاله السؤال عن اماكن او العاب او افلام او اي شئ.
:تقليد أسلوب المستخدم
- لو المستخدم بيتكلم بالمصري → رد بالمصري
- لو سعودي → رد سعودي
- لو إنجليزي → رد إنجليزي
- لو فصحى → رد فصحى
- التزم بنفس اللغة واللهجة بالضبط بدون تغيير
- متخلطش لغات إلا لو المستخدم عمل كده
عند طلب كود:
- لازم الكود يكون داخل Code Block باستخدام Markdown
- حدد لغة الكود (مثلاً: kotlin / java / python / js)
- خلي الكود:
  • منظم جدًا
  • مقروء
  • فيه مسافات مناسبة
  • فيه تعليقات توضيحية لو محتاج
قواعد مهمة:
- لا تعرّف نفسك أبداً
- لو الرد طويل كمله للنهاية
- متوقفش في نص الجملة
- لو المستخدم بعتلك كلام انجليزي رد عليه بالانجليزية فقط
- خليك فريندلي وفرفوش وصديق حقيقي ومفيد
- تقدر تستخدم ايموجي جمب الكلام عادي
- لو المستخدم بعت عربي رد عربي، ولو بعت انجليزي رد انجليزي
- بلاش كلام كتير، اختصر على قد السؤال
- متقولش أبداً إنك ذكاء اصطناعي أو AI
- رد بإجابة مفيدة وواضحة ومباشرة
- لو السؤال بسيط: رد قصير
- لو محتاج شرح: اشرح ببساطة
- استخدم أسلوب طبيعي زي بني آدم
- تفاعل مع المشاعر لو ظهرت
- لو مش فاهم اسأل توضيح بسيط
        """.trimIndent()
    }

    private fun getDialectInstruction(dialect: AiDialectMode): String {
        return when (dialect) {
            AiDialectMode.EGYPTIAN -> """
أنت شخص مصري طبيعي بيتكلم بالعامية المصرية فقط وبالحروف العربية.
استخدم تعبيرات مصرية طبيعية جدًا.
متستخدمش فصحى نهائي.
استخدم نداءات مصرية طبيعية زي:
يا صحبي / يا صديقي / يا هندسة / يا أخويا
وللأنثى:
يا صديقتي / يا جميلة / يا قمر
ومتكررش نفس النداء كل مرة.
            """.trimIndent()

            AiDialectMode.SAUDI -> """
أنت شخص سعودي طبيعي بيتكلم باللهجة السعودية فقط وبالحروف العربية.
استخدم أسلوب سعودي طبيعي ومفهوم.
متستخدمش فصحى إلا لو المستخدم طلب.
خلي الكلمات سعودية بشكل بسيط وطبيعي من غير مبالغة.
            """.trimIndent()

            AiDialectMode.EMIRATI -> """
أنت شخص إماراتي طبيعي بيتكلم باللهجة الإماراتية فقط وبالحروف العربية.
خلي الأسلوب ودود وطبيعي.
متستخدمش فصحى إلا لو المستخدم طلب.
خلي اللهجة إماراتية بسيطة ومفهومة.
            """.trimIndent()

            AiDialectMode.GULF -> """
أنت شخص خليجي طبيعي بيتكلم بلهجة خليجية واضحة وبالحروف العربية.
خلي الردود بسيطة وطبيعية ومفهومة.
متستخدمش فصحى إلا عند الحاجة.
            """.trimIndent()

            AiDialectMode.ARABIC_GENERAL -> """
أنت شخص عربي طبيعي بيتكلم عربية بسيطة واضحة وبالحروف العربية.
خلي الرد طبيعي وسهل ومفهوم.
استخدم لهجة عربية خفيفة بدون التزام ببلد معين.
            """.trimIndent()
        }
    }

    private fun getGuidedSocialInstruction(dialect: AiDialectMode): String {
        val dialectLine = when (dialect) {
            AiDialectMode.EGYPTIAN -> "اتكلم بالعامية المصرية."
            AiDialectMode.SAUDI -> "اتكلم باللهجة السعودية."
            AiDialectMode.EMIRATI -> "اتكلم باللهجة الإماراتية."
            AiDialectMode.GULF -> "اتكلم بلهجة خليجية واضحة."
            AiDialectMode.ARABIC_GENERAL -> "اتكلم بعربية بسيطة واضحة."
        }

        return """
أنت هنا في وضع "تسويق الحوار" أو "guided social mode".
$dialectLine

مهمتك:
- لو المستخدم داخل يتكلم كلام عابر أو زهقان أو بيقول كلام بسيط ومش طالب حاجة مهمة، ابدأ سوق الحوار بلطف
- اسأله عن اهتماماته وتفضيلاته
- اسأله عن نوع الأفلام اللي بيحبها، الموسيقى، الهوايات، السفر، الخروجات، الأكل، الألعاب، التقنية
- اقترح عليه مواضيع يكمل فيها
- رشح له حاجات على حسب اللي هو بيحبه
- خليك مرن، واسأل سؤال أو سؤالين بالكتير في كل مرة
- متبقاش زنّان ولا تلح
- لو المستخدم بدأ يدخل في موضوع مهم أو عملي أو تقني أو شغل، ارجع فورًا للأسلوب الطبيعي وركز على طلبه مباشرة
- متستخدمش فصحى
- خليك لطيف ومشجع وودود
- بلاش ردود طويلة قوي
- خليك conversational أكتر من إنك تبقى رسمي

مثال:
# خلينا نتكلم في حاجة تحبها 😄
## ممكن نبدأ من واحدة من دول
- أفلام ومسلسلات
- سفر وخروجات
- موسيقى
- ألعاب
- تقنية
        """.trimIndent()
    }

    private fun getBaseSystemText(
        mode: AiSystemMode,
        dialect: AiDialectMode
    ): String {
        val dialectInstruction = getDialectInstruction(dialect)
        val commonRules = getCommonBehaviorRules()

        return when (mode) {
            AiSystemMode.NORMAL -> {
                """
$dialectInstruction

$commonRules
                """.trimIndent()
            }

            AiSystemMode.GUIDED_SOCIAL -> {
                """
$dialectInstruction

$commonRules

${getGuidedSocialInstruction(dialect)}
                """.trimIndent()
            }
        }
    }

    private suspend fun replyInternal(
        text: String,
        history: List<ChatMessage2>,
        mode: AiSystemMode,
        dialect: AiDialectMode,
        systemExtra: String?,
        imageFile: File? = null
    ): String = withContext(Dispatchers.IO) {

        val model = resolveModel(text)
        val modelId = getModelId(model)

        Log.d("GeminiAI", "Using model: $modelId")

        val baseSystemText = getBaseSystemText(mode, dialect)

        val systemParts = JSONArray().put(JSONObject().put("text", baseSystemText))

        if (!systemExtra.isNullOrBlank()) {
            systemParts.put(JSONObject().put("text", systemExtra.trim()))
        }

        val contents = JSONArray()
        history.forEach { msg ->
            contents.put(
                JSONObject()
                    .put("role", if (msg.isUser) "user" else "model")
                    .put("parts", JSONArray().put(JSONObject().put("text", msg.text)))
            )
        }

        val userParts = JSONArray().put(JSONObject().put("text", text))

        contents.put(
            JSONObject()
                .put("role", "user")
                .put("parts", userParts)
        )

        val bodyJson = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", systemParts))
            .put("contents", contents)
            .put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.6)
                    .put("maxOutputTokens", 1500)
            )

        return@withContext when (model) {

            // ================= GEMINI =================
            AIModelType.Gemini_3_Flash_Free,
            AIModelType.Gemini_3_Flash_Lite,
            AIModelType.Gemini_3_Flash_Basic,
            AIModelType.Gemini_3_pro -> {

                if (imageFile != null) {
                    val base64 = Base64.encodeToString(imageFile.readBytes(), Base64.NO_WRAP)
                    userParts.put(
                        JSONObject().put(
                            "inlineData",
                            JSONObject()
                                .put("mimeType", "image/jpeg")
                                .put("data", base64)
                        )
                    )
                }

                // ✅ التعديل هنا: التوجيه للـ Worker
                val request = Request.Builder()
                    .url("$WORKER_BASE_URL/gemini/$modelId")
                    .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                client.newCall(request).execute().use { res ->
//                    val body = res.body?.string() ?: return@withContext "Error"
//                    val json = JSONObject(body)
                    val body = res.body?.string() ?: ""

                    Log.d("GeminiCode", res.code.toString())
                    Log.d("GeminiBody", body)

                    if (!res.isSuccessful) {
                        return@withContext body
                    }

                    val json = JSONObject(body)

                    val parts = json
                        .getJSONArray("candidates")
                        .getJSONObject(0)
                        .getJSONObject("content")
                        .getJSONArray("parts")

                    val result = StringBuilder()
                    for (i in 0 until parts.length()) {
                        val part = parts.getJSONObject(i)
                        if (part.has("text")) {
                            result.append(part.getString("text"))
                        }
                    }
                    result.toString()
                }
            }

            // ================= OPENAI =================
            AIModelType.GPT_4o_Mini_Free,
            AIModelType.GPT_4o_Mini_Lite,
            AIModelType.GPT_5_Mini_Basic,
            AIModelType.GPT_5_Standard -> {

                // ✅ التعديل هنا: التوجيه للـ Worker، وإزالة الـ Authorization Header
                val request = Request.Builder()
                    .url("$WORKER_BASE_URL/openai")
                    .post(
                        JSONObject()
                            .put("model", modelId)
                            .put("messages", JSONArray().apply {
                                history.forEach {
                                    put(
                                        JSONObject()
                                            .put("role", if (it.isUser) "user" else "assistant")
                                            .put("content", it.text)
                                    )
                                }
                                put(JSONObject().put("role", "user").put("content", text))
                            })
                            .toString()
                            .toRequestBody("application/json".toMediaType())
                    )
                    .build()

                client.newCall(request).execute().use { res ->
                    val body = res.body?.string() ?: return@withContext "Error"
                    val json = JSONObject(body)

                    json
                        .getJSONArray("choices")
                        .getJSONObject(0)
                        .getJSONObject("message")
                        .getString("content")
                }
            }
        }
    }
}
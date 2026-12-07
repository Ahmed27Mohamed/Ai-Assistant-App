class ChatViewModel(application: Application) : AndroidViewModel(application) {

    var aiName by mutableStateOf("")
        private set

    var userName by mutableStateOf("")
        private set

    var remainingChars by mutableStateOf(0L)
        private set

    var showPlanRequiredDialog by mutableStateOf(false)
    var showImageRequiredDialog by mutableStateOf(false)

    var planPeriodStartAt by mutableStateOf(0L)
        private set
    var messages = mutableStateListOf<ChatMessage>()
    var messages2 by mutableStateOf(listOf<ChatMessage>())
        private set
    var isListening by mutableStateOf(false)
        private set
    var playingMessageId by mutableStateOf<String?>(null)
        private set
    var isProcessing by mutableStateOf(false)

    private val firebaseRepo = FirebaseChatRepository()
    private val gemini = GeminiAIEngine()
    private val tts: AppTtsEngine =
        SpeechifyTtsEngineAdapter(SpeechifyTTSManager.getInstance(application))

    private var pendingSttMessageId: String? = null

    private val db = AppDatabase.getDatabase(application)
    private val conversationDao = db.conversationDao()
    private val messageDao = db.messageDao()
    private val settingsDao = db.settingsDao()
    var currentPlan by mutableStateOf("free")
        private set

    var isPremiumUser by mutableStateOf(false)
        private set

    private var userPlanListener: ValueEventListener? = null
    var isDarkMode by mutableStateOf(false)
        private set

    var languageCode by mutableStateOf("ar")
        private set

    var currentConversationId by mutableStateOf<String?>(null)
        private set
    var conversations by mutableStateOf<List<ConversationEntity>>(emptyList())
        private set

    var showNoInternetDialog by mutableStateOf(false)
        private set

    var isOfflineMode by mutableStateOf(false)
        private set

    var casualStreak by mutableStateOf(0)
        private set

    private val brainDao = db.brainDao()

    private val brainResponder = BrainResponder(brainDao)

    var brainConversations by mutableStateOf<List<BrainConversationEntity>>(emptyList())
        private set

    var brainMessage by mutableStateOf("")
        private set

    var showBrainLimitDialog by mutableStateOf(false)

    private var ignoreNoInternetDialogForThisSession by mutableStateOf(false)

    var conversationMode by mutableStateOf(ConversationMode.NORMAL)
        private set

    private var currentDialectMode: GeminiAIEngine.AiDialectMode =
        GeminiAIEngine.AiDialectMode.EGYPTIAN

    fun setDialectMode(mode: GeminiAIEngine.AiDialectMode) {
        currentDialectMode = mode
    }

    var typingMessageId by mutableStateOf<String?>(null)
    private val _autoVoiceEnabled = MutableStateFlow(false)
    val autoVoiceEnabled = _autoVoiceEnabled

    fun setAutoVoiceEnabled(enabled: Boolean) {
        _autoVoiceEnabled.value = enabled
    }

    var pendingAttachments = mutableStateListOf<PendingAttachment>()
        private set

    fun addAttachment(att: PendingAttachment) {
        pendingAttachments.add(att)
    }

    fun removeAttachment(att: PendingAttachment) {
        pendingAttachments.remove(att)
    }

    fun clearAttachments() {
        pendingAttachments.clear()
    }

    var selectedModel by mutableStateOf(GeminiAIEngine.AIModelType.Gemini_3_Flash_Free)
        private set

    var dailyImageCount by mutableStateOf(0)
    var dailyFileCount by mutableStateOf(0)
    var lastResetTime by mutableStateOf(0L)
    var usedPages by mutableStateOf(0)

    fun checkDailyReset() {
        val now = System.currentTimeMillis()
        val oneDay = 24 * 60 * 60 * 1000

        if (now - lastResetTime > oneDay) {
            dailyImageCount = 0
            dailyFileCount = 0
            lastResetTime = now
        }
    }

    fun canUploadImage(): Boolean {
        checkDailyReset()
        return dailyImageCount < getUploadLimits().imagesPerDay
    }

    fun canUploadFile(): Boolean {
        checkDailyReset()
        return dailyFileCount < getUploadLimits().filesPerDay
    }

    fun getUploadLimits(): UploadLimits {
        return when (currentPlan.lowercase()) {
            "free" -> UploadLimits(1, 1, 3)
            "lite" -> UploadLimits(3, 3, 10)
            "basic" -> UploadLimits(5, 5, 15)
            "premium" -> UploadLimits(10, 10, 30)
            else -> UploadLimits(1, 1, 3)
        }
    }

    fun handleWordUpload(context: Context, usertext: String, uri: Uri) {
        viewModelScope.launch {
            try {

                val text = handleWordUpload2(uri, context)

                if (text.isBlank()) throw Exception("ملف فاضي")

                val att = PendingAttachment.File(
                    uri = uri,
                    name = "Word File",
                    text = text
                )

                addAttachment(att)

                val estimatedPages = text.length / 1500

                if (usedPages + estimatedPages > getUploadLimits().maxPages) {
                    throw Exception("تخطيت عدد الصفحات المسموح")
                }

                usedPages += estimatedPages

                dailyFileCount++

            } catch (e: Exception) {
                messages.add(
                    0,
                    ChatMessage(
                        text = e.message ?: "خطأ في قراءة Word",
                        isUser = false
                    )
                )
            }
        }
    }

    fun handleImageUpload(context: Context, usertext: String, uri: Uri) {
        viewModelScope.launch {
            try {

                val att = PendingAttachment.Image(uri)

                addAttachment(att)

                val inputStream = context.contentResolver.openInputStream(uri)
                    ?: throw Exception("فشل في قراءة الصورة")

                val bytes = inputStream.readBytes()
                inputStream.close()

                if (bytes.size > 2 * 1024 * 1024) {
                    throw Exception("الصورة كبيرة جدًا")
                }

                dailyImageCount++

            } catch (e: Exception) {
                messages2 = listOf(
                    ChatMessage(
                        text = e.message ?: "خطأ في الصورة",
                        isUser = false
                    )
                ) + messages2
            }
        }
    }

    fun isPdfRequest(text: String): Boolean {
        val t = text.lowercase()

        val explicitIntent = listOf(
            "اعمل pdf",
            "انشئ pdf",
            "generate pdf",
            "create pdf",
            "حول الكلام ل pdf",
            "تقرير pdf"
        )

        return explicitIntent.any { t.contains(it) }
    }

    fun handlePdfUpload(context: Context, usertext: String, uri: Uri) {
        viewModelScope.launch {
            try {
                val reader = PdfReader(context.contentResolver.openInputStream(uri))

                val pages = reader.numberOfPages

                if (usedPages + pages > getUploadLimits().maxPages) {
                    throw Exception("تخطيت عدد الصفحات المسموح")
                }

                usedPages += pages

                val text = StringBuilder()
                for (i in 1..reader.numberOfPages) {
                    text.append(PdfTextExtractor.getTextFromPage(reader, i))
                }

                reader.close()

                val att = PendingAttachment.File(
                    uri = uri,
                    name = "PDF File",
                    text = text.toString()
                )

                addAttachment(att)

                dailyFileCount++

            } catch (e: Exception) {
                messages.add(
                    0,
                    ChatMessage(
                        text = e.message ?: "خطأ في قراءة PDF",
                        isUser = false
                    )
                )
            }
        }
    }

    fun handleWordUpload2(uri: Uri, context: Context): String {
        val inputStream = context.contentResolver.openInputStream(uri)
        val zip = ZipInputStream(inputStream)

        var text = ""

        var entry = zip.nextEntry
        while (entry != null) {
            if (entry.name == "word/document.xml") {
                val xml = zip.readBytes().toString(Charsets.UTF_8)
                text = xml
                    .replace(Regex("<[^>]+>"), " ")
                    .replace("\\s+".toRegex(), " ")
            }
            entry = zip.nextEntry
        }

        zip.close()
        return text.trim()
    }

    // ================= Memory (Realtime) =================
    private val auth = FirebaseAuth.getInstance()
    private val rtdb = FirebaseDatabase.getInstance()
    val memoryRepo = UserMemoryRepository(auth, rtdb)

    init {
        viewModelScope.launch {
            val settings = settingsDao.getNameAi()
            val settings2 = settingsDao.getNameUser()
            if (settings2 != null) {
                userName = settings2.userName
            } else {
                val defaultSettings = NameUserEntity(
                    userName = userName,
                )
                settingsDao.saveNameUser(defaultSettings)
            }
            if (settings != null) {
                aiName = settings.aiName
                isDarkMode = settings.isDarkMode
                languageCode = settings.languageCode
            } else {
                val defaultSettings = NameAiEntity(
                    aiName = aiName,
                    isDarkMode = false,
                    languageCode = "ar"
                )
                settingsDao.saveNameAi(defaultSettings)
            }

            conversationDao.getAll().collect {
                conversations = it
            }

            applyAvatarVoiceAndDialect()
        }
        viewModelScope.launch {
            brainDao.getAllConversationsFlow().collect {
                brainConversations = it
            }
        }

    }

    fun selectModel(model: GeminiAIEngine.AIModelType) {
        selectedModel = model
        gemini.setModel(model)
    }

    fun loadBrainConversations() {
        viewModelScope.launch {
            brainDao.getAllConversationsFlow().collect { list ->
                brainConversations = list
            }
        }
    }

    fun deleteBrainConversation(brainId: String) {
        viewModelScope.launch {

            brainDao.deleteMessagesByBrainId(brainId)
            brainDao.deleteConversation(brainId)

            loadBrainConversations()
        }
    }

    fun saveCurrentConversationToRoom(
        context: Context,
        conversationId: String,
        messages: List<ChatMessage>
    ) {

        val db = AppDatabase.getDatabase(context)

        viewModelScope.launch {

            val conversationDao = db.conversationDao()
            val messageDao = db.messageDao()

            val now = System.currentTimeMillis()

            val firstUserMessage =
                messages.firstOrNull { it.isUser }?.text
                    ?: "New Chat"

            val lastMessage =
                messages.lastOrNull()?.text ?: ""

            // حفظ المحادثة الرئيسية
            conversationDao.insert(
                ConversationEntity(
                    id = conversationId,
                    title = firstUserMessage.take(35),
                    lastMessage = lastMessage.take(80),
                    timestamp = now
                )
            )

            // حذف الرسائل القديمة لنفس المحادثة
//            messageDao.deleteByConversation(conversationId)

            // حفظ كل الرسائل
            val roomMessages = messages.mapIndexed { index, msg ->

                MessageEntity(
                    id = "$conversationId-$index",
                    conversationId = conversationId,
                    text = msg.text,
                    isUser = msg.isUser,
                    timestamp = now + index
                )
            }

            messageDao.insertAll(roomMessages)
        }
    }

    fun updateConversationMode(message: String, previousMessages: List<String>) {
        val detectedMode = detectConversationMode(message, previousMessages)

        when (detectedMode) {
            ConversationMode.GUIDED_SOCIAL -> {
                casualStreak++
            }

            ConversationMode.SERIOUS_TASK -> {
                casualStreak = 0
            }

            ConversationMode.NORMAL -> {
                casualStreak = maxOf(0, casualStreak - 1)
            }
        }

        conversationMode = when {
            detectedMode == ConversationMode.SERIOUS_TASK -> ConversationMode.SERIOUS_TASK
            casualStreak >= 2 -> ConversationMode.GUIDED_SOCIAL
            else -> ConversationMode.NORMAL
        }
    }

    fun onInternetLost() {
        if (!ignoreNoInternetDialogForThisSession) {
            showNoInternetDialog = true
        }
    }

    fun onInternetBack() {
        showNoInternetDialog = false
        isOfflineMode = false
        ignoreNoInternetDialogForThisSession = false
    }

    fun continueOffline() {
        isOfflineMode = true
        showNoInternetDialog = false
        ignoreNoInternetDialogForThisSession = true
    }

    private fun mapAvatarToAiDialect(avatarType: String): GeminiAIEngine.AiDialectMode {
        return when (avatarType) {
            AvatarType.Ahmed.name -> GeminiAIEngine.AiDialectMode.EGYPTIAN
            AvatarType.Lily.name -> GeminiAIEngine.AiDialectMode.EGYPTIAN
            AvatarType.Yusef.name -> GeminiAIEngine.AiDialectMode.EGYPTIAN
            AvatarType.Bella.name -> GeminiAIEngine.AiDialectMode.SAUDI
            AvatarType.Chloe.name -> GeminiAIEngine.AiDialectMode.SAUDI
            AvatarType.Finn.name -> GeminiAIEngine.AiDialectMode.EMIRATI
            AvatarType.Lara.name -> GeminiAIEngine.AiDialectMode.EMIRATI
            AvatarType.Mimi.name -> GeminiAIEngine.AiDialectMode.GULF
            AvatarType.Tia.name -> GeminiAIEngine.AiDialectMode.GULF
            AvatarType.Yazan.name -> GeminiAIEngine.AiDialectMode.ARABIC_GENERAL
            AvatarType.Leo.name -> GeminiAIEngine.AiDialectMode.ARABIC_GENERAL
            else -> GeminiAIEngine.AiDialectMode.ARABIC_GENERAL
        }
    }

    private fun mapAvatarToTtsDialect(avatarType: String): GoogleTTSManager.VoiceDialect {
        return when (avatarType) {
            AvatarType.Ahmed.name -> GoogleTTSManager.VoiceDialect.EGYPTIAN
            AvatarType.Lily.name -> GoogleTTSManager.VoiceDialect.EGYPTIAN
            AvatarType.Yusef.name -> GoogleTTSManager.VoiceDialect.EGYPTIAN
            AvatarType.Bella.name -> GoogleTTSManager.VoiceDialect.SAUDI
            AvatarType.Chloe.name -> GoogleTTSManager.VoiceDialect.SAUDI
            AvatarType.Finn.name -> GoogleTTSManager.VoiceDialect.EMIRATI
            AvatarType.Lara.name -> GoogleTTSManager.VoiceDialect.EMIRATI
            AvatarType.Mimi.name -> GoogleTTSManager.VoiceDialect.GULF
            AvatarType.Tia.name -> GoogleTTSManager.VoiceDialect.GULF
            AvatarType.Yazan.name -> GoogleTTSManager.VoiceDialect.ARABIC_GENERAL
            AvatarType.Leo.name -> GoogleTTSManager.VoiceDialect.ARABIC_GENERAL
            else -> GoogleTTSManager.VoiceDialect.ARABIC_GENERAL
        }
    }

    fun applyAvatarVoiceAndDialect() {
        viewModelScope.launch {
            val settings = settingsDao.getSettings() ?: return@launch
            val avatar = settings.avatarType

            val aiDialect = mapAvatarToAiDialect(avatar)
            gemini.setDialectMode(aiDialect)

            val ttsDialect = mapAvatarToTtsDialect(avatar)
            tts.applyDialect(ttsDialect)
        }
    }

    private fun getPlanChars(plan: String): Long {
        return when (plan.lowercase()) {
            "premium" -> 500000L
            "basic" -> 180000L
            "lite" -> 50000L
            "free" -> 6000L
            else -> 6000L
        }
    }

    private fun isPlanExpired(periodStartAt: Long): Boolean {
        if (periodStartAt <= 0L) return true
        val now = System.currentTimeMillis()
        val days30 = 30L * 24 * 60 * 60 * 1000
        return now - periodStartAt >= days30
    }

    fun observeUserPlan() {
        val uid = auth.currentUser?.uid ?: return
        val userRef = rtdb.reference.child("users").child(uid)

        userPlanListener?.let {
            userRef.removeEventListener(it)
        }

        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val now = System.currentTimeMillis()

                val createdAt = snapshot.child("createdAt").getValue(Long::class.java) ?: now
                val savedPlan = snapshot.child("plan").getValue(String::class.java)
                    ?.trim()
                    ?.lowercase()
                    ?: "free"

                val savedRemainingChars =
                    snapshot.child("remainingChars").getValue(Long::class.java)
                        ?: getPlanChars(savedPlan)

                val savedPeriodStartAt =
                    snapshot.child("periodStartAt").getValue(Long::class.java)
                        ?: createdAt

                val expired = isPlanExpired(savedPeriodStartAt)

                if (expired) {
                    val newPlan = "free"
                    val newRemaining = getPlanChars(newPlan)
                    val newPeriodStart = now

                    userRef.updateChildren(
                        mapOf(
                            "plan" to newPlan,
                            "remainingChars" to newRemaining,
                            "periodStartAt" to newPeriodStart,
                            "createdAt" to createdAt,
                            "updatedAt" to now
                        )
                    )

                    currentPlan = newPlan
                    isPremiumUser = false
                    remainingChars = newRemaining
                    planPeriodStartAt = newPeriodStart
                } else {
                    currentPlan = savedPlan
                    isPremiumUser =
                        currentPlan == "premium" || currentPlan == "basic" || currentPlan == "lite"
                    remainingChars = savedRemainingChars
                    planPeriodStartAt = savedPeriodStartAt
                }
            }

            override fun onCancelled(error: DatabaseError) = Unit
        }

        userPlanListener = listener
        userRef.addValueEventListener(listener)
    }

    fun ensureUserPlanInitialized() {
        val uid = auth.currentUser?.uid ?: return
        val userRef = rtdb.reference.child("users").child(uid)

        userRef.get().addOnSuccessListener { snapshot ->
            if (!snapshot.exists() || !snapshot.hasChild("plan")) {
                val now = System.currentTimeMillis()
                userRef.updateChildren(
                    mapOf(
                        "plan" to "free",
                        "remainingChars" to getPlanChars("free"),
                        "periodStartAt" to now,
                        "createdAt" to now,
                        "updatedAt" to now
                    )
                )
            }
        }
    }

    fun dismissPlanDialog() {
        showPlanRequiredDialog = false
    }

    fun dismissImageDialog() {
        showImageRequiredDialog = false
    }

    fun canSendText(text: String): Boolean {
        val charsNeeded = text.length.toLong()
        val allowed = remainingChars >= charsNeeded
        if (!allowed) {
            showPlanRequiredDialog = true
        }
        return allowed
    }

    fun canStartVoiceInput(): Boolean {
        val allowed = remainingChars > 0
        if (!allowed) {
            showPlanRequiredDialog = true
        }
        return allowed
    }

    fun consumeChars(count: Int) {
        val uid = auth.currentUser?.uid ?: return
        val newValue = (remainingChars - count).coerceAtLeast(0L)

        remainingChars = newValue

        rtdb.reference.child("users").child(uid).updateChildren(
            mapOf(
                "remainingChars" to newValue,
                "updatedAt" to System.currentTimeMillis()
            )
        )
    }

    fun cancelRecording() {
        isListening = false
        pendingSttMessageId = null
        messages.removeAll { it.isUser && it.isProcessing }
    }

    fun stopObservingUserPlan() {
        val uid = auth.currentUser?.uid ?: return
        userPlanListener?.let {
            rtdb.reference.child("users").child(uid).removeEventListener(it)
        }
        userPlanListener = null
    }

    fun getPlanLabel(): String {
        return when (currentPlan.lowercase()) {
            "premium" -> "premium plan"
            "basic" -> "basic plan"
            "lite" -> "lite plan"
            "free" -> "free plan"
            else -> "check your internet..."
        }
    }

    fun updateDarkMode(enabled: Boolean) {
        if (enabled == isDarkMode) return

        isDarkMode = enabled
        viewModelScope.launch {
            val current = settingsDao.getNameAi() ?: NameAiEntity()
            settingsDao.saveNameAi(
                current.copy(
                    aiName = aiName,
                    isDarkMode = enabled,
                )
            )
        }
    }

    fun updateLanguage(newLanguage: String) {
        if (newLanguage == languageCode) return

        languageCode = newLanguage

        val prefs = getApplication<Application>()
            .getSharedPreferences("app_prefs", Context.MODE_PRIVATE)

        prefs.edit().putString("app_language", newLanguage).apply()

        viewModelScope.launch {
            val current = settingsDao.getNameAi() ?: NameAiEntity()
            settingsDao.saveNameAi(
                current.copy(
                    aiName = aiName,
                    languageCode = newLanguage
                )
            )
        }
    }

    fun syncFromFirebaseIfOnline() {
        val ctx = getApplication<Application>()
        val uid = auth.currentUser?.uid ?: return
        if (!com.chatai.snappy.network.NetworkUtils.isOnline(ctx)) return

        firebaseRepo.loadLastConversations(
            uid = uid,
            limit = 10,
            onDone = { fbConvs ->
                viewModelScope.launch {
                    val roomConvs = fbConvs.map {
                        ConversationEntity(
                            id = it.id,
                            title = it.title,
                            lastMessage = it.lastMessage,
                            timestamp = it.timestamp
                        )
                    }
                    conversationDao.insertAll(roomConvs)
                    pruneLocalConversations(10)
                }
            },
            onError = { /* ignore */ }
        )
    }

    private suspend fun pruneLocalConversations(limit: Int = 10) {
        val oldIds = conversationDao.getOldConversationIds(limit)
        if (oldIds.isEmpty()) return
        messageDao.deleteByConversationIds(oldIds)
        conversationDao.deleteByIds(oldIds)
    }

    fun updateUserName(newName: String) {
        val trimmed = newName.trim()
        if (trimmed != userName) {
            userName = trimmed
            viewModelScope.launch {
                val settings = settingsDao.getNameUser() ?: NameUserEntity(userName = userName)
                settingsDao.saveNameUser(settings.copy(userName = userName))
            }
        }
    }

    fun updateAiName(newName: String) {
        val trimmed = newName.trim()
        if (trimmed != aiName) {
            aiName = trimmed
            viewModelScope.launch {
                val settings = settingsDao.getNameAi() ?: NameAiEntity(aiName = aiName)
                settingsDao.saveNameAi(settings.copy(aiName = aiName))
            }
        }
    }

    fun onRecordingFinished() {
        val existing = pendingSttMessageId
        if (existing != null) return

        val msg = ChatMessage(
            text = "استخراج النص...",
            isUser = true,
            isProcessing = true
        )

        pendingSttMessageId = msg.id
        messages.add(0, msg)

        viewModelScope.launch {
            delay(4000)

            val index = messages.indexOfFirst { it.id == msg.id }
            if (index != -1) {
                messages.removeAt(index)
            }

            pendingSttMessageId = null
        }
    }

    fun startListening() {
        isListening = true
    }

    fun stopListening() {
        isListening = false
    }

    fun estimateTtsDuration(text: String): Int {
        val words = text.trim().split("\\s+".toRegex()).size
        val seconds = (words / 2.2).toInt().coerceAtLeast(1)
        return seconds
    }

    fun onListeningStop(finalText: String) {
        isListening = false

        val text = finalText.trim()
        if (text.isBlank()) {
            pendingSttMessageId = null
            cancelRecording()
            return
        }

        if (!canSendText(text)) {
            cancelRecording()
            pendingSttMessageId = null
            return
        }

        val id = pendingSttMessageId ?: return
        val index = messages.indexOfFirst { it.id == id }

        if (index != -1) {
            messages[index] = messages[index].copy(
                text = text,
                recognizedText = text,
                isProcessing = false
            )
        }

        pendingSttMessageId = null

        sendToAI(text)
    }

    fun clearPendingStt() {
        val id = pendingSttMessageId ?: return

        val index = messages.indexOfFirst { it.id == id }

        if (index != -1) {
            messages.removeAt(index)
        }

        pendingSttMessageId = null
    }

    fun stopCurrentVoice() {
        if (tts.isSpeaking()) {
            tts.stop()
            playingMessageId = null
        }
    }

    // ================= AI =================
    private fun sendToAI(
        userText: String,
        attachments: List<PendingAttachment> = emptyList()
    ) {
        viewModelScope.launch {
            isProcessing = true

            stopCurrentVoice()

            try {
                // ✅ 1) Update Smart Memory from this user text (Realtime)
                updateSmartMemoryFromUserText(userText)

                val previousUserMessages = messages
                    .filter { it.isUser }
                    .map { it.text }

                updateConversationMode(
                    message = userText,
                    previousMessages = previousUserMessages
                )

                val aiMode = when (conversationMode) {
                    ConversationMode.GUIDED_SOCIAL -> GeminiAIEngine.AiSystemMode.GUIDED_SOCIAL
                    ConversationMode.SERIOUS_TASK,
                    ConversationMode.NORMAL -> GeminiAIEngine.AiSystemMode.NORMAL
                }

                // ✅ 2) Ensure conversation exists (Room)
                if (currentConversationId == null) {
                    currentConversationId = UUID.randomUUID().toString()
                    val newConversation = ConversationEntity(
                        id = currentConversationId!!,
                        title = userText.take(30),
                        lastMessage = "",
                        timestamp = System.currentTimeMillis()
                    )
                    conversationDao.insert(newConversation)
                }

                // ✅ 3) Save user message (Room)
                val userMessageId = UUID.randomUUID().toString()
                val imageUri = attachments
                    .filterIsInstance<PendingAttachment.Image>()
                    .firstOrNull()
                    ?.uri
                val isPdf = attachments.any {
                    it is PendingAttachment.File &&
                            it.name.contains("pdf", true)
                }
                val isWord = attachments.any {
                    it is PendingAttachment.File &&
                            it.name.contains("word", true)
                }

                messageDao.insert(
                    MessageEntity(
                        id = userMessageId,
                        conversationId = currentConversationId!!,
                        text = userText,
                        isUser = true,
                        timestamp = System.currentTimeMillis()
                    )
                )

                messages.add(
                    0,
                    ChatMessage(
                        text = userText,
                        isUser = true,
                        imageUri = imageUri,
                        pdf = isPdf,
                        word = isWord
                    )
                )

                // ✅ 4) Fetch user memory FIRST
                val memory = runCatching { memoryRepo.getUserMemory() }.getOrNull()

                // ✅ 5) لو السؤال مباشر عن الاسم/المحافظة.. رد من الذاكرة مباشرة (حل مشكلة placeholder)
                val direct = buildDirectMemoryAnswerIfNeeded(userText, memory)
                if (direct != null) {

                    val duration = estimateTtsDuration(direct)
                    val aiMessageId = UUID.randomUUID().toString()

                    val aiMessage = ChatMessage(
                        id = aiMessageId,
                        text = direct,
                        isUser = false,
                        voiceDuration = duration
                    )
                    messages.add(0, aiMessage)

                    // حفظ رسالة الـ AI في Room
                    messageDao.insert(
                        MessageEntity(
                            id = aiMessageId,
                            conversationId = currentConversationId!!,
                            text = direct,
                            isUser = false,
                            timestamp = System.currentTimeMillis()
                        )
                    )

                    // تحديث المحادثة
                    val existing = conversationDao.getById(currentConversationId!!)
                    existing?.let {
                        conversationDao.update(
                            it.copy(
                                lastMessage = direct,
                                timestamp = System.currentTimeMillis()
                            )
                        )
                    }

                    isProcessing = false
                    return@launch
                }

                // ✅ 6) Build history (آخر 10 رسائل من الـ UI)
                val history = messages
                    .reversed()
                    .takeLast(10)
                    .map { ChatMessage2(it.text, it.isUser) }

                // ✅ 7) Build system extra for memory (يدخل داخل systemInstruction)
                val systemExtra = buildMemorySystemExtra(memory)

                // ✅ 8) Ask AI using System Extra officially
                val fullPrompt = buildString {

                    append(userText)

                    attachments.forEach { att ->

                        when (att) {

                            is PendingAttachment.File -> {

                                append("\n\n📄 File Name: ${att.name}")

                                // النص المستخرج من الملف
                                append("\n${att.text}")
                            }

                            is PendingAttachment.Image -> {
                                append("\n🖼️ User attached an image")
                            }
                        }
                    }
                }

                val reply: String = if (imageUri != null) {

                    gemini.analyzeImage(
                        context = getApplication(),
                        prompt = fullPrompt,
                        imageUri = imageUri
                    )

                } else {

                    gemini.replyWithMode(
                        text = fullPrompt,
                        history = history,
                        mode = aiMode,
                        systemExtra = systemExtra
                    )
                }

                val cost = userText.length
                consumeChars(cost)

                var generatedFile: PdfGenerator.GeneratedFile? = null

                val shouldGeneratePdf = isPdfRequest(userText) || attachments.any {
                    it is PendingAttachment.File && userText.contains("pdf", true)
                }

                if (shouldGeneratePdf) {
                    generatedFile = PdfGenerator.createPdfFromText(
                        context = getApplication(),
                        prompt = userText,
                        content = reply
                    )
                }

                // ✅ 9) Add AI message to UI
                val duration = estimateTtsDuration(reply)
                val aiMessageId = UUID.randomUUID().toString()

                val aiMessage = ChatMessage(
                    id = aiMessageId,
                    text = reply,
                    isUser = false,
                    generatedFile = generatedFile,
                    voiceDuration = duration,
                    isUserRequestForFile = shouldGeneratePdf
                )
                messages.add(0, aiMessage)

                val words = reply.split(" ")
                typingMessageId = aiMessageId
                viewModelScope.launch {
                    var current = ""
                    words.forEachIndexed { index, word ->
                        current += if (index == 0) word else " $word"
                        delay(150L)
                    }
                    delay(1500L)
                    typingMessageId = null
                }

                playMessageAuto(aiMessage)

                // ✅ 10) Save AI message (Room)
                messageDao.insert(
                    MessageEntity(
                        id = aiMessageId,
                        conversationId = currentConversationId!!,
                        text = reply,
                        isUser = false,
                        timestamp = System.currentTimeMillis()
                    )
                )

                // ✅ 11) Update conversation (Room)
                val existing = conversationDao.getById(currentConversationId!!)
                existing?.let {
                    conversationDao.update(
                        it.copy(
                            lastMessage = reply,
                            timestamp = System.currentTimeMillis()
                        )
                    )
                }

            } catch (e: Exception) {
                val errorMsg = "حصلت مشكلة، جرّب تاني."
                val aiMessageId = UUID.randomUUID().toString()
                messages.add(
                    0,
                    ChatMessage(
                        id = aiMessageId,
                        text = errorMsg,
                        isUser = false
                    )
                )
            } finally {
                isProcessing = false
            }
        }
    }

    /**
     * ✅ رد مباشر من الذاكرة (حل مشكلة: {اسم المستخدم})
     */
    private fun buildDirectMemoryAnswerIfNeeded(userText: String, memory: UserMemory?): String? {
        val t = userText.trim()

        val name = userName.trim().orEmpty()
        val gov = memory?.governorate?.trim().orEmpty()
        val area = memory?.area?.trim().orEmpty()

        // أسئلة الاسم
        if (t.contains("فاكر اسمي") || t.contains("اسمي ايه") || t.contains("اسمّي ايه")) {
            return if (name.isNotBlank()) "أيوه طبعًا 😄 اسمك $name."
            else "لسه معرفش اسمك. قولّي: اسمي (اسمك) 🙌"
        }

        // أسئلة المكان
        if (t.contains("انا منين") || t.contains("فاكر محافظتي") || t.contains("محافظتي ايه")) {
            return if (gov.isNotBlank()) {
                if (area.isNotBlank()) "أيوه فاكر 👌 إنت من $gov – $area."
                else "أيوه فاكر 👌 إنت من $gov."
            } else {
                "لسه معرفش محافظتك. قولّي: أنا من (المحافظة) 🙌"
            }
        }

        return null
    }

    private suspend fun updateSmartMemoryFromUserText(userText: String) {
        val uid = auth.currentUser?.uid ?: return

        val extracted = MemoryExtractor.extract(userText)

        // اسم: لو اليوزر قال اسمه صراحة، حدّثه (مش "لو فاضي" فقط)
//        if (userName.isNotEmpty()) {
//            memoryRepo.setName(userName)
//        }
        if (!extracted.name.isNullOrBlank()) {
            updateUserName(extracted.name)
            memoryRepo.setName(extracted.name)
        } else if (userName.isNotEmpty()) {
            memoryRepo.setName(userName)
        }

        // محافظة/منطقة
        if (!extracted.governorate.isNullOrBlank() || !extracted.area.isNullOrBlank()) {
            memoryRepo.updateLocation(extracted.governorate, extracted.area)
        }

        // اهتمامات
        if (extracted.interests.isNotEmpty()) {
            memoryRepo.addInterests(extracted.interests)
        }

        // (اختياري) لو عايز تتأكد إن user node موجود:
        // memoryRepo.ensureUserNodeExists(uid)
    }

    private fun buildMemorySystemExtra(memory: UserMemory?): String {
        val name = userName.takeIf { it.isNotBlank() } ?: "Unknown"
        val gov = memory?.governorate?.takeIf { it.isNotBlank() } ?: "Unknown"
        val area = memory?.area?.takeIf { it.isNotBlank() } ?: "Unknown"
        val interests = memory?.interests ?: emptyList()

        return """
ذاكرة المستخدم (استخدمها لتخصيص الردود بدون ما تقول إنك بتستخدم ذاكرة أو قاعدة بيانات):
- الاسم: $name
- المحافظة: $gov
- المنطقة: $area
- الاهتمامات: ${if (interests.isEmpty()) "None" else interests.joinToString(", ")}

قواعد تخصيص مهمة:
- لو المستخدم طلب أكل/أماكن خروج:
  - لو المحافظة معروفة: رشّح أماكن/أكل مناسبين للمحافظة والمنطقة واهتماماته.
  - لو المحافظة مش معروفة: اقترح أشهر أكل شعبي وأشهر خروجات عامة في مصر، وبعدها اسأله بلطف عن محافظته ومنطقته.
- ممنوع تختلق بيانات شخصية مش موجودة.
- لو احتجت سؤال توضيح: اسأل سؤال واحد بس.
""".trimIndent()
    }

    fun loadConversation(conversationId: String) {
        val ctx = getApplication<Application>()
        currentConversationId = conversationId

        val uid = auth.currentUser?.uid
        val online = uid != null && com.chatai.snappy.network.NetworkUtils.isOnline(ctx)

        viewModelScope.launch {
            if (!online) {
                val savedMessages = messageDao.getMessages(conversationId)
                messages.clear()
                messages.addAll(
                    savedMessages.map {
                        ChatMessage(
                            id = it.id,
                            text = it.text,
                            isUser = it.isUser
                        )
                    }.reversed()
                )
                return@launch
            }

            firebaseRepo.loadMessages(
                conversationId = conversationId,
                onDone = { fbMsgs ->
                    viewModelScope.launch {
                        messages.clear()
                        messages.addAll(
                            fbMsgs.map {
                                ChatMessage(
                                    id = it.id,
                                    text = it.text,
                                    isUser = it.isUser
                                )
                            }.reversed()
                        )

                        val roomMsgs = fbMsgs.map {
                            MessageEntity(
                                id = it.id,
                                conversationId = it.conversationId,
                                text = it.text,
                                isUser = it.isUser,
                                timestamp = it.timestamp
                            )
                        }
                        messageDao.insertAll(roomMsgs)
                    }
                },
                onError = {
                    viewModelScope.launch {
                        val savedMessages = messageDao.getMessages(conversationId)
                        messages.clear()
                        messages.addAll(
                            savedMessages.map {
                                ChatMessage(
                                    id = it.id,
                                    text = it.text,
                                    isUser = it.isUser
                                )
                            }.reversed()
                        )
                    }
                }
            )
        }
    }

    fun sendText(
        text: String,
        attachments: List<PendingAttachment> = emptyList()
    ) {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return

        if (!canSendText(trimmed)) return

//        saveUserMessage(trimmed)
        sendToAI(trimmed, attachments)
    }

    // ================= Audio =================

    fun playMessageAuto(message: ChatMessage) {
        if (!_autoVoiceEnabled.value) return
        if (playingMessageId == message.id) return
        if (!message.canSpeak(isPremium = isPremiumUser)) return

        val style = VoiceStyleDetector.detect(message.text)

        tts.speakWithStyle(message.text, style) {
            playingMessageId = null
        }

        val trimmed = message.text.trim()
        if (trimmed.isBlank()) return

        if (!canSendText(trimmed)) return

        playingMessageId = message.id

        if (!message.ttsCharged) {

            val cost = estimateTtsCost(message.text)

            consumeChars(cost)

            message.ttsCharged = true
        }
    }

    fun estimateTtsCost(text: String): Int {
        val words = text.trim().split("\\s+".toRegex()).size
        return (words * 1.5).toInt().coerceAtLeast(1)
    }

    suspend fun togglePlay(message: ChatMessage) {
        if (!message.canSpeak(isPremium = isPremiumUser)) return
        if (tts.isSpeaking()) {
            tts.stop()
            playingMessageId = null
        } else {
            playingMessageId = message.id
            val style = VoiceStyleDetector.detect(message.text)
            tts.speakWithStyle(message.text, style) {
                playingMessageId = null
            }
//            tts.speak(message.text) {
//                playingMessageId = null
//            }
        }

        if (!message.ttsCharged) {

            val cost = estimateTtsCost(message.text)

            consumeChars(cost)

            message.ttsCharged = true
        }
    }

    // ================= Utils =================

    fun deleteConversation(conversation: ConversationEntity) {
        val uid = auth.currentUser?.uid
        val ctx = getApplication<Application>()
        val online = uid != null && com.chatai.snappy.network.NetworkUtils.isOnline(ctx)

        viewModelScope.launch {
            if (online && uid != null) {
                firebaseRepo.deleteConversation(uid, conversation.id)
            }
            messageDao.deleteByConversation(conversation.id)
            conversationDao.delete(conversation)
        }
    }

    fun getBrainLimit(plan: String): Int {
        return when (plan.lowercase()) {
            "free" -> 3
            "lite" -> 5
            "basic" -> 10
            "premium" -> 20
            else -> 3
        }
    }

    fun saveCurrentConversationToBrain() {
        viewModelScope.launch {

            val convId = currentConversationId ?: return@launch

            val currentMessages = messageDao.getMessages(convId)

            if (currentMessages.isEmpty()) {
                brainMessage = "لا توجد محادثة للحفظ"
                return@launch
            }

            val currentCount = brainDao.getConversationCount()

            val limit = getBrainLimit(currentPlan)

            if (currentCount >= limit) {
                showBrainLimitDialog = true
                brainMessage = "وصلت للحد الأقصى لخطة ${currentPlan.uppercase()}"
                return@launch
            }

            val now = System.currentTimeMillis()
            val brainId = java.util.UUID.randomUUID().toString()

            val title =
                currentMessages.firstOrNull { it.isUser }?.text?.take(40)
                    ?: "Brain Chat"

            // حفظ المحادثة الأساسية
            brainDao.insertConversation(
                BrainConversationEntity(
                    id = brainId,
                    title = title,
                    createdAt = now
                )
            )

            // حفظ الرسائل
            val brainMessages = currentMessages.map {
                BrainMessageEntity(
                    id = UUID.randomUUID().toString(),
                    brainId = brainId,
                    text = it.text,
                    isUser = it.isUser,
                    timestamp = it.timestamp
                )
            }

            brainDao.insertMessages(brainMessages)

            brainMessage = "تم حفظ المحادثة داخل Brain 🧠"
        }
    }

    fun routeMessage(userText: String, attachments: List<PendingAttachment>) {
        val context = getApplication<Application>()

        val online = com.chatai.snappy.network.NetworkUtils.isOnline(context)

        when {
            online -> {
                sendText(userText, attachments)
            }

            isOfflineMode -> {
                sendToBrain(userText)
            }

            else -> {
                showNoInternetDialog = true
            }
        }
    }

    private fun sendToBrain(userText: String) {
        viewModelScope.launch {

            isProcessing = true

            try {

                messages.add(
                    0,
                    ChatMessage(
                        text = userText.trim(),
                        isUser = true
                    )
                )
                val reply = brainResponder.generateReply(userText)

                val aiMessage = ChatMessage(
                    text = reply,
                    isUser = false
                )

                messages.add(0, aiMessage)

            } catch (e: Exception) {

                messages.add(
                    0,
                    ChatMessage(
                        text = "مش قادر أرد دلوقتي بدون نت 😄",
                        isUser = false
                    )
                )

            } finally {
                isProcessing = false
            }
        }
    }

    fun clearChat() {
        messages.clear()
        tts.stop()
        playingMessageId = null
    }
}

/* ===========================
   🧠 Memory Extractor (Rules)
   =========================== */
object MemoryExtractor {

    data class Extracted(
        val name: String? = null,
        val governorate: String? = null,
        val area: String? = null,
        val interests: List<String> = emptyList()
    )

    fun extract(text: String): Extracted {
        val t = text.trim()

        // "اسمي احمد"
        val name = Regex("""\bاسمي\s+([^\n،,.]{2,30})""")
            .find(t)?.groupValues?.getOrNull(1)?.trim()

        // "انا من اسكندرية" / "من اسكندرية"
        val governorate = Regex("""\b(انا من|من)\s+([^\n،,.]{2,30})""")
            .find(t)?.groupValues?.getOrNull(2)?.trim()

        // "ساكن في سيدي جابر" / "في سيدي جابر"
        val area = Regex("""\b(ساكن\s+في|في)\s+([^\n،,.]{2,40})""")
            .find(t)?.groupValues?.getOrNull(2)?.trim()

        // "بحب القهاوي والبحر والاكل البحري"
        val interests = Regex("""\bبحب\s+([^\n]{3,120})""")
            .find(t)?.groupValues?.getOrNull(1)
            ?.split("و", ",", "،")
            ?.map { it.trim() }
            ?.filter { it.length >= 2 }
            ?.distinct()
            ?: emptyList()

        return Extracted(
            name = name,
            governorate = governorate,
            area = area,
            interests = interests
        )
    }
}

/* ===========================
   🧠 Realtime Memory Repository
   =========================== */
data class UserMemory(
    val governorate: String = "",
    val area: String = "",
    val interests: List<String> = emptyList()
)

class UserMemoryRepository(
    private val auth: FirebaseAuth,
    private val db: FirebaseDatabase
) {

    private fun userRef() =
        db.reference.child("users").child(auth.currentUser?.uid ?: "NO_UID")

    suspend fun setName(newName: String) {
        if (newName.isBlank()) return
        userRef().updateChildren(
            mapOf(
                "name" to newName.trim(),
                "updatedAt" to System.currentTimeMillis()
            )
        ).await()
    }

    suspend fun updateLocation(governorate: String?, area: String?) {
        val updates = mutableMapOf<String, Any>(
            "updatedAt" to System.currentTimeMillis()
        )
        if (!governorate.isNullOrBlank()) updates["governorate"] = governorate.trim()
        if (!area.isNullOrBlank()) updates["area"] = area.trim()
        userRef().updateChildren(updates).await()
    }

    // interests as Map: interests/{key} = true
    suspend fun addInterests(interests: List<String>) {
        val clean = interests
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()

        if (clean.isEmpty()) return

        val updates = mutableMapOf<String, Any>()
        clean.forEach { interest ->
            val key = normalizeKey(interest)
            updates["interests/$key"] = true
        }
        updates["updatedAt"] = System.currentTimeMillis()

        userRef().updateChildren(updates).await()
    }

    suspend fun getUserMemory(): UserMemory {
        val snap = userRef().get().await()

        val name = snap.child("name").getValue(String::class.java).orEmpty()
        val governorate = snap.child("governorate").getValue(String::class.java).orEmpty()
        val area = snap.child("area").getValue(String::class.java).orEmpty()

        val interestsSnap = snap.child("interests")
        val interests = interestsSnap.children.mapNotNull { it.key }.toList()

        return UserMemory(
            governorate = governorate,
            area = area,
            interests = interests
        )
    }

    private fun normalizeKey(value: String): String {
        return value.lowercase()
            .replace(" ", "_")
            .replace("/", "_")
            .replace(".", "_")
            .replace("#", "_")
            .take(40)
    }
}
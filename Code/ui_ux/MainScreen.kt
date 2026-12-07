data class ChatMessage2(val text: String, val isUser: Boolean)

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val isUser: Boolean,
    val imageUri: Uri? = null,
    val word: Boolean = false,
    val pdf: Boolean = false,
    val generatedFile: PdfGenerator.GeneratedFile? = null,
    val voiceDuration: Int? = null,
    val isProcessing: Boolean = false,
    val audioFile: File? = null,
    var ttsCharged: Boolean = false,
    val recognizedText: String? = null,
    val isUserRequestForFile: Boolean = false
) {
    //    val canSpeak: Boolean
//        get() = !isUser && text.length <= 100
    fun canSpeak(isPremium: Boolean): Boolean {
        return !isUser && (isPremium || text.length <= 100)
    }
}

// ======================== MainScreen ========================
@RequiresApi(Build.VERSION_CODES.S)
@SuppressLint("RememberReturnType")
@Composable
fun MainScreen(
    conversationId: String?,
    navController: NavController,
    viewModel: ChatViewModel,
    viewModelProfile: ProfileViewModel
) {

    val context = LocalContext.current
    var promoToShow by remember { mutableStateOf<PromoType?>(null) }
    var dismissed by remember { mutableStateOf(false) }
    val currentUser = FirebaseAuth.getInstance().currentUser
    val isGuest = currentUser == null
    var showAuthDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val tts = remember { SpeechifyTTSManager.getInstance(context) }
    val aiEngine = remember { GeminiAIEngine() }
    val permission = Manifest.permission.RECORD_AUDIO
    val focusManager = LocalFocusManager.current

    if (!isGuest) {
        showAuthDialog = false
    }

    if (showAuthDialog) {
        RequireAuthDialog(
            onDismiss = { showAuthDialog = false },
            onLoginClick = {
                showAuthDialog = false
                navController.navigate("login")
            },
            onSignUpClick = {
                showAuthDialog = false
                navController.navigate("signup")
            },
            navController = navController
        )
    }

    val stt = remember {
        GoogleSTTManager(
            context = context,
            onResult = { text ->
                if (text.isNotBlank()) {
                    viewModel.onListeningStop(text)
                } else {
                    viewModel.cancelRecording()
                    viewModel.clearPendingStt()
                }
            },
            onError = {
                viewModel.cancelRecording()
                viewModel.clearPendingStt()
                viewModel.stopListening()
            }
        )
    }

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                permission
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            hasMicPermission = granted
        }
    )

    LaunchedEffect(Unit) {
        if (FirebaseAuth.getInstance().currentUser != null) {
            viewModel.ensureUserPlanInitialized()
            viewModel.observeUserPlan()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.stopObservingUserPlan()
        }
    }

    LaunchedEffect(conversationId) {
        conversationId?.let {
            viewModel.loadConversation(it)
        }
    }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            focusManager.clearFocus()
        }
    }

    viewModel.syncFromFirebaseIfOnline()

    if (viewModel.showImageRequiredDialog) {
        AlertDialog(
            onDismissRequest = {
                viewModel.dismissPlanDialog()
            },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = "انتهي العدد المسموح من الصور/الملفات",
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column {
                    Text(
                        text = "لقد استهلكت كل العدد المتاح من الصور/الملفات في باقتك الحالية.",
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "اشترك في باقة جديدة أو انتظر بداية اليوم الجديد.",
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.dismissImageDialog()
                        navController.navigate("planScreen")
                    }
                ) {
                    Text(
                        text = "اشترك الآن",
                        color = Color(0xFF7059F8),
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        viewModel.dismissImageDialog()
                    }
                ) {
                    Text(
                        text = "لاحقًا",
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        )
    }

    if (viewModel.showPlanRequiredDialog) {
        AlertDialog(
            onDismissRequest = {
                viewModel.dismissPlanDialog()
            },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = "انتهى رصيد الحروف",
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column {
                    Text(
                        text = "لقد استهلكت كل الحروف المتاحة في باقتك الحالية.",
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "اشترك في باقة جديدة أو انتظر بداية الشهر الجديد.",
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.dismissPlanDialog()
                        navController.navigate("planScreen")
                    }
                ) {
                    Text(
                        text = "اشترك الآن",
                        color = Color(0xFF7059F8),
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        viewModel.dismissPlanDialog()
                    }
                ) {
                    Text(
                        text = "لاحقًا",
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        )
    }

    val networkMonitor = remember {
        NetworkMonitor(
            context = context,
            onAvailable = { viewModel.onInternetBack() },
            onLost = { viewModel.onInternetLost() }
        )
    }

    DisposableEffect(Unit) {
        networkMonitor.register()
        onDispose {
            networkMonitor.unregister()
        }
    }

    if (viewModel.showNoInternetDialog) {
        NoInternetDialog(
            onRetry = {
                if (isInternetAvailable(context)) {
                    viewModel.onInternetBack()
                }
            },
            onContinueOffline = {
                viewModel.continueOffline()
            }
        )
    }

    if (viewModel.showBrainLimitDialog) {
        BrainSaveDialog(
            onSave = {
                viewModel.saveCurrentConversationToBrain()
                Toast.makeText(context, viewModel.brainMessage, Toast.LENGTH_SHORT).show()
                viewModel.showBrainLimitDialog = false
            },
            onBack = {
                viewModel.showBrainLimitDialog = false
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        focusManager.clearFocus()
                    }
                )
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.primary)
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp)
                        .fadingEdges(
                            topFadeHeight = 450f,
                            bottomFadeHeight = 600f,
                            topOverflow = 250f,
                            bottomOverflow = 400f
                        ),
                    contentPadding = PaddingValues(
                        top = 155.dp,
                        bottom = 95.dp
                    ),
                    reverseLayout = true,
                    state = listState
                ) {
                    if (viewModel.isProcessing) {
                        val message = viewModel.messages.firstOrNull { it.isUser }
                        val hasAttachmentOnly = message?.let {
                            (it.imageUri != null || it.pdf == true || it.word == true)
                                    && it.text.isBlank()
                        } == true
                        item {
                            Row(
                                modifier = Modifier
                                    .padding(bottom = 55.dp)
                                    .widthIn(max = 100.dp)
                                    .heightIn(max = 100.dp),
                                horizontalArrangement = Arrangement.End
                            ) {
                                val composition = rememberLottieComposition(
                                    LottieCompositionSpec.RawRes(
                                        when {
                                            hasAttachmentOnly -> R.raw.thing
                                            viewModel.isDarkMode -> R.raw.loading_dark
                                            else -> R.raw.loading_light
                                        }
                                    )
                                ).value
                                val progress by animateLottieCompositionAsState(
                                    composition,
                                    iterations = LottieConstants.IterateForever
                                )
                                LottieAnimation(
                                    composition = composition,
                                    progress = { progress }
                                )
                            }
                        }
                    }

                    if (viewModel.messages.isEmpty()) {
                        item {
                            EmptyChatWelcomeScreen(
                                userName = viewModel.userName,
                                onSuggestionClick = {
                                    viewModel.sendText(it)
                                }
                            )
                        }
                    }

                    items(viewModel.messages) { message ->
                        if (message.isUser) {
                            UserVoiceBubble(message = message, viewModelProfile = viewModelProfile)
                        } else {
                            AIVoiceBubble(message = message, viewModel = viewModel)

                        }
//                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }
            }

            VoiceOnlyHeader(
                {
                    if (FirebaseAuth.getInstance().currentUser == null) {
                        showAuthDialog = true
                    } else {
                        navController.navigate("settingScreen")
                    }
                }, {
                    viewModel.clearChat()
                },
                {
                    viewModel.showBrainLimitDialog = true
                },
                navController,
                viewModel,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .zIndex(10f)
            )

            AvatarSelector(
                tts = tts,
                nameAi = viewModel.aiName.ifEmpty { stringResource(R.string.name_ai_default) },
                navController = navController,
                viewModel2 = viewModel,
                listState = listState,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 80.dp)
                    .zIndex(9f)
            )

            RecordingBar(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .imePadding(),
                viewModel = viewModel,
                isListening = viewModel.isListening,
                onStart = {
                    if (!hasMicPermission) {
                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    } else if (FirebaseAuth.getInstance().currentUser == null) {
                        showAuthDialog = true
                    } else if (!viewModel.canStartVoiceInput()) {

                    } else {
                        stt.startRecording()
                    }
                },
                onStop = {
                    viewModel.onRecordingFinished()
                    stt.stopRecording()
                },
                onSend = { text, attachments ->
                    if (FirebaseAuth.getInstance().currentUser == null) {
                        showAuthDialog = true
                    } else {
                        viewModel.routeMessage(text, attachments)
//                    viewModel.sendText(text)
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordingBar(
    modifier: Modifier = Modifier,
    viewModel: ChatViewModel,
    isListening: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onSend: (String, List<PendingAttachment>) -> Unit
) {
    val textState = remember { mutableStateOf("") }
    val seconds = remember { mutableIntStateOf(0) }

    val context = LocalContext.current

    val permissionLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (!granted) {
                Toast.makeText(
                    context,
                    "يجب السماح باستخدام الميكروفون",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

    val imageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let {
            if (!viewModel.canUploadImage()) {
                viewModel.showImageRequiredDialog = true
            } else {
                viewModel.handleImageUpload(
                    context = context,
                    usertext = textState.value,
                    uri = it
                )
            }
        }
    }

    val fileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            val type = context.contentResolver.getType(uri)
            when {
                type?.contains("pdf") == true -> {
                    viewModel.handlePdfUpload(
                        context = context,
                        usertext = textState.value,
                        uri = it
                    )
                }

                type?.contains("word") == true ||
                        type?.contains("document") == true -> {
                    viewModel.handleWordUpload(
                        context = context,
                        usertext = textState.value,
                        uri = it
                    )
                }
            }
        }
    }
    var isTextFieldFocused by remember { mutableStateOf(false) }

    LaunchedEffect(isListening) {
        if (isListening) {
            seconds.intValue = 0
            while (isListening) {
                delay(1000)
                seconds.intValue++
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(
                    if (!isTextFieldFocused && viewModel.pendingAttachments.isEmpty()) 125.dp
                    else if (viewModel.pendingAttachments.isNotEmpty()) 270.dp
                    else 170.dp
                )
                .padding(end = 8.dp, start = 8.dp, bottom = 6.dp)
                .navigationBarsPadding(),
            color = Color.Transparent,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Column {
                if (viewModel.pendingAttachments.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        viewModel.pendingAttachments.forEach { item ->
                            Box {
                                when (item) {
                                    is PendingAttachment.Image -> {
                                        AsyncImage(
                                            model = item.uri,
                                            contentDescription = null,
                                            modifier = Modifier
                                                .size(60.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                        )
                                    }

                                    is PendingAttachment.File -> {
                                        Column(
                                            modifier = Modifier
                                                .background(
                                                    Color.LightGray,
                                                    RoundedCornerShape(12.dp)
                                                )
                                                .padding(8.dp)
                                        ) {
                                            Text("📄 File", fontSize = 12.sp)
                                            Text(item.name, fontSize = 10.sp)
                                        }
                                    }
                                }

                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .align(Alignment.TopEnd)
                                        .clickable {
                                            viewModel.removeAttachment(item)
                                        },
                                    tint = Color.Red
                                )
                            }
                        }
                    }
                }
                AnimatedVisibility(
                    visible = isTextFieldFocused,
                    enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
                    exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 })
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ActionItem("Add Image", R.drawable.image) {
                            imageLauncher.launch("image/*")
                        }

                        ActionItem("Add PDF", R.drawable.pdf) {
                            if (!viewModel.canUploadFile()) {
                                viewModel.showImageRequiredDialog = true
                            } else {
                                fileLauncher.launch(arrayOf("application/pdf"))
                            }
                        }

                        ActionItem("Add Word", R.drawable.word3) {
                            if (!viewModel.canUploadFile()) {
                                viewModel.showImageRequiredDialog = true
                            } else {
                                fileLauncher.launch(
                                    arrayOf(
                                        "application/msword",
                                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                                    )
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(55.dp)
                            .shadow(
                                elevation = 4.dp,
                                shape = CircleShape,
                                clip = false
                            )
                            .clip(CircleShape)
                            .border(
                                border = BorderStroke(1.dp, Color(0xFFE0E0E0)),
                                shape = CircleShape
                            )
                            .background(if (isListening) Color.Red else Color.White)
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onPress = {

                                        val hasPermission =
                                            ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.RECORD_AUDIO
                                            ) == PackageManager.PERMISSION_GRANTED

                                        if (!hasPermission) {
                                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            return@detectTapGestures
                                        }

                                        MediaPlayer.create(context, R.raw.record).start()
                                        viewModel.startListening()
                                        onStart()

                                        try {
                                            awaitRelease()
                                        } finally {
                                            viewModel.stopListening()
                                            onStop()
                                        }
                                    }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(
                                if (isListening) R.drawable.stop else R.drawable.mic
                            ),
                            contentDescription = "Mic",
                            tint = if (isListening) Color.White else Color.Black,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    if (isListening) {
                        Text(
                            text = "${seconds.intValue}s",
                            color = Color.Red,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                    }

                    OutlinedTextField(
                        value = textState.value,
                        onValueChange = { textState.value = it },
                        placeholder = {
                            Text(stringResource(R.string.writeMessage), color = Color.Gray)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged { focusState ->
                                isTextFieldFocused = focusState.isFocused
                            },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MaterialTheme.colorScheme.secondary,
                            unfocusedTextColor = MaterialTheme.colorScheme.secondary,
                            cursorColor = MaterialTheme.colorScheme.secondary,
                            focusedContainerColor = MaterialTheme.colorScheme.primary,
                            unfocusedContainerColor = MaterialTheme.colorScheme.primary,
                            focusedBorderColor = Color.LightGray,
                            unfocusedBorderColor = Color.LightGray,
                            focusedPlaceholderColor = Color.Gray,
                            unfocusedPlaceholderColor = Color.Gray
                        ),
                        shape = RoundedCornerShape(25.dp)
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    IconButton(
                        modifier = Modifier
                            .shadow(
                                elevation = 4.dp,
                                shape = CircleShape,
                                clip = false
                            )
                            .clip(CircleShape)
                            .border(
                                border = BorderStroke(1.dp, Color(0xFFE0E0E0)),
                                shape = CircleShape
                            )
                            .background(Color.White)
                            .size(40.dp),
                        onClick = {
                            isTextFieldFocused = false
                            if (textState.value.isNotBlank()) {
                                MediaPlayer.create(context, R.raw.send).start()
                                onSend(textState.value, viewModel.pendingAttachments.toList())
                                textState.value = ""
                                viewModel.clearAttachments()
                            }
                        }
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.send),
                            contentDescription = "Send",
                            tint = if (textState.value.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else Color(
                                0xFF7059F8
                            ),
                            modifier = Modifier.size(25.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ActionItem(text: String, img: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clickable { onClick() }
            .padding(10.dp)
    ) {
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(2.dp))
        Icon(painter = painterResource(img), contentDescription = null)
    }
}

@Composable
fun UserVoiceBubble(
    message: ChatMessage,
    viewModelProfile: ProfileViewModel
) {

    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Ltr
    ) {

        val infiniteTransition = rememberInfiniteTransition(label = "dots")

        val dots by infiniteTransition.animateValue(
            initialValue = 1,
            targetValue = 4,
            typeConverter = Int.VectorConverter,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 700),
                repeatMode = RepeatMode.Restart
            ),
            label = "dotsAnim"
        )

        val displayText = when {
            message.isProcessing ->
                "جاري استخراج النص" + ".".repeat(dots)

            else ->
                message.recognizedText ?: message.text
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.Bottom
        ) {

            Box(
                modifier = Modifier
                    .widthIn(max = 380.dp)
                    .shadow(
                        elevation = 4.dp,
                        shape = RoundedCornerShape(8.dp, 24.dp, 24.dp, 24.dp),
                        clip = false
                    )
                    .clip(RoundedCornerShape(8.dp, 24.dp, 24.dp, 24.dp))
                    .background(Color.White)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                if (message.imageUri != null) {
                    Column(
                        verticalArrangement = Arrangement.Center
                    ) {
                        Image(
                            painter = rememberAsyncImagePainter(message.imageUri),
                            contentDescription = null,
                            modifier = Modifier.size(200.dp)
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = message.text,
                            color = Color.Black,
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Start
                        )
                    }
                } else if (message.pdf) {
                    Column(
                        verticalArrangement = Arrangement.Center
                    ) {
                        Image(
                            painter = painterResource(R.drawable.pdf),
                            contentDescription = null,
                            modifier = Modifier.size(100.dp)
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = message.text,
                            color = Color.Black,
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Start
                        )
                    }
                } else if (message.word) {
                    Column(
                        verticalArrangement = Arrangement.Center
                    ) {
                        Image(
                            painter = painterResource(R.drawable.word2),
                            contentDescription = null,
                            modifier = Modifier.size(100.dp)
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = message.text,
                            color = Color.Black,
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Start
                        )
                    }
                } else {
                    Text(
                        text = displayText,
                        color = Color.Black,
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Start
                    )
                }
            }
        }
    }
}

@Composable
fun AIVoiceBubble(
    message: ChatMessage,
    viewModel: ChatViewModel
) {

    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Ltr
    ) {

        val isPlaying = viewModel.playingMessageId == message.id
        val context = LocalContext.current

        val dao = AppDatabase.getDatabase(context).settingsDao()

        val viewModel2: AvatarViewModel = viewModel(
            factory = AvatarViewModelFactory(dao)
        )

        val avatar = viewModel2.avatarType

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.Center
            ) {

                Box(
                    modifier = Modifier
                        .offset(y = 4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End
                    ) {
                        if (message.canSpeak(isPremium = viewModel.isPremiumUser)) {

                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.onSurface)
                                    .pointerInput(Unit) {
                                        detectTapGestures {
                                            scope.launch {
                                                viewModel.togglePlay(message)
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (message.generatedFile != null && message.isUserRequestForFile) {
                                    message.generatedFile?.let { file ->
                                        Icon(
                                            painter = painterResource(R.drawable.download),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier
                                                .size(15.dp)
                                                .clickable {
                                                    PdfGenerator.savePdfToDownloads(
                                                        context = context,
                                                        generatedFile = file
                                                    )
                                                }
                                        )
                                    }
                                } else {
                                    Icon(
                                        painter = if (isPlaying)
                                            painterResource(R.drawable.stop)
                                        else
                                            painterResource(R.drawable.sound),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Spacer(Modifier.width(2.dp))
                        Text(
                            text = viewModel.aiName,
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 12.sp
                        )
                        Spacer(Modifier.width(2.dp))
                        Image(
                            painter = painterResource(getAvatarImage(avatar)),
                            contentDescription = null,
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(5.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .clip(RoundedCornerShape(24.dp, 8.dp, 24.dp, 24.dp))
                            .background(MaterialTheme.colorScheme.onSurface)
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onLongPress = {
                                        clipboard.setText(
                                            AnnotatedString(message.text)
                                        )
                                        Toast.makeText(
                                            context,
                                            "تم نسخ النص بنجاح",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                )
                            }
                            .padding(
                                horizontal = 16.dp,
                                vertical = 12.dp
                            )
                    ) {
                        if (message.id == viewModel.typingMessageId) {
                            AnimatedFormattedAiMessage(message.text)
                        } else {
                            FormattedAiMessage(message.text)
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("ResourceAsColor")
@Composable
fun VoiceOnlyHeader(
    onClick: () -> Unit,
    onClick2: () -> Unit,
    onClick3: () -> Unit,
    navController: NavController,
    viewModel2: ChatViewModel,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(color = MaterialTheme.colorScheme.primary)
            .padding(end = 16.dp, start = 16.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row {
            Text(
                text = "Snappy",
                color = MaterialTheme.colorScheme.secondary,
                fontFamily = FontFamily(Font(R.font.erica)),
                fontSize = 20.sp,
                modifier = Modifier.padding(start = 6.dp, top = 40.dp)
            )
        }

        Spacer(Modifier.width(14.dp))

        HomeTopSection(
            navController = navController,
            isPremiumUser = viewModel2.isPremiumUser
        )

        Row(
            modifier = Modifier.padding(top = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { onClick3() },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.hh),
                    contentDescription = "Save Brain",
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(24.dp)
                )
            }
            IconButton(
                onClick = { onClick2() },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.chatadd),
                    contentDescription = "New Chat",
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(24.dp)
                )
            }
            IconButton(
                onClick = { onClick() },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.menu),
                    contentDescription = "Settings",
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@SuppressLint("LocalContextGetResourceValueCall", "RestrictedApi")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AvatarSelector(
    tts: SpeechifyTTSManager,
    nameAi: String,
    navController: NavController,
    viewModel2: ChatViewModel,
    listState: LazyListState,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val dao = AppDatabase.getDatabase(context).settingsDao()
    val viewModel: AvatarViewModel = viewModel(factory = AvatarViewModelFactory(dao))
    val avatar = viewModel.avatarType

    var showSheet by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState()
    var showAllModels by remember { mutableStateOf(false) }

    val isAtTop by remember {
        derivedStateOf {
            (listState.firstVisibleItemIndex >= viewModel2.messages.lastIndex &&
                    listState.firstVisibleItemScrollOffset == 0)
        }
    }

    val hasMessages = viewModel2.messages.isNotEmpty() && !isAtTop

    val animated by animateFloatAsState(
        targetValue = if (hasMessages) 1f else 0f,
        animationSpec = tween(
            durationMillis = 500,
            easing = FastOutSlowInEasing
        ),
        label = "header_animation"
    )

    // ===================== SIZES =====================
    val avatarSize = lerp(65.dp, 30.dp, animated)
    val exchangeSize = lerp(35.dp, 18.dp, animated)
    val spacing = lerp(10.dp, 4.dp, animated)

    val nameSize = lerp(16f, 12f, animated)
    val iconSize = lerp(16.dp, 12.dp, animated)

    val alpha = (1f - animated).coerceIn(0.4f, 1f)

    val scale = lerp(1f, 0.9f, animated)

    val isCollapsed = animated >= 0.5f

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Transparent)
            .height(lerp(90.dp, 50.dp, animated))
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.Top,
    ) {

        // ================= AVATAR =================
        Box(
            modifier = Modifier.size(avatarSize).padding(top = 5.dp),
            contentAlignment = Alignment.Center
        ) {

            Image(
                painter = painterResource(getAvatarImage(avatar)),
                contentDescription = null,
                modifier = Modifier
                    .size(avatarSize)
                    .clip(CircleShape)
                    .border(1.dp, Color(0xFFBDC6D1), CircleShape)
                    .background(Color.White)
            )

            // exchange button
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 6.dp, y = 6.dp)
                    .size(exchangeSize)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable { showSheet = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.exchange),
                    contentDescription = null,
                    tint = Color.Gray,
                    modifier = Modifier.size(12.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(spacing))

        if (!isCollapsed) {
            Column(
                modifier = Modifier.weight(1f)
            ) {

                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = nameAi,
                        fontSize = nameSize.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.alpha(alpha)
                    )

                    Spacer(modifier = Modifier.width(spacing))

                    Icon(
                        painter = painterResource(R.drawable.sound),
                        contentDescription = null,
                        tint = if (viewModel2.isProcessing) Color.Black else Color(0xFFC6D6DF),
                        modifier = Modifier
                            .size(iconSize)
                            .alpha(alpha)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {

                    Text(
                        text = "${formatNumber(viewModel2.remainingChars)} 💬",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.alpha(alpha)
                    )

                    Spacer(modifier = Modifier.width(spacing))

                    Box(
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Button(
                            onClick = {},
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.Transparent,
                                contentColor = MaterialTheme.colorScheme.onBackground
                            ),
                            elevation = ButtonDefaults.buttonElevation(
                                defaultElevation = 0.dp,
                                pressedElevation = 0.dp
                            ),
                            modifier = Modifier.background(Color.Transparent)
                        ) {
                            Row(
                                modifier = Modifier
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                    }
                                    .border(1.dp, Color(0xFFC6D6DF), RoundedCornerShape(20.dp))
                                    .background(
                                        MaterialTheme.colorScheme.surface.copy(alpha = 0.15f),
                                        RoundedCornerShape(20.dp)
                                    )
                                    .padding(5.dp)
                                    .clickable { expanded = true },
                                verticalAlignment = Alignment.Top
                            ) {

                                Icon(
                                    painter = painterResource(R.drawable.arrowdrop),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onBackground
                                )

                                Text(
                                    text = viewModel2.selectedModel.displayName(),
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false },
                            containerColor = MaterialTheme.colorScheme.background,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .border(
                                    1.dp, Color(0xFFC6D6DF),
                                    shape = RoundedCornerShape(24.dp)
                                )
                        ) {

                            val allModels = GeminiAIEngine.AIModelType.values().toList()
                                .sortedBy { getPlanLevel(it.requiredPlan) }

                            val visibleModels =
                                if (showAllModels) allModels
                                else allModels.take(2)

                            visibleModels.forEach { model ->

                                val isSelected = viewModel2.selectedModel == model

                                val canUse = canUseModel(viewModel2.currentPlan, model)

                                DropdownMenuItem(
                                    text = {
                                        Column(
                                            verticalArrangement = Arrangement.Top,
                                            modifier = Modifier
                                                .background(
                                                    if (isSelected) Color(0x1A1E88E5)
                                                    else Color.Transparent,
                                                    RoundedCornerShape(12.dp)
                                                )
                                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                        ) {
                                            Row(
                                                horizontalArrangement = Arrangement.Start,
                                                verticalAlignment = Alignment.Top
                                            ) {
                                                Box(
                                                    modifier = Modifier.width(20.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    when {
                                                        isSelected -> {
                                                            Icon(
                                                                imageVector = Icons.Default.Check,
                                                                contentDescription = null,
                                                                tint = Color(0xFF1E88E5),
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                        }

                                                        !canUse -> {
                                                            Image(
                                                                painter = painterResource(R.drawable.lock),
                                                                contentDescription = null,
                                                                modifier = Modifier.size(11.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    text = "${model.requiredPlan} •",
                                                    color = Color(0xFFCAD8E0),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Normal,
                                                    modifier = Modifier.width(60.dp)
                                                )
                                                Text(
                                                    text = model.displayName(),
                                                    color = MaterialTheme.colorScheme.onBackground,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                            Spacer(Modifier.height(5.dp))
                                            Divider(
                                                color = Color(0xFFCAD8E0).copy(alpha = 0.3f),
                                                thickness = 0.5.dp,
                                                modifier = Modifier.padding(vertical = 4.dp)
                                            )
                                        }
                                    },
                                    onClick = {
                                        if (canUse) {
                                            viewModel2.selectModel(model)
                                            expanded = false
                                        } else {
                                            Toast.makeText(
                                                context,
                                                "قم بترقية باقتك",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                )
                            }
                            if (!showAllModels && allModels.size > 2) {
                                DropdownMenuItem(
                                    text = {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.Center,
                                            horizontalAlignment = Alignment.End
                                        ) {
                                            Text(
                                                text = "...More",
                                                color = MaterialTheme.colorScheme.onBackground,
                                                fontSize = 14.sp,
                                                textAlign = TextAlign.End,
                                                modifier = Modifier.fillMaxWidth(),
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    },
                                    onClick = {
                                        showAllModels = true
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = nameAi,
                        fontSize = nameSize.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Black,
                        modifier = Modifier
                            .background(Color.White, RoundedCornerShape(20.dp))
                            .padding(horizontal = 5.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        painter = painterResource(R.drawable.sound),
                        contentDescription = null,
                        tint = if (viewModel2.isProcessing) Color.Black else Color(
                            0xFFC6D6DF
                        ),
                        modifier = Modifier.size(iconSize)
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Button(
                                onClick = {},
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.Transparent,
                                    contentColor = MaterialTheme.colorScheme.onBackground
                                ),
                                elevation = ButtonDefaults.buttonElevation(
                                    defaultElevation = 0.dp,
                                    pressedElevation = 0.dp
                                ),
                                modifier = Modifier.background(Color.Transparent)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .graphicsLayer {
                                            scaleX = scale
                                            scaleY = scale
                                        }
                                        .border(1.dp, Color(0xFFC6D6DF), RoundedCornerShape(20.dp))
                                        .background(Color.White, RoundedCornerShape(20.dp))
                                        .padding(5.dp)
                                        .clickable { expanded = true },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {

                                    Icon(
                                        painter = painterResource(R.drawable.arrowdrop),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                        tint = Color.Black
                                    )

                                    Text(
                                        text = viewModel2.selectedModel.displayName(),
                                        fontSize = 10.sp,
                                        color = Color.Black,
                                        modifier = Modifier.padding(horizontal = 6.dp)
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = expanded,
                                onDismissRequest = { expanded = false },
                                containerColor = MaterialTheme.colorScheme.background,
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier
                                    .border(
                                        2.dp, Color(0xFFC6D6DF),
                                        shape = RoundedCornerShape(24.dp)
                                    )
                            ) {
                                val allModels = GeminiAIEngine.AIModelType.values().toList()
                                    .sortedBy { getPlanLevel(it.requiredPlan) }

                                val visibleModels =
                                    if (showAllModels) allModels
                                    else allModels.take(2)

                                visibleModels.forEach { model ->

                                    val isSelected = viewModel2.selectedModel == model

                                    val canUse = canUseModel(viewModel2.currentPlan, model)

                                    DropdownMenuItem(
                                        text = {
                                            Column(
                                                verticalArrangement = Arrangement.Top,
                                                modifier = Modifier
                                                    .background(
                                                        if (isSelected) Color(0x1A1E88E5)
                                                        else Color.Transparent,
                                                        RoundedCornerShape(12.dp)
                                                    )
                                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                            ) {
                                                Row(
                                                    horizontalArrangement = Arrangement.Start,
                                                    verticalAlignment = Alignment.Top
                                                ) {
                                                    Box(
                                                        modifier = Modifier.width(20.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        when {
                                                            isSelected -> {
                                                                Icon(
                                                                    imageVector = Icons.Default.Check,
                                                                    contentDescription = null,
                                                                    tint = Color(0xFF1E88E5),
                                                                    modifier = Modifier.size(16.dp)
                                                                )
                                                            }

                                                            !canUse -> {
                                                                Image(
                                                                    painter = painterResource(R.drawable.lock),
                                                                    contentDescription = null,
                                                                    modifier = Modifier.size(11.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(
                                                        text = "${model.requiredPlan} •",
                                                        color = Color(0xFFCAD8E0),
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Normal,
                                                        modifier = Modifier.width(60.dp)
                                                    )
                                                    Text(
                                                        text = model.displayName(),
                                                        color = MaterialTheme.colorScheme.onBackground,
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                }
                                                Spacer(Modifier.height(5.dp))
                                                Divider(
                                                    color = Color(0xFFCAD8E0).copy(alpha = 0.3f),
                                                    thickness = 0.5.dp,
                                                    modifier = Modifier.padding(vertical = 4.dp)
                                                )
                                            }
                                        },
                                        onClick = {
                                            if (canUse) {
                                                viewModel2.selectModel(model)
                                                expanded = false
                                            } else {
                                                Toast.makeText(
                                                    context,
                                                    "قم بترقية باقتك",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp)
                                    )
                                }
                                if (!showAllModels && allModels.size > 2) {
                                    DropdownMenuItem(
                                        text = {
                                            Column(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalArrangement = Arrangement.Center,
                                                horizontalAlignment = Alignment.End
                                            ) {
                                                Text(
                                                    text = "...More",
                                                    color = MaterialTheme.colorScheme.onBackground,
                                                    fontSize = 14.sp,
                                                    textAlign = TextAlign.End,
                                                    modifier = Modifier.fillMaxWidth(),
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        },
                                        onClick = {
                                            showAllModels = true
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${formatNumber(viewModel2.remainingChars)} 💬",
                            fontSize = 12.sp,
                            color = Color.Black,
                            modifier = Modifier
                                .background(Color.White, RoundedCornerShape(20.dp))
                                .padding(5.dp)
                        )
                    }
                }
            }
        }

    }

    // ===================== BOTTOM SHEET =====================
    if (showSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.background
        ) {

            Text(
                text = stringResource(R.string.select_Character),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                color = MaterialTheme.colorScheme.onBackground
            )

            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {

                val avatarList = remember { AvatarType.values().toList() }

                avatarList.forEach { type ->

                    val isSelected = avatar == type

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) Color(0xFFE3F2FD) else Color.Transparent,
                        tonalElevation = if (isSelected) 2.dp else 0.dp,
                        onClick = {
                            if (avatar != type) {
                                viewModel.changeAvatar(type)
                                viewModel2.applyAvatarVoiceAndDialect()
                                viewModel2.updateAiName(context.getString(type.label))
                                tts.setVoice(type.isFemale)
                                viewModel2.clearChat()
                            }
                            showSheet = false
                        }
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {

                            Image(
                                painter = painterResource(id = getAvatarImage(type)),
                                contentDescription = null,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                            )

                            Spacer(modifier = Modifier.width(12.dp))

                            Column {
                                Text(
                                    text = stringResource(id = type.label),
                                    fontSize = 16.sp,
                                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    color = if (isSelected) Color(0xFF1E88E5) else MaterialTheme.colorScheme.onBackground
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = stringResource(id = type.label2),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = if (isSelected) Color(0xFF1E88E5) else Color(0xFF7598AD)
                                )
                            }
                            Spacer(modifier = Modifier.width(5.dp))
                            if (isSelected) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = Color(0xFF1E88E5),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

fun getPlanLevel(plan: String): Int {
    return when (plan.lowercase()) {
        "free" -> 0
        "lite" -> 1
        "basic" -> 2
        "premium" -> 3
        else -> 0
    }
}

fun canUseModel(userPlan: String, model: GeminiAIEngine.AIModelType): Boolean {
    return getPlanLevel(userPlan) >= getPlanLevel(model.requiredPlan)
}

fun GeminiAIEngine.AIModelType.displayName(): String {
    return when (this) {
        GeminiAIEngine.AIModelType.Gemini_3_Flash_Free -> "Snappy Friend"
        GeminiAIEngine.AIModelType.GPT_4o_Mini_Free -> "Snappy Think"
        GeminiAIEngine.AIModelType.Gemini_3_Flash_Lite -> "Snappy Friend"
        GeminiAIEngine.AIModelType.GPT_4o_Mini_Lite -> "Snappy Think"
        GeminiAIEngine.AIModelType.Gemini_3_Flash_Basic -> "Snappy Friend"
        GeminiAIEngine.AIModelType.GPT_5_Mini_Basic -> "Snappy Think"
        GeminiAIEngine.AIModelType.Gemini_3_pro -> "Snappy Friend"
        GeminiAIEngine.AIModelType.GPT_5_Standard -> "Snappy Think"
    }
}

fun getAvatarImage(type: AvatarType): Int {
    return when (type) {
        AvatarType.Ahmed -> R.drawable.adam
        AvatarType.Bella -> R.drawable.bella
        AvatarType.Chloe -> R.drawable.chloe
        AvatarType.Finn -> R.drawable.finn
        AvatarType.Lara -> R.drawable.lara
        AvatarType.Leo -> R.drawable.leo
        AvatarType.Lily -> R.drawable.lily
        AvatarType.Mimi -> R.drawable.mimi
        AvatarType.Tia -> R.drawable.tia
        AvatarType.Yazan -> R.drawable.yazan
        AvatarType.Yusef -> R.drawable.yusef
    }
}

class AvatarViewModelFactory(
    private val dao: SettingsDao
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(AvatarViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return AvatarViewModel(dao) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}

@Composable
fun PromoBanner(
    promoType: PromoType,
    onClick: () -> Unit,
    doneClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (promoType) {
        PromoType.UPGRADE -> UpgradePromoBanner(
            onGetStartedClick = onClick,
            modifier = modifier,
            doneClick = doneClick
        )

        PromoType.DONATION -> DonationPromoBanner(
            onClick = onClick,
            modifier = modifier
        )
    }
}

@Composable
private fun UpgradePromoBanner(
    onGetStartedClick: () -> Unit,
    doneClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .width(200.dp)
            .clip(RoundedCornerShape(bottomEnd = 18.dp, bottomStart = 18.dp))
            .background(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF6C5BFF),
                        Color(0xFF8F88FF)
                    )
                )
            )
            .padding(horizontal = 24.dp, vertical = 12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = "upgrade to premium now",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 15.sp
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "X",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.clickable { doneClick() }
                )
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFA79EFF))
                        .clickable { onGetStartedClick() }
                        .padding(horizontal = 22.dp, vertical = 10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowForward,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = " Get started ",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DonationPromoBanner(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF6C5BFF),
                        Color(0xFF7F73FF)
                    )
                )
            )
            .clickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            text = "donation",
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.width(4.dp))

        Text(
            text = "❤️",
            fontSize = 14.sp
        )
    }
}

@Composable
fun HomeTopSection(
    navController: NavController,
    isPremiumUser: Boolean
) {
    val context = LocalContext.current
    var promoToShow by rememberSaveable { mutableStateOf<PromoType?>(null) }
    var dismissed by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(isPremiumUser) {
        if (!dismissed) {
            promoToShow = PromoManager.getPromoToShow(
                context = context,
                isPremiumUser = isPremiumUser
            )
        }
    }

    if (promoToShow != null && !dismissed) {
        PromoBanner(
            promoType = promoToShow!!,
            onClick = {
                when (promoToShow) {
                    PromoType.UPGRADE -> navController.navigate("planScreen")
                    PromoType.DONATION -> navController.navigate("settingScreen")
                    null -> Unit
                }
            },
            doneClick = {
                dismissed = true
                promoToShow = null
            }
        )
    }
}

fun formatTime(timeMillis: Long): String {
    val sdf = SimpleDateFormat("dd MMM yyyy - hh:mm a", Locale.getDefault())
    return sdf.format(Date(timeMillis))
}

fun formatNumber(count: Long): String {
    return when {
        count >= 1_000_000 -> {
            val value = count / 1_000_000.0
            if (value % 1 == 0.0) "${value.toInt()}M"
            else String.format("%.1fM", value)
        }

        count >= 1_000 -> {
            val value = count / 1_000.0
            if (value % 1 == 0.0) "${value.toInt()}K"
            else String.format("%.1fK", value)
        }

        else -> count.toString()
    }
}
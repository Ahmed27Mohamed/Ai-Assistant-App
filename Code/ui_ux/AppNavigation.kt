

@RequiresApi(Build.VERSION_CODES.S)
@Composable
fun AppNavigation() {
    val navController = rememberNavController()
    val viewModel: ChatViewModel = viewModel()
    val context = LocalContext.current
    val application = context.applicationContext as Application
    val database = remember {
        AppDatabase.getDatabase(application)
    }
    val profileFactory = remember {
        ProfileViewModelFactory(
            application = application,
            dao = database.settingsDao()
        )
    }
    val profileViewModel: ProfileViewModel = viewModel(factory = profileFactory)

    NavHost(
        navController = navController,
        startDestination = "splash",
        modifier = Modifier.background(Color(0xFF0F172A)),
        enterTransition = {
            // تأثير الدخول للشاشة الجديدة
            slideInHorizontally(
                initialOffsetX = { fullWidth -> fullWidth },
                animationSpec = tween(300)
            ) + fadeIn(animationSpec = tween(300))
        },
        exitTransition = {
            // تأثير الخروج للشاشة الحالية
            slideOutHorizontally(
                targetOffsetX = { fullWidth -> -fullWidth },
                animationSpec = tween(300)
            ) + fadeOut(animationSpec = tween(300))
        },
        popEnterTransition = {
            // عند العودة (back) للشاشة السابقة
            slideInHorizontally(
                initialOffsetX = { fullWidth -> -fullWidth },
                animationSpec = tween(300)
            ) + fadeIn(animationSpec = tween(300))
        },
        popExitTransition = {
            // عند الخروج بالعودة (back)
            slideOutHorizontally(
                targetOffsetX = { fullWidth -> fullWidth },
                animationSpec = tween(300)
            ) + fadeOut(animationSpec = tween(300))
        }
    ) {
        composable("splash") {
            SplashScreen(navController)
        }
        composable("brainScreen") {
            BrainScreen(navController, viewModel)
        }
        composable("user_name_photo") {
            SnappyProfileScreen(navController, viewModel, profileViewModel)
        }
        composable("login") {
            LoginScreen(navController)
        }
        composable("signup") { SignUpScreen(navController) }
        composable("mainScreen") {
            MainScreen(viewModel = viewModel, viewModelProfile = profileViewModel, navController = navController, conversationId = null)
        }
        composable("settingScreen") {
            SettingsScreen(viewModel = viewModel, navController = navController, viewModelProfile = profileViewModel)
        }
        composable("planScreen") {
            PlanScreen(navController = navController)
        }
        composable("chat/{conversationId}") { backStackEntry ->
            val conversationId = backStackEntry.arguments?.getString("conversationId")
            MainScreen(viewModel = viewModel, conversationId = conversationId, navController = navController, viewModelProfile = profileViewModel)
        }
    }
}
data class ProfileUiState(
    val imagePath: String? = null
)

open class ProfileViewModel(
    application: Application,
    private val dao: SettingsDao
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    init {
        observeProfile()
    }

    private fun observeProfile() {
        viewModelScope.launch {
            dao.getProfile().collect { profile ->
                _uiState.update {
                    it.copy(imagePath = profile?.profileImagePath)
                }
            }
        }
    }

    fun saveSelectedImage(uri: Uri) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            val savedPath = copyImageToInternalStorage(context, uri)

            if (savedPath != null) {
                dao.saveProfile(
                    UserProfileEntity(
                        id = 1,
                        profileImagePath = savedPath
                    )
                )
            }
        }
    }

    private fun copyImageToInternalStorage(context: Context, uri: Uri): String? {
        return try {
            val inputStream = context.contentResolver.openInputStream(uri) ?: return null

            val directory = File(context.filesDir, "profile_images")
            if (!directory.exists()) {
                directory.mkdirs()
            }

            val file = File(directory, "user_profile.jpg")

            inputStream.use { input ->
                file.outputStream().use { output ->
                    input.copyTo(output)
                }
            }

            file.absolutePath
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}

class ProfileViewModelFactory(
    private val application: Application,
    private val dao: SettingsDao
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(ProfileViewModel::class.java)) {
            return ProfileViewModel(application, dao) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
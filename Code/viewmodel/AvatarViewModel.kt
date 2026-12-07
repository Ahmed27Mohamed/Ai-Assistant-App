class AvatarViewModel(private val dao: SettingsDao) : ViewModel() {

    var avatarType by mutableStateOf(AvatarType.Ahmed)
        private set

    init {
        viewModelScope.launch {
            dao.getSettings()?.let {
                runCatching {
                    avatarType = AvatarType.valueOf(it.avatarType)
                }
            }
        }
    }

    fun changeAvatar(type: AvatarType) {
        avatarType = type

        viewModelScope.launch {
            val current = dao.getSettings() ?: SettingsEntity(avatarType = AvatarType.Ahmed.name)
            dao.saveSettings(
                current.copy(
                    avatarType = type.name
                )
            )
        }
    }

}


@Dao
interface SettingsDao {

    @Query("SELECT * FROM settings WHERE id = 1")
    suspend fun getSettings(): SettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSettings(settings: SettingsEntity)

    @Query("SELECT * FROM name_ai WHERE id = 1")
    suspend fun getNameAi(): NameAiEntity?

    @Query("SELECT * FROM name_user WHERE id = 1")
    suspend fun getNameUser(): NameUserEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveNameUser(settings: NameUserEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveNameAi(settings: NameAiEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveProfile(profile: UserProfileEntity)

    @Query("SELECT * FROM user_profile WHERE id = 1")
    fun getProfile(): Flow<UserProfileEntity?>

    @Query("SELECT * FROM user_profile WHERE id = 1")
    suspend fun getProfileOnce(): UserProfileEntity?
}
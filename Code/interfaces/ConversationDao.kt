

@Dao
interface ConversationDao {

    @Query("SELECT * FROM conversations ORDER BY timestamp DESC")
    fun getAll(): Flow<List<ConversationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(conversation: ConversationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(conversations: List<ConversationEntity>)

    @Update
    suspend fun update(conversation: ConversationEntity)

    @Delete
    suspend fun delete(conversation: ConversationEntity)

    @Query("SELECT id FROM conversations ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getLatestConversationIds(limit: Int): List<String>

    @Query("""
        SELECT id FROM conversations
        WHERE id NOT IN (
            SELECT id FROM conversations ORDER BY timestamp DESC LIMIT :limit
        )
    """)
    suspend fun getOldConversationIds(limit: Int): List<String>

    @Query("DELETE FROM conversations WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("SELECT * FROM conversations WHERE id = :id")
    suspend fun getById(id: String): ConversationEntity?
}

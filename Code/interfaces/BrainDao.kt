

@Dao
interface BrainDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConversation(
        item: BrainConversationEntity
    )

    @Query("""SELECT * FROM brain_conversations ORDER BY createdAt DESC""")
    fun getAllConversationsFlow(): Flow<List<BrainConversationEntity>>

    @Query("SELECT COUNT(*) FROM brain_conversations")
    suspend fun getConversationCount(): Int

    @Query("DELETE FROM brain_conversations WHERE id = :brainId")
    suspend fun deleteConversation(
        brainId: String
    )

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessages(
        items: List<BrainMessageEntity>
    )

    @Query("""
        SELECT * FROM brain_messages
        WHERE brainId = :brainId
        ORDER BY timestamp ASC
    """)
    suspend fun getMessagesByBrainId(
        brainId: String
    ): List<BrainMessageEntity>

    @Query("""
        DELETE FROM brain_messages
        WHERE brainId = :brainId
    """)
    suspend fun deleteMessagesByBrainId(
        brainId: String
    )

    @Query("""
        SELECT * FROM brain_messages
        WHERE isUser = 1
    """)
    suspend fun getAllUserMessages(): List<BrainMessageEntity>

    @Query("""
        SELECT * FROM brain_messages
        WHERE brainId = :brainId
        AND timestamp > :timestamp
        AND isUser = 0
        ORDER BY timestamp ASC
        LIMIT 1
    """)
    suspend fun getNextAiReply(
        brainId: String,
        timestamp: Long
    ): BrainMessageEntity?

    @Query("DELETE FROM brain_messages")
    suspend fun clearAllMessages()

    @Query("DELETE FROM brain_conversations")
    suspend fun clearAllConversations()
}
class FirebaseChatRepository {

    private fun db() = FirebaseDatabase.getInstance().reference

    fun upsertConversation(uid: String, conv: FirebaseConversation) {
        db().child("users").child(uid)
            .child("conversations").child(conv.id)
            .setValue(conv)
    }

    fun pushMessage(uid: String, msg: FirebaseMessage) {
        db().child("users").child(uid)
            .child("messages").child(msg.conversationId)
            .child(msg.id)
            .setValue(msg)
    }

    fun loadConversationMessages(
        uid: String,
        conversationId: String,
        onDone: (List<FirebaseMessage>) -> Unit,
        onError: (String) -> Unit = {}
    ) {
        db().child("users").child(uid)
            .child("messages").child(conversationId)
            .orderByChild("timestamp")
            .get()
            .addOnSuccessListener { snap ->
                val list = snap.children.mapNotNull { it.getValue(FirebaseMessage::class.java) }
                onDone(list)
            }
            .addOnFailureListener { e ->
                onError(e.message ?: "Firebase error")
            }
    }

    fun loadMessages(
        conversationId: String,
        limit: Int = 200, // تقدر تقلل/تزود
        onDone: (List<FirebaseMessage>) -> Unit,
        onError: (String) -> Unit = {}
    ) {
        db().child("messages").child(conversationId)
            .orderByChild("timestamp")
            .limitToLast(limit)
            .get()
            .addOnSuccessListener { snap ->
                val list = snap.children.mapNotNull { it.getValue(FirebaseMessage::class.java) }
                    .sortedBy { it.timestamp } // ASC زي Room
                onDone(list)
            }
            .addOnFailureListener { e -> onError(e.message ?: "Firebase error") }
    }

    fun loadLastConversations(
        uid: String,
        limit: Int = 10,
        onDone: (List<FirebaseConversation>) -> Unit,
        onError: (String) -> Unit = {}
    ) {
        db().child("users").child(uid).child("conversations")
            .orderByChild("timestamp")
            .limitToLast(limit)
            .get()
            .addOnSuccessListener { snap ->
                val list = snap.children.mapNotNull { it.getValue(FirebaseConversation::class.java) }
                    .sortedByDescending { it.timestamp }
                onDone(list)
            }
            .addOnFailureListener { e -> onError(e.message ?: "Firebase error") }
    }

    fun deleteConversation(uid: String, conversationId: String) {
        val updates = hashMapOf<String, Any?>(
            "users/$uid/conversations/$conversationId" to null,
            "users/$uid/messages/$conversationId" to null
        )

        db().updateChildren(updates)
    }

    fun pruneToLast10(uid: String, limit: Int = 10) {
        val ref = db()
        val convRef = ref.child("users").child(uid).child("conversations")

        convRef.orderByChild("timestamp")
            .get()
            .addOnSuccessListener { snapshot ->
                val all = snapshot.children.toList()
                val extra = all.size - limit
                if (extra <= 0) return@addOnSuccessListener

                val toDeleteIds = all.take(extra).mapNotNull { it.key }
                if (toDeleteIds.isEmpty()) return@addOnSuccessListener

                val updates = hashMapOf<String, Any?>()
                toDeleteIds.forEach { convId ->
                    updates["users/$uid/conversations/$convId"] = null
                    updates["users/$uid/messages/$convId"] = null
                }

                ref.updateChildren(updates)
            }
    }
}
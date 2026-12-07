

class UserMemoryRepository(
    private val auth: FirebaseAuth,
    private val db: FirebaseDatabase
) {

    private fun userRef() =
        db.reference.child("users").child(auth.currentUser?.uid ?: "NO_UID")

    suspend fun updateNameIfEmpty(newName: String) {
        val ref = userRef()
        val snap = ref.child("name").get().await()
        val current = snap.getValue(String::class.java).orEmpty()
        if (current.isBlank()) {
            ref.updateChildren(
                mapOf(
                    "name" to newName.trim(),
                    "updatedAt" to System.currentTimeMillis()
                )
            ).await()
        }
    }

    suspend fun updateLocation(governorate: String?, area: String?) {
        val updates = mutableMapOf<String, Any>(
            "updatedAt" to System.currentTimeMillis()
        )
        if (!governorate.isNullOrBlank()) updates["governorate"] = governorate.trim()
        if (!area.isNullOrBlank()) updates["area"] = area.trim()

        userRef().updateChildren(updates).await()
    }

    // interests كـ Map: interests/{key}=true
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
            name = name,
            governorate = governorate,
            area = area,
            interests = interests
        )
    }

    private fun normalizeKey(value: String): String {
        // key safe for firebase paths
        return value.lowercase()
            .replace(" ", "_")
            .replace("/", "_")
            .replace(".", "_")
            .take(40)
    }
}

data class UserMemory(
    val name: String = "",
    val governorate: String = "",
    val area: String = "",
    val interests: List<String> = emptyList()
)
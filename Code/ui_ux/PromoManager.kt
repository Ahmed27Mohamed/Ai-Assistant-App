enum class PromoType {
    UPGRADE,
    DONATION
}

object PromoManager {

    private const val PREFS_NAME = "promo_prefs"
    private const val KEY_LAST_SHOWN_AT = "last_shown_at"
    private const val KEY_LAST_TYPE = "last_type"
    private const val COOLDOWN_MILLIS = 1 * 60 * 60 * 1000L

    fun getPromoToShow(
        context: Context,
        isPremiumUser: Boolean
    ): PromoType? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastShownAt = prefs.getLong(KEY_LAST_SHOWN_AT, 0L)
        val now = System.currentTimeMillis()

        if (now - lastShownAt < COOLDOWN_MILLIS) return null

        val lastType = prefs.getString(KEY_LAST_TYPE, null)

        val nextType = when {
            isPremiumUser -> PromoType.DONATION
            lastType == PromoType.UPGRADE.name -> PromoType.DONATION
            lastType == PromoType.DONATION.name -> PromoType.UPGRADE
            else -> {
                if (Random.nextBoolean()) PromoType.UPGRADE else PromoType.DONATION
            }
        }

        prefs.edit()
            .putLong(KEY_LAST_SHOWN_AT, now)
            .putString(KEY_LAST_TYPE, nextType.name)
            .apply()

        return nextType
    }
}
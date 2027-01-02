package sharemarketking.app.profile

import android.content.Context
import java.util.UUID

/**
 * Temporary on-device profile store.
 *
 * This deliberately does not pretend to authenticate a player or sync identities
 * between devices. Replace/compose it with the Supabase-backed repository when
 * the backend is provisioned; keep the PlayerProfile model and UI unchanged.
 */
class LocalPlayerProfileRepository(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE
    )

    fun getOrCreate(): PlayerProfile {
        val playerId = preferences.getString(KEY_PLAYER_ID, null) ?: UUID.randomUUID().toString().also {
            preferences.edit().putString(KEY_PLAYER_ID, it).apply()
        }
        return PlayerProfile(
            playerId = playerId,
            displayName = preferences.getString(KEY_DISPLAY_NAME, null) ?: "Player",
            avatarId = preferences.getString(KEY_AVATAR_ID, null) ?: DEFAULT_AVATAR_ID
        )
    }

    fun hasCompletedSetup(): Boolean = preferences.getBoolean(KEY_PROFILE_SETUP_COMPLETE, false)

    fun save(profile: PlayerProfile) {
        preferences.edit()
            .putString(KEY_PLAYER_ID, profile.playerId)
            .putString(KEY_DISPLAY_NAME, profile.displayName.trim().take(MAX_DISPLAY_NAME_LENGTH).ifBlank { "Player" })
            .putString(KEY_AVATAR_ID, profile.avatarId)
            .putBoolean(KEY_PROFILE_SETUP_COMPLETE, true)
            .apply()
    }

    companion object {
        const val MAX_DISPLAY_NAME_LENGTH = 24
        const val DEFAULT_AVATAR_ID = "crown"
        private const val PREFERENCES_NAME = "share_market_king_player_profile_v1"
        private const val KEY_PLAYER_ID = "player_id"
        private const val KEY_DISPLAY_NAME = "display_name"
        private const val KEY_AVATAR_ID = "avatar_id"
        private const val KEY_PROFILE_SETUP_COMPLETE = "profile_setup_complete"
    }
}

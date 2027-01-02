package sharemarketking.app.profile

/**
 * App-level player identity. The local profile ID is generated once on this device.
 * A future authenticated backend will bind it to a server-issued account identity.
 */
data class PlayerProfile(
    val playerId: String,
    val displayName: String,
    val avatarId: String,
    val photoUrl: String? = null,
    val email: String? = null,
    val authProvider: AuthProvider = AuthProvider.LOCAL
)

enum class AuthProvider { LOCAL, GOOGLE, EMAIL }

/** Result contract for a real authentication adapter (Supabase will implement this later). */
sealed interface PlayerAuthResult {
    data class SignedIn(val profile: PlayerProfile) : PlayerAuthResult
    data class Failed(val message: String) : PlayerAuthResult
    data object NotConfigured : PlayerAuthResult
}

interface PlayerAuthRepository {
    suspend fun signInWithGoogle(): PlayerAuthResult
    suspend fun signInWithEmail(email: String, password: String): PlayerAuthResult
    suspend fun registerWithEmail(email: String, password: String): PlayerAuthResult
    suspend fun sendPasswordRecovery(email: String): PlayerAuthResult
    suspend fun signOut(): PlayerAuthResult
}

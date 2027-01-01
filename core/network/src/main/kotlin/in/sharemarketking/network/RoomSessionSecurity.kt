package sharemarketking.network

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Per-player invitation material. The secret is shared out-of-band (for example in
 * a QR code) and is never sent over the transport connection.
 */
data class RoomCredential(
    val roomId: String,
    val playerId: String,
    val secret: ByteArray
) {
    init {
        require(roomId.isNotBlank())
        require(playerId.isNotBlank())
        require(secret.size >= SECRET_BYTES)
    }

    /** URL-safe invite payload suitable for a QR code or private invite link. */
    fun encodeInvite(): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        return listOf(
            encoder.encodeToString(roomId.toByteArray(StandardCharsets.UTF_8)),
            encoder.encodeToString(playerId.toByteArray(StandardCharsets.UTF_8)),
            encoder.encodeToString(secret)
        ).joinToString(".")
    }

    companion object {
        const val SECRET_BYTES = 32

        fun create(roomId: String, playerId: String, random: SecureRandom = SecureRandom()): RoomCredential {
            val secret = ByteArray(SECRET_BYTES).also(random::nextBytes)
            return RoomCredential(roomId, playerId, secret)
        }

        fun newRoomId(): String = UUID.randomUUID().toString()

        fun decodeInvite(encoded: String): RoomCredential {
            val parts = encoded.split(".")
            require(parts.size == 3) { "Invalid room invitation." }
            val decoder = Base64.getUrlDecoder()
            return RoomCredential(
                String(decoder.decode(parts[0]), StandardCharsets.UTF_8),
                String(decoder.decode(parts[1]), StandardCharsets.UTF_8),
                decoder.decode(parts[2])
            )
        }
    }
}

/** Fresh host challenge. A challenge is valid for one use and a short time only. */
data class RoomChallenge(
    val roomId: String,
    val playerId: String,
    val nonce: String,
    val issuedAtMillis: Long
)

/** A proof is an HMAC over the room, player and one-time challenge nonce. */
object RoomProof {
    fun create(credential: RoomCredential, challenge: RoomChallenge): String {
        require(credential.roomId == challenge.roomId && credential.playerId == challenge.playerId)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(credential.secret, "HmacSHA256"))
        val bytes = mac.doFinal(canonical(challenge))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    internal fun canonical(challenge: RoomChallenge): ByteArray =
        "share-market-king/session/v1\u0000${challenge.roomId}\u0000${challenge.playerId}\u0000${challenge.nonce}\u0000${challenge.issuedAtMillis}"
            .toByteArray(StandardCharsets.UTF_8)
}

/**
 * Host-side authentication authority. The caller must bind the returned player ID
 * to the socket and ignore any actor ID supplied in subsequent command payloads.
 */
class RoomAuthenticator(
    private val roomId: String,
    credentials: Collection<RoomCredential>,
    private val random: SecureRandom = SecureRandom(),
    private val challengeTtlMillis: Long = DEFAULT_CHALLENGE_TTL_MILLIS
) {
    private val credentialsByPlayer = credentials.associateBy { it.playerId }
    private val issuedNonces = mutableMapOf<String, Long>()

    init {
        require(roomId.isNotBlank())
        require(credentialsByPlayer.size == credentials.size) { "Duplicate player credentials." }
        require(credentials.all { it.roomId == roomId }) { "Credential belongs to another room." }
        require(challengeTtlMillis in 1..MAX_CHALLENGE_TTL_MILLIS)
    }

    @Synchronized
    fun issueChallenge(playerId: String, nowMillis: Long): RoomChallenge {
        require(credentialsByPlayer.containsKey(playerId)) { "Player is not invited to this room." }
        val nonceBytes = ByteArray(24).also(random::nextBytes)
        val nonce = Base64.getUrlEncoder().withoutPadding().encodeToString(nonceBytes)
        issuedNonces[nonce] = nowMillis
        pruneExpired(nowMillis)
        return RoomChallenge(roomId, playerId, nonce, nowMillis)
    }

    /** Returns the authenticated player ID, or null for any invalid/replayed proof. */
    @Synchronized
    fun authenticate(challenge: RoomChallenge, proof: String, nowMillis: Long): String? {
        val issuedAt = issuedNonces.remove(challenge.nonce) ?: return null
        if (challenge.roomId != roomId || issuedAt != challenge.issuedAtMillis) return null
        if (nowMillis < issuedAt || nowMillis - issuedAt > challengeTtlMillis) return null
        val credential = credentialsByPlayer[challenge.playerId] ?: return null
        val expected = RoomProof.create(credential, challenge)
        val expectedBytes = runCatching { Base64.getUrlDecoder().decode(expected) }.getOrNull() ?: return null
        val suppliedBytes = runCatching { Base64.getUrlDecoder().decode(proof) }.getOrNull() ?: return null
        return challenge.playerId.takeIf { MessageDigest.isEqual(expectedBytes, suppliedBytes) }
    }

    private fun pruneExpired(nowMillis: Long) {
        issuedNonces.entries.removeAll { (_, issuedAt) ->
            nowMillis < issuedAt || nowMillis - issuedAt > challengeTtlMillis
        }
    }

    companion object {
        const val DEFAULT_CHALLENGE_TTL_MILLIS = 30_000L
        const val MAX_CHALLENGE_TTL_MILLIS = 60_000L
    }
}

/**
 * Tracks temporary disconnections without mutating game state. The host coordinator
 * must turn an expired active player's pending action into the existing Pass command.
 */
class ReconnectWindow(
    private val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS
) {
    private val disconnectedAt = linkedMapOf<String, Long>()
    private val expiredPlayers = mutableSetOf<String>()

    init {
        require(timeoutMillis > 0)
    }

    @Synchronized
    fun markDisconnected(playerId: String, nowMillis: Long) {
        require(playerId.isNotBlank())
        disconnectedAt.putIfAbsent(playerId, nowMillis)
    }

    /** True only when the player resumes strictly before the timeout expires. */
    @Synchronized
    fun reconnect(playerId: String, nowMillis: Long): Boolean {
        if (playerId in expiredPlayers) return false
        val since = disconnectedAt[playerId] ?: return true
        if (nowMillis < since || nowMillis - since >= timeoutMillis) return false
        disconnectedAt.remove(playerId)
        return true
    }

    /** Returns each newly expired player once; callers decide whether that player is active. */
    @Synchronized
    fun expire(nowMillis: Long): List<String> {
        val expired = disconnectedAt.filterValues { since ->
            nowMillis >= since && nowMillis - since >= timeoutMillis
        }.keys.toList()
        expired.forEach {
            disconnectedAt.remove(it)
            expiredPlayers.add(it)
        }
        return expired
    }

    @Synchronized
    fun isDisconnected(playerId: String): Boolean = playerId in disconnectedAt

    companion object {
        const val DEFAULT_TIMEOUT_MILLIS = 60_000L
    }
}

package sharemarketking.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoomSessionSecurityTest {
    @Test
    fun inviteRoundTripsWithoutChangingCredential() {
        val original = RoomCredential.create("room-1", "player-2")
        val decoded = RoomCredential.decodeInvite(original.encodeInvite())

        assertEquals(original.roomId, decoded.roomId)
        assertEquals(original.playerId, decoded.playerId)
        assertTrue(original.secret.contentEquals(decoded.secret))
    }

    @Test
    fun validProofAuthenticatesOnlyTheInvitedPlayer() {
        val credential = RoomCredential.create("room-1", "player-2")
        val host = RoomAuthenticator("room-1", listOf(credential))
        val challenge = host.issueChallenge("player-2", 1_000)
        val proof = RoomProof.create(credential, challenge)

        assertEquals("player-2", host.authenticate(challenge, proof, 1_001))
    }

    @Test
    fun challengeCannotBeReplayed() {
        val credential = RoomCredential.create("room-1", "player-2")
        val host = RoomAuthenticator("room-1", listOf(credential))
        val challenge = host.issueChallenge("player-2", 1_000)
        val proof = RoomProof.create(credential, challenge)

        assertEquals("player-2", host.authenticate(challenge, proof, 1_001))
        assertNull(host.authenticate(challenge, proof, 1_002))
    }

    @Test
    fun invalidSecretAndExpiredChallengeAreRejected() {
        val invited = RoomCredential.create("room-1", "player-2")
        val attacker = RoomCredential.create("room-1", "player-2")
        val host = RoomAuthenticator("room-1", listOf(invited))
        val invalidChallenge = host.issueChallenge("player-2", 1_000)
        val invalidProof = RoomProof.create(attacker, invalidChallenge)
        assertNull(host.authenticate(invalidChallenge, invalidProof, 1_001))

        val expiredChallenge = host.issueChallenge("player-2", 2_000)
        val expiredProof = RoomProof.create(invited, expiredChallenge)
        assertNull(host.authenticate(expiredChallenge, expiredProof, 32_001))
    }

    @Test
    fun challengeIsBoundToRoomAndPlayer() {
        val credential = RoomCredential.create("room-1", "player-2")
        val host = RoomAuthenticator("room-1", listOf(credential))
        val challenge = host.issueChallenge("player-2", 1_000)
        val proof = RoomProof.create(credential, challenge)

        assertNull(host.authenticate(challenge.copy(playerId = "player-3"), proof, 1_001))
        assertNull(host.authenticate(challenge.copy(roomId = "room-else"), proof, 1_001))
    }

    @Test
    fun reconnectWindowHonoursSixtySecondTimeoutAndExpiresOnce() {
        val window = ReconnectWindow()
        window.markDisconnected("player-2", 10_000)

        assertTrue(window.reconnect("player-2", 69_999))
        assertFalse(window.isDisconnected("player-2"))

        window.markDisconnected("player-2", 20_000)
        assertEquals(listOf("player-2"), window.expire(80_000))
        assertTrue(window.expire(80_001).isEmpty())
        assertFalse(window.reconnect("player-2", 80_001))
    }

    @Test
    fun reconnectAtOrAfterTimeoutIsNotAccepted() {
        val window = ReconnectWindow()
        window.markDisconnected("player-2", 0)

        assertFalse(window.reconnect("player-2", 60_000))
        assertEquals(listOf("player-2"), window.expire(60_000))
    }
}

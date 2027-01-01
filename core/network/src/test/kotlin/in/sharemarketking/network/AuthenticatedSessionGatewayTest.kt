package sharemarketking.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import sharemarketking.game.GameCommand
import sharemarketking.game.GameEngine
import sharemarketking.game.GameState
import sharemarketking.game.MarketCardDecks
import sharemarketking.game.PlayerId
import sharemarketking.game.PlayerState

class AuthenticatedSessionGatewayTest {
    private fun startedState(): GameState {
        val players = listOf(
            PlayerState(PlayerId("p1"), cash = 700, displayName = "One"),
            PlayerState(PlayerId("p2"), cash = 300, displayName = "Two")
        )
        return GameEngine.startMixedGame(
            GameState(players = players, startingPlayerIndex = 0),
            MarketCardDecks.mixedCardInstances(players.size).shuffled()
        )
    }

    private fun credentials() = listOf(
        RoomCredential.create("room-1", "p1"),
        RoomCredential.create("room-1", "p2")
    )

    @Test
    fun unauthenticatedConnectionCannotSubmitCommands() {
        val session = HostSession(startedState())
        val gateway = AuthenticatedSessionGateway(session, "room-1", credentials())

        val reply = gateway.submit("socket-1", "cmd-1", GameCommand.Pass)

        assertFalse(reply.accepted)
        assertEquals("UNAUTHENTICATED_CONNECTION", reply.rejectionCode)
        assertEquals(0L, session.currentRevision())
    }

    @Test
    fun authenticatedSocketIsBoundToItsPlayerAndGetsOnlyItsPrivateView() {
        val state = startedState()
        val session = HostSession(state)
        val credentials = credentials()
        val gateway = AuthenticatedSessionGateway(session, "room-1", credentials)
        val p2 = credentials.first { it.playerId == "p2" }
        val challenge = gateway.issueChallenge("socket-p2", "p2", 1_000)
        val snapshot = gateway.authenticate("socket-p2", RoomProof.create(p2, challenge), 1_001)

        assertNotNull(snapshot)
        assertEquals(PlayerId("p2"), snapshot.playerId)
        assertEquals(300, snapshot.playerView.ownPortfolio.cash)
        assertEquals(PlayerId("p2"), snapshot.playerView.viewerId)

        val rejected = gateway.submit("socket-p2", "cmd-2", GameCommand.Pass)
        assertFalse(rejected.accepted)
        assertEquals("NOT_YOUR_TURN_OR_ROLE", rejected.rejectionCode)
        assertEquals(0L, session.currentRevision())
    }

    @Test
    fun challengeCannotAuthenticateAnotherSocketOrBeReused() {
        val session = HostSession(startedState())
        val credentials = credentials()
        val gateway = AuthenticatedSessionGateway(session, "room-1", credentials)
        val p1 = credentials.first { it.playerId == "p1" }
        val challenge = gateway.issueChallenge("socket-a", "p1", 1_000)
        val proof = RoomProof.create(p1, challenge)

        assertNull(gateway.authenticate("socket-b", proof, 1_001))
        assertNotNull(gateway.authenticate("socket-a", proof, 1_001))
        assertNull(gateway.authenticate("socket-a", proof, 1_002))
    }

    @Test
    fun disconnectedActivePlayerIsAutomaticallyPassedAfterSixtySeconds() {
        val state = startedState()
        val session = HostSession(state)
        val credentials = credentials()
        val gateway = AuthenticatedSessionGateway(session, "room-1", credentials)
        val p1 = credentials.first { it.playerId == "p1" }
        val challenge = gateway.issueChallenge("socket-p1", "p1", 1_000)
        assertNotNull(gateway.authenticate("socket-p1", RoomProof.create(p1, challenge), 1_001))

        gateway.disconnect("socket-p1", 2_000)
        assertTrue(gateway.expireDisconnectedPlayers(61_999).isEmpty())
        assertEquals(0L, session.currentRevision())

        assertEquals(listOf(PlayerId("p1")), gateway.expireDisconnectedPlayers(62_000))
        assertEquals(1L, session.currentRevision())
        assertEquals(PlayerId("p2"), session.viewFor(PlayerId("p2")).activePlayerId)
        assertFalse(gateway.isAuthenticated("socket-p1"))
    }

    @Test
    fun expiredPlayerCannotReconnectButPlayerCanReconnectWithinWindow() {
        val session = HostSession(startedState())
        val credentials = credentials()
        val gateway = AuthenticatedSessionGateway(session, "room-1", credentials)
        val p2 = credentials.first { it.playerId == "p2" }

        val firstChallenge = gateway.issueChallenge("socket-old", "p2", 1_000)
        assertNotNull(gateway.authenticate("socket-old", RoomProof.create(p2, firstChallenge), 1_001))
        gateway.disconnect("socket-old", 2_000)

        val reconnectChallenge = gateway.issueChallenge("socket-new", "p2", 61_000)
        assertNotNull(gateway.authenticate("socket-new", RoomProof.create(p2, reconnectChallenge), 61_001))
        gateway.disconnect("socket-new", 62_000)
        assertEquals(listOf(PlayerId("p2")), gateway.expireDisconnectedPlayers(122_000))

        val tooLate = gateway.issueChallenge("socket-late", "p2", 123_000)
        assertNull(gateway.authenticate("socket-late", RoomProof.create(p2, tooLate), 123_001))
    }
}

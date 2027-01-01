package sharemarketking.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import sharemarketking.game.Company
import sharemarketking.game.GameCommand
import sharemarketking.game.GameEngine
import sharemarketking.game.GameState
import sharemarketking.game.MarketCardDecks
import sharemarketking.game.PlayerId
import sharemarketking.game.PlayerState

class LocalRoomHostProtocolTest {
    private fun state(): GameState {
        val players = listOf(
            PlayerState(PlayerId("p1"), displayName = "One"),
            PlayerState(PlayerId("p2"), displayName = "Two")
        )
        return GameEngine.startMixedGame(
            GameState(players = players),
            MarketCardDecks.mixedCardInstances(players.size).shuffled()
        )
    }

    @Test
    fun wireMessagesRoundTripAndCommandDoesNotCarryAnActorId() {
        val message = LocalRoomMessage.Command("cmd-1", GameCommand.Pass)
        val encoded = LocalRoomMessage.encode(message).decodeToString()
        assertFalse(encoded.contains("actorId"))
        assertEquals(message, LocalRoomMessage.decode(encoded.encodeToByteArray()))
    }

    @Test
    fun challengeProofAuthenticatesSocketBeforeReturningPrivateView() {
        val credentials = listOf(
            RoomCredential.create("room-1", "p1"),
            RoomCredential.create("room-1", "p2")
        )
        val session = HostSession(state())
        val gateway = AuthenticatedSessionGateway(session, "room-1", credentials)
        val protocol = LocalRoomHostProtocol(gateway, session)
        val p2 = credentials.last()

        val challenge = assertIs<LocalRoomMessage.Challenge>(
            protocol.receive("socket-p2", LocalRoomMessage.Hello(playerId = "p2"), 1_000)
        )
        assertEquals("p2", challenge.playerId)
        val proof = RoomProof.create(
            p2,
            RoomChallenge(challenge.roomId, challenge.playerId, challenge.nonce, challenge.issuedAtMillis)
        )
        val authenticated = assertIs<LocalRoomMessage.Authenticated>(
            protocol.receive("socket-p2", LocalRoomMessage.Proof(proof), 1_001)
        )
        assertEquals(PlayerId("p2"), authenticated.playerView.viewerId)
        assertEquals(700, authenticated.playerView.ownPortfolio.cash)
    }

    @Test
    fun commandBeforeAuthenticationIsRejectedAndCannotMutateGame() {
        val credentials = listOf(
            RoomCredential.create("room-1", "p1"),
            RoomCredential.create("room-1", "p2")
        )
        val session = HostSession(state())
        val protocol = LocalRoomHostProtocol(
            AuthenticatedSessionGateway(session, "room-1", credentials),
            session
        )

        val response = assertIs<LocalRoomMessage.Reply>(
            protocol.receive("untrusted-socket", LocalRoomMessage.Command("cmd-1", GameCommand.Pass), 5_000)
        )
        assertFalse(response.value.accepted)
        assertEquals("UNAUTHENTICATED_CONNECTION", response.value.rejectionCode)
        assertEquals(0L, session.currentRevision())
    }

    @Test
    fun heartbeatAndPublicFloorAreAvailableOnlyAsSafeSessionMessages() {
        val credentials = listOf(
            RoomCredential.create("room-1", "p1"),
            RoomCredential.create("room-1", "p2")
        )
        val session = HostSession(state())
        val gateway = AuthenticatedSessionGateway(session, "room-1", credentials)
        val protocol = LocalRoomHostProtocol(gateway, session)

        assertIs<LocalRoomMessage.Error>(
            protocol.receive("socket", LocalRoomMessage.Heartbeat(1), 2)
        )
        val floor = protocol.publicTradingFloor().value
        assertEquals(Company.entries.size, floor.companies.size)
        assertTrue(floor.companies.all { row -> row.holdings.size == 2 })
        val encoded = LocalRoomMessage.encode(protocol.publicTradingFloor()).decodeToString()
        assertFalse(encoded.contains("\"cash\""))
        assertFalse(encoded.contains("informationCards"))
    }
}

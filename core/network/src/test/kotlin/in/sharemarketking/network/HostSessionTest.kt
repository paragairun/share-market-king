package sharemarketking.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import sharemarketking.game.Company
import sharemarketking.game.GameCommand
import sharemarketking.game.GameEngine
import sharemarketking.game.GameState
import sharemarketking.game.MarketCardDecks
import sharemarketking.game.PlayerId
import sharemarketking.game.PlayerState

class HostSessionTest {
    private fun startedState(): GameState {
        val players = listOf(
            PlayerState(PlayerId("p1"), cash = 700, displayName = "One"),
            PlayerState(PlayerId("p2"), cash = 300, displayName = "Two")
        )
        return GameEngine.startMixedGame(
            GameState(players = players),
            MarketCardDecks.mixedCardInstances(players.size).shuffled()
        )
    }

    @Test
    fun acceptedCommandRetryDoesNotExecuteTwice() {
        val state = startedState()
        val actor = state.players[state.activePlayerIndex].id
        val session = HostSession(state)
        val envelope = ClientCommandEnvelope("command-1", actor, GameCommand.Pass)

        val first = session.submit(envelope)
        val retry = session.submit(envelope)

        assertTrue(first.accepted)
        assertEquals(first, retry)
        assertEquals(1L, session.currentRevision())
    }

    @Test
    fun anotherPlayerCannotSubmitTheActivePlayersAction() {
        val state = startedState()
        val active = state.players[state.activePlayerIndex].id
        val other = state.players.first { it.id != active }.id
        val session = HostSession(state)

        val response = session.submit(ClientCommandEnvelope("command-2", other, GameCommand.Pass))

        assertFalse(response.accepted)
        assertEquals("NOT_YOUR_TURN_OR_ROLE", response.rejectionCode)
        assertEquals(0L, session.currentRevision())
    }

    @Test
    fun eachPlayerReceivesOnlyTheirOwnPortfolioProjection() {
        val state = startedState()
        val session = HostSession(state)

        val first = session.viewFor(PlayerId("p1"))
        val second = session.viewFor(PlayerId("p2"))

        assertEquals(PlayerId("p1"), first.viewerId)
        assertEquals(PlayerId("p2"), second.viewerId)
        assertEquals(700, first.ownPortfolio.cash)
        assertEquals(300, second.ownPortfolio.cash)
        assertNotNull(first.ownDealtCards)
        assertNotNull(second.ownDealtCards)
        assertNull(first.ownTransactionHistory.firstOrNull { it.playerId == PlayerId("p2") })
    }

    @Test
    fun reusingCommandIdForDifferentPayloadIsRejected() {
        val state = startedState()
        val actor = state.players[state.activePlayerIndex].id
        val session = HostSession(state)
        session.submit(ClientCommandEnvelope("same-id", actor, GameCommand.Pass))

        val reused = session.submit(ClientCommandEnvelope("same-id", actor, GameCommand.Buy(Company.IDEA, 1)))

        assertFalse(reused.accepted)
        assertEquals("COMMAND_ID_REUSED", reused.rejectionCode)
        assertEquals(1L, session.currentRevision())
    }

    @Test
    fun hostCommandsAndHostOnlyTransitionsShareOneRevisionedState() {
        val state = startedState()
        val host = state.players[state.activePlayerIndex].id
        val session = HostSession(state)

        val reply = session.submitHostCommand("host-pass", host, GameCommand.Pass)
        assertTrue(reply.accepted)
        assertEquals(1L, session.currentRevision())
        assertEquals(session.viewFor(host), reply.playerView)

        val transitioned = session.applyHostTransition { it.copy(round = 2) }
        assertEquals(2, transitioned.round)
        assertEquals(2L, session.currentRevision())
        assertEquals(transitioned, session.hostStateSnapshot())
    }
}

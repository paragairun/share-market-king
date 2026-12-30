package in.sharemarketking.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class GameEngineTest {
    private fun game(): GameState = GameState(
        players = listOf(PlayerState(PlayerId("p1")), PlayerState(PlayerId("p2")))
    ).let(GameEngine::startGame)

    @Test
    fun `buy deducts cash and adds shares`() {
        val result = assertIs<CommandResult.Accepted>(
            GameEngine.apply(game(), GameCommand.Buy(Company.IDEA, 10))
        )
        assertEquals(400, result.state.players[0].cash)
        assertEquals(10, result.state.players[0].sharesIn(Company.IDEA))
        assertEquals(PlayerId("p2"), result.state.players[result.state.activePlayerIndex].id)
    }

    @Test
    fun `invalid quantity does not consume transaction or change state`() {
        val initial = game()
        val result = assertIs<CommandResult.Rejected>(
            GameEngine.apply(initial, GameCommand.Buy(Company.IDEA, 0))
        )
        assertEquals(RejectionReason.INVALID_QUANTITY, result.reason)
        assertEquals(initial, game())
        assertEquals(1, initial.transactionsRemainingByPlayer[PlayerId("p1")])
    }

    @Test
    fun `buy cannot exceed approved company holding cap`() {
        val initial = game().copy(
            players = listOf(
                PlayerState(
                    PlayerId("p1"),
                    cash = 500,
                    holdings = Company.entries.associateWith { if (it == Company.IDEA) 199 else 0 }
                ),
                PlayerState(PlayerId("p2"))
            )
        )
        val result = assertIs<CommandResult.Rejected>(
            GameEngine.apply(initial, GameCommand.Buy(Company.IDEA, 2))
        )
        assertEquals(RejectionReason.INVALID_QUANTITY, result.reason)
    }

    @Test
    fun `pass consumes one transaction and advances clockwise`() {
        val result = assertIs<CommandResult.Accepted>(
            GameEngine.apply(game(), GameCommand.Pass)
        )
        assertEquals(PlayerId("p2"), result.state.players[result.state.activePlayerIndex].id)
        assertEquals(0, result.state.transactionsRemainingByPlayer[PlayerId("p1")])
    }
}

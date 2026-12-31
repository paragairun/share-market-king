package in.sharemarketking.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class LeadershipTest {
    private fun holdings(idea: Int) = Company.entries.associateWith { if (it == Company.IDEA) idea else 0 }

    @Test
    fun `Chairman is first player to reach one hundred shares and next takes over when they fall below`() {
        var state = GameState(players = listOf(
            PlayerState(PlayerId("p1"), cash = 2_000, holdings = holdings(99)),
            PlayerState(PlayerId("p2"), cash = 2_000, holdings = holdings(99)),
            PlayerState(PlayerId("p3"))
        )).let(GameEngine::startGame)

        state = assertIs<CommandResult.Accepted>(GameEngine.apply(state, GameCommand.Buy(Company.IDEA, 1))).state
        assertEquals(PlayerId("p1"), GameEngine.leadership(state, Company.IDEA).chairman)
        state = assertIs<CommandResult.Accepted>(GameEngine.apply(state, GameCommand.Pass)).state
        state = assertIs<CommandResult.Accepted>(GameEngine.apply(state, GameCommand.Pass)).state
        state = assertIs<CommandResult.Accepted>(GameEngine.apply(state, GameCommand.Pass)).state
        state = assertIs<CommandResult.Accepted>(GameEngine.apply(state, GameCommand.Buy(Company.IDEA, 1))).state
        assertEquals(PlayerId("p1"), GameEngine.leadership(state, Company.IDEA).chairman)

        state = assertIs<CommandResult.Accepted>(GameEngine.apply(state, GameCommand.Pass)).state
        state = assertIs<CommandResult.Accepted>(GameEngine.apply(state, GameCommand.Pass)).state
        state = assertIs<CommandResult.Accepted>(GameEngine.apply(state, GameCommand.Sell(Company.IDEA, 51))).state
        assertEquals(PlayerId("p2"), GameEngine.leadership(state, Company.IDEA).chairman)
    }

    @Test
    fun `Director tie break prefers higher holding then first to reach equal holding`() {
        val higherHolding = GameState(players = listOf(
            PlayerState(PlayerId("p1"), holdings = holdings(65)),
            PlayerState(PlayerId("p2"), holdings = holdings(80))
        )).let(GameEngine::startGame)
        assertEquals(PlayerId("p2"), GameEngine.leadership(higherHolding, Company.IDEA).director)

        var state = GameState(players = listOf(
            PlayerState(PlayerId("p1"), cash = 1_000, holdings = holdings(49)),
            PlayerState(PlayerId("p2"), cash = 1_000, holdings = holdings(49))
        )).let(GameEngine::startGame)
        state = assertIs<CommandResult.Accepted>(GameEngine.apply(state, GameCommand.Buy(Company.IDEA, 1))).state
        state = assertIs<CommandResult.Accepted>(GameEngine.apply(state, GameCommand.Buy(Company.IDEA, 1))).state
        assertEquals(PlayerId("p1"), GameEngine.leadership(state, Company.IDEA).director)
    }

    @Test
    fun `dropping below fifty immediately removes Director eligibility`() {
        val initial = GameState(players = listOf(
            PlayerState(PlayerId("p1"), holdings = holdings(50)),
            PlayerState(PlayerId("p2"))
        )).let(GameEngine::startGame)
        val state = initial.copy(
            players = listOf(initial.players[0].copy(holdings = holdings(49)), initial.players[1])
        )
        assertEquals(null, GameEngine.leadership(state, Company.IDEA).director)
    }
}

package in.sharemarketking.game

@JvmInline
value class PlayerId(val value: String)

data class CompanyMarketState(
    val price: Int,
    val isInsolvent: Boolean = false,
    val latestMovement: Int? = null
) {
    init {
        require(price >= 0) { "A company price cannot be negative." }
        require(!isInsolvent || price == 0) {
            "An insolvent company must have a market price of ₹0."
        }
    }

    companion object {
        fun initial(company: Company) = CompanyMarketState(price = company.openingPrice)
    }
}

data class PlayerState(
    val id: PlayerId,
    val cash: Int = Company.PLAYER_STARTING_CASH,
    val holdings: Map<Company, Int> = Company.entries.associateWith { 0 }
) {
    init {
        require(cash >= 0) { "Player cash cannot be negative." }
        require(holdings.values.all { it in 0..Company.MAX_SHARES_PER_PLAYER_PER_COMPANY }) {
            "Each company holding must be between 0 and the approved 200-share limit."
        }
    }

    fun sharesIn(company: Company): Int = holdings[company] ?: 0
}

enum class GamePhase {
    SETUP,
    BARGAINING,
    SETTLEMENT,
    COMPLETED
}

/**
 * Immutable snapshot. Later engine operations will be the only way to transition this state.
 */
data class GameState(
    val players: List<PlayerState>,
    val market: Map<Company, CompanyMarketState> =
        Company.entries.associateWith(CompanyMarketState::initial),
    val bargainPeriod: Int = 1,
    val round: Int = 1,
    val startingPlayerIndex: Int = 0,
    val activePlayerIndex: Int = startingPlayerIndex,
    val transactionsRemainingByPlayer: Map<PlayerId, Int> =
        players.associate { it.id to 1 },
    val phase: GamePhase = GamePhase.SETUP,
    val configuredBargainPeriods: Int = 9
) {
    init {
        require(players.size in 2..10) { "A game requires 2 to 10 players." }
        require(players.map { it.id }.distinct().size == players.size) {
            "Player IDs must be unique."
        }
        require(configuredBargainPeriods in 3..15) {
            "Game length must be between 3 and 15 Bargain Periods."
        }
        require(round in 1..3)
        require(startingPlayerIndex in players.indices)
        require(activePlayerIndex in players.indices)
    }
}

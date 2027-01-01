package sharemarketking.network

import kotlinx.serialization.Serializable
import sharemarketking.game.Company
import sharemarketking.game.GamePhase
import sharemarketking.game.MarketHistoryEntry
import sharemarketking.game.PlayerIdentityView

/** Public holding shown on the shared Trading Floor; deliberately contains no cash or cards. */
@Serializable
data class PublicCompanyHolding(
    val playerId: String,
    val displayName: String,
    val shares: Int
)

/** One company row for phones and the TV spectator display. */
@Serializable
data class PublicCompanyRow(
    val company: Company,
    val currentPrice: Int,
    val latestMovement: Int?,
    val isInsolvent: Boolean,
    val holdings: List<PublicCompanyHolding>
)

/**
 * TV-safe/public market projection. It intentionally excludes every player's cash,
 * portfolio valuation, private cards and personal transaction history.
 */
@Serializable
data class PublicTradingFloorView(
    val revision: Long,
    val bargainPeriod: Int,
    val round: Int,
    val phase: GamePhase,
    val companies: List<PublicCompanyRow>,
    val marketHistory: List<MarketHistoryEntry>
)

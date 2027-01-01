package sharemarketking.game

import kotlinx.serialization.Serializable

@JvmInline
@Serializable
value class PlayerId(val value: String)

@Serializable
enum class SpecialCardType {
    LOAN_STOCK_MATURED,
    RIGHTS_ISSUE,
    DEBENTURE,
    SHARE_SUSPENDED
}

@Serializable
data class CompanyMarketState(
    val price: Int,
    val isInsolvent: Boolean = false,
    val latestMovement: Int? = null,
    /** Bargain Period in which normal share-price movement is suppressed; null otherwise. */
    val suspendedForPeriod: Int? = null
) {
    init {
        require(price >= 0) { "A company price cannot be negative." }
        require(suspendedForPeriod == null || suspendedForPeriod > 0)
        require(!isInsolvent || price == 0) {
            "An insolvent company must have a market price of ₹0."
        }
    }

    companion object {
        fun initial(company: Company) = CompanyMarketState(price = company.openingPrice)
    }
}

@Serializable
data class PlayerState(
    val id: PlayerId,
    val cash: Int = Company.PLAYER_STARTING_CASH,
    val holdings: Map<Company, Int> = Company.entries.associateWith { 0 },
    val specialCards: Map<SpecialCardType, Int> = emptyMap(),
    /** Private share-price information cards dealt to this player for the current period. */
    val informationCards: List<OwnedSharePriceCard> = emptyList(),
    /** All ten privately dealt cards, including currency and special cards. */
    val dealtCards: List<MixedGameCard> = emptyList(),
    val displayName: String = id.value
) {
    init {
        require(displayName.isNotBlank()) { "Player name cannot be blank." }
        require(cash >= 0) { "Player cash cannot be negative." }
        require(holdings.values.all { it in 0..Company.MAX_SHARES_PER_PLAYER_PER_COMPANY }) {
            "Each company holding must be between 0 and the approved 200-share limit."
        }
        require(specialCards.values.all { it >= 0 }) { "Card counts cannot be negative." }
    }

    fun sharesIn(company: Company): Int = holdings[company] ?: 0
    fun cardsOf(type: SpecialCardType): Int = specialCards[type] ?: 0
}

/** First time a player crossed each leadership threshold for a company. */
@Serializable
data class ShareRoleThresholds(
    val directorReachedAt: Long? = null,
    val chairmanReachedAt: Long? = null
)

@Serializable
data class CompanyLeadership(val chairman: PlayerId?, val director: PlayerId?)

/** One physical share-price card in the deck, with a stable identity across periods. */
@Serializable
data class SharePriceCardInstance(val cardId: String, val card: SharePriceCard) {
    init { require(cardId.isNotBlank()) }
}

/** One revealed physical price card, retaining the player whose private hand supplied it. */
@Serializable
data class OwnedSharePriceCard(
    val cardId: String,
    val card: SharePriceCard,
    val ownerId: PlayerId
) {
    init { require(cardId.isNotBlank()) }
}

@Serializable
data class CompanyCardRemoval(
    val cardId: String,
    val removedBy: PlayerId,
    val chairmanOverride: Boolean
)

@Serializable
data class SettlementCardReview(
    val revealedCards: List<OwnedSharePriceCard>,
    val removals: Map<Company, CompanyCardRemoval> = emptyMap(),
    val completedCompanies: Set<Company> = emptySet()
) {
    init {
        require(revealedCards.map { it.cardId }.distinct().size == revealedCards.size)
        require(completedCompanies.all { it in Company.entries })
        require(removals.keys.all { it in completedCompanies })
        require(removals.all { (company, removal) ->
            revealedCards.any { it.cardId == removal.cardId && it.card.company == company }
        })
    }
}

@Serializable
data class PendingRightsIssue(
    val company: Company,
    val cardholderId: PlayerId,
    /** Players whose turns were still pending when the cardholder played it, in clockwise order. */
    val eligiblePlayerIds: List<PlayerId>,
    val resolvedPlayerIds: Set<PlayerId> = emptySet()
) {
    init {
        require(eligiblePlayerIds.distinct().size == eligiblePlayerIds.size)
        require(cardholderId !in eligiblePlayerIds)
        require(resolvedPlayerIds.all { it in eligiblePlayerIds })
    }

    fun isOfferPending(playerId: PlayerId): Boolean =
        playerId in eligiblePlayerIds && playerId !in resolvedPlayerIds
}

@Serializable
enum class GamePhase {
    SETUP,
    BARGAINING,
    SETTLEMENT,
    COMPLETED
}

@Serializable
enum class TransactionType {
    BUY,
    SELL,
    PASS,
    RIGHTS_ISSUE,
    LOAN_STOCK_MATURED,
    DEBENTURE
}

/** An immutable, ordered record of one successfully consumed transaction. */
@Serializable
data class TransactionRecord(
    val id: Long,
    val bargainPeriod: Int,
    val round: Int,
    val playerId: PlayerId,
    val type: TransactionType,
    val company: Company?,
    val quantity: Int,
    val pricePerShare: Int,
    /** Positive for money received, negative for money spent. */
    val cashDelta: Int
) {
    init {
        require(id > 0)
        require(bargainPeriod > 0)
        require(round in 1..3)
        require(quantity >= 0)
        require(pricePerShare >= 0)
        require(type !in setOf(TransactionType.BUY, TransactionType.SELL, TransactionType.DEBENTURE, TransactionType.RIGHTS_ISSUE) || company != null)
        require(type !in setOf(TransactionType.PASS, TransactionType.LOAN_STOCK_MATURED) || company == null)
        require(type != TransactionType.PASS || (quantity == 0 && pricePerShare == 0 && cashDelta == 0))
        require(type != TransactionType.LOAN_STOCK_MATURED || (quantity == 0 && pricePerShare == 0 && cashDelta == Company.LOAN_STOCK_MATURED_CREDIT))
        require(type !in setOf(TransactionType.BUY, TransactionType.SELL, TransactionType.DEBENTURE, TransactionType.RIGHTS_ISSUE) || quantity > 0)
    }
}

/** Public end-of-period company state recorded for every player. */
@Serializable
data class CompanyMarketHistory(
    val price: Int,
    val movement: Int,
    val isInsolvent: Boolean,
    val suspendedForNextPeriod: Boolean
)

/** Shared, immutable settlement record; contains no private information-card data. */
@Serializable
data class MarketHistoryEntry(
    val bargainPeriod: Int,
    val companies: Map<Company, CompanyMarketHistory>,
    /** Net percentage printed on the revealed currency cards. */
    val currencyCardNetPercentage: Int,
) {
    init {
        require(bargainPeriod > 0)
        require(companies.keys == Company.entries.toSet())
    }
}

/** Public identity and share holdings; cash, cards and personal history remain private. */
@Serializable
data class PlayerIdentityView(
    val id: PlayerId,
    val displayName: String,
    val holdings: Map<Company, Int> = Company.entries.associateWith { 0 }
) {
    fun sharesIn(company: Company): Int = holdings[company] ?: 0
}

/** The requesting player's private portfolio projection. */
@Serializable
data class PlayerPortfolioView(
    val cash: Int,
    val holdings: Map<Company, Int>,
    val specialCards: Map<SpecialCardType, Int>
)

/**
 * Safe client projection. Never send the authoritative GameState directly to an online client:
 * only this view is scoped to a single viewer's private portfolio, cards and transaction history.
 */
@Serializable
data class PlayerGameView(
    val viewerId: PlayerId,
    val players: List<PlayerIdentityView>,
    val market: Map<Company, CompanyMarketState>,
    val bargainPeriod: Int,
    val round: Int,
    val activePlayerId: PlayerId,
    val transactionsRemainingByPlayer: Map<PlayerId, Int>,
    val phase: GamePhase,
    val configuredBargainPeriods: Int,
    val ownPortfolio: PlayerPortfolioView,
    val ownInformationCards: List<OwnedSharePriceCard>,
    val ownDealtCards: List<MixedGameCard>,
    val ownTransactionHistory: List<TransactionRecord>,
    val leadership: Map<Company, CompanyLeadership>,
    val pendingRightsIssue: PendingRightsIssue?,
    val settlementCardReview: SettlementCardReview?,
    val sharePriceMovementsResolved: Boolean,
    val reviewedSharePriceMovementsApplied: Boolean,
    val currencyCardsResolved: Boolean,
    val currencyCardNetPercentage: Int?,
    val specialSettlementEffectsResolved: Boolean,
    val shareSuspendedCompanies: Set<Company>,
    val marketHistory: List<MarketHistoryEntry>
)

/** Immutable authoritative snapshot for all game modes. */
@Serializable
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
    val transactionHistory: List<TransactionRecord> = emptyList(),
    val phase: GamePhase = GamePhase.SETUP,
    val configuredBargainPeriods: Int = 9,
    val pendingRightsIssue: PendingRightsIssue? = null,
    /** Companies already assigned a Share Suspended card for the next Bargain Period. */
    val shareSuspendedCompanies: Set<Company> = emptySet(),
    /** Prevents the period's currency cards from being applied more than once. */
    val currencyCardsResolved: Boolean = false,
    val currencyCardNetPercentage: Int? = null,
    /** Settlement gates: all reviewed price movements must precede currency cards. */
    val sharePriceMovementsResolved: Boolean = false,
    val reviewedSharePriceMovementsApplied: Boolean = false,
    /** Explicitly closes the post-currency Share Suspended/effects window. */
    val specialSettlementEffectsResolved: Boolean = false,
    /** Persistent threshold-crossing order; entries disappear immediately below a threshold. */
    val shareRoleThresholds: Map<Company, Map<PlayerId, ShareRoleThresholds>> = emptyMap(),
    val settlementCardReview: SettlementCardReview? = null,
    val marketHistory: List<MarketHistoryEntry> = emptyList(),
    /** Undealt physical cards; the session layer controls shuffle order. */
    val sharePriceDrawPile: List<SharePriceCardInstance> = emptyList(),
    /** Used physical cards awaiting reshuffle at the next Bargain Period. */
    val sharePriceDiscardPile: List<SharePriceCardInstance> = emptyList(),
    /** Unified draw/discard piles used by the approved mixed-card dealing rules. */
    val mixedCardDrawPile: List<MixedGameCard> = emptyList(),
    val mixedCardDiscardPile: List<MixedGameCard> = emptyList(),
    /** Currency cards revealed from the players' dealt hands for this settlement. */
    val revealedCurrencyCards: List<CurrencyCard> = emptyList()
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
        require(bargainPeriod in 1..configuredBargainPeriods)
        require(startingPlayerIndex in players.indices)
        require(activePlayerIndex in players.indices)
        require(transactionHistory.map { it.id } == transactionHistory.map { it.id }.sorted()) {
            "Transaction history must be ordered by transaction ID."
        }
        require(transactionHistory.map { it.id }.distinct().size == transactionHistory.size) {
            "Transaction IDs must be unique."
        }
        require(pendingRightsIssue == null || players.any { it.id == pendingRightsIssue.cardholderId })
        require(pendingRightsIssue == null || pendingRightsIssue.eligiblePlayerIds.all { id -> players.any { it.id == id } })
        require(marketHistory.map { it.bargainPeriod } == marketHistory.map { it.bargainPeriod }.sorted())
        require(marketHistory.map { it.bargainPeriod }.distinct().size == marketHistory.size)
        val privateCardIds = players.flatMap { it.informationCards }.map { it.cardId }
        val drawIds = sharePriceDrawPile.map { it.cardId }
        val discardIds = sharePriceDiscardPile.map { it.cardId }
        require((privateCardIds + drawIds + discardIds).distinct().size == privateCardIds.size + drawIds.size + discardIds.size) {
            "A physical share-price card cannot exist in more than one place."
        }
        val mixedHandIds = players.flatMap { it.dealtCards }.map { it.cardId }
        val mixedDrawIds = mixedCardDrawPile.map { it.cardId }
        val mixedDiscardIds = mixedCardDiscardPile.map { it.cardId }
        require((mixedHandIds + mixedDrawIds + mixedDiscardIds).distinct().size == mixedHandIds.size + mixedDrawIds.size + mixedDiscardIds.size) {
            "A physical mixed-deck card cannot exist in more than one place."
        }
        require(players.all { player -> player.dealtCards.all { it.ownerId == player.id } }) {
            "Every dealt mixed card must belong to its player."
        }
        if (phase == GamePhase.BARGAINING && mixedCardDrawPile.isNotEmpty()) {
            require(players.all { it.dealtCards.size == 10 }) {
                "Every player must hold exactly ten cards during a mixed-deck Bargain Period."
            }
            require(players.all { player ->
                SpecialCardType.entries.all { type ->
                    player.cardsOf(type) <= player.dealtCards.count { it.specialCardType == type }
                }
            }) { "A player cannot hold more special cards than were dealt to their hand." }
        }
        require(players.all { player -> player.informationCards.all { it.ownerId == player.id } }) {
            "Private information cards must belong to their player."
        }
        require(!reviewedSharePriceMovementsApplied || sharePriceMovementsResolved) {
            "Reviewed movements cannot be applied before share-price movements are resolved."
        }
        require(!currencyCardsResolved || reviewedSharePriceMovementsApplied) {
            "Currency cards cannot resolve before reviewed share-price movements."
        }
        require(!specialSettlementEffectsResolved || currencyCardsResolved) {
            "Special settlement effects cannot complete before currency cards."
        }
        require(transactionHistory.all { record -> players.any { it.id == record.playerId } }) {
            "Every transaction must belong to a player in this game."
        }
    }
}

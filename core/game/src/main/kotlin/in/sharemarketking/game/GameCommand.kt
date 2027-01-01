package sharemarketking.game

import kotlinx.serialization.Serializable

@Serializable
sealed interface GameCommand {
    @Serializable
    data class Buy(val company: Company, val quantity: Int) : GameCommand
    @Serializable
    data class Sell(val company: Company, val quantity: Int) : GameCommand
    @Serializable
    data object PlayLoanStockMatured : GameCommand
    @Serializable
    data class PlayRightsIssue(val company: Company, val quantity: Int) : GameCommand
    /** null declines; a positive quantity accepts and buys that many entitled shares. */
    @Serializable
    data class ResolveRightsIssue(val quantity: Int?) : GameCommand

    @Serializable
    data class RedeemDebenture(val company: Company) : GameCommand
    /** Director proposes a removal from their own revealed hand; Chairman may override with any card. */
    @Serializable
    data class ResolveCompanyCardReview(
        val company: Company,
        val directorRemovalCardId: String?,
        val chairmanRemovalCardId: String?
    ) : GameCommand
    /** Played after all three rounds; does not consume a trading transaction. */
    @Serializable
    data class PlayShareSuspended(val playerId: PlayerId, val company: Company) : GameCommand
    @Serializable
    data object Pass : GameCommand
}

sealed interface CommandResult {
    data class Accepted(val state: GameState) : CommandResult
    data class Rejected(val reason: RejectionReason) : CommandResult
}

enum class RejectionReason {
    GAME_NOT_BARGAINING,
    NO_TRANSACTION_REMAINING,
    INVALID_QUANTITY,
    COMPANY_INSOLVENT,
    INSUFFICIENT_CASH,
    INSUFFICIENT_SHARES,
    SPECIAL_CARD_NOT_HELD,
    NO_INSOLVENT_SHARES_FOR_DEBENTURE,
    RIGHTS_ISSUE_RESPONSE_REQUIRED,
    NO_RIGHTS_ISSUE_OFFER,
    RIGHTS_ISSUE_ALREADY_PENDING,
    INVALID_RIGHTS_ISSUE_QUANTITY,
    SHARE_SUSPENDED_ONLY_AFTER_TRANSACTIONS,
    COMPANY_ALREADY_SUSPENDED,
    SETTLEMENT_REVIEW_NOT_STARTED,
    SETTLEMENT_REVIEW_ALREADY_RESOLVED,
    PLAYER_NOT_AUTHORIZED_FOR_REVIEW,
    INVALID_CARD_REMOVAL
}

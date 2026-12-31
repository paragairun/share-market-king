package sharemarketking.game

/** Pure, deterministic rules shared by offline, AI and online play. */
object GameEngine {

    /**
     * Returns only the information this player is allowed to see.
     * Online transports must serialize this projection, never the full GameState.
     */
    fun viewForPlayer(state: GameState, viewerId: PlayerId): PlayerGameView {
        val viewer = state.players.firstOrNull { it.id == viewerId }
            ?: throw IllegalArgumentException("Viewer is not part of this game.")
        return PlayerGameView(
            viewerId = viewerId,
            players = state.players.map { PlayerIdentityView(it.id, it.displayName) },
            market = state.market.toMap(),
            bargainPeriod = state.bargainPeriod,
            round = state.round,
            activePlayerId = state.players[state.activePlayerIndex].id,
            transactionsRemainingByPlayer = state.transactionsRemainingByPlayer.toMap(),
            phase = state.phase,
            configuredBargainPeriods = state.configuredBargainPeriods,
            ownPortfolio = PlayerPortfolioView(
                cash = viewer.cash,
                holdings = viewer.holdings.toMap(),
                specialCards = viewer.specialCards.toMap()
            ),
            ownInformationCards = viewer.informationCards.toList(),
            ownDealtCards = viewer.dealtCards.toList(),
            ownTransactionHistory = state.transactionHistory.filter { it.playerId == viewerId },
            leadership = Company.entries.associateWith { leadership(state, it) },
            pendingRightsIssue = state.pendingRightsIssue,
            settlementCardReview = state.settlementCardReview,
            sharePriceMovementsResolved = state.sharePriceMovementsResolved,
            reviewedSharePriceMovementsApplied = state.reviewedSharePriceMovementsApplied,
            currencyCardsResolved = state.currencyCardsResolved,
            currencyCardNetPercentage = state.currencyCardNetPercentage,
            specialSettlementEffectsResolved = state.specialSettlementEffectsResolved,
            shareSuspendedCompanies = state.shareSuspendedCompanies.toSet(),
            marketHistory = state.marketHistory.toList()
        )
    }

    fun startGame(state: GameState): GameState =
        startGame(state, MarketCardDecks.sharePriceCardInstances(state.players.size))

    /** Starts a game with a session-layer-shuffled physical deck. */
    fun startGame(state: GameState, shuffledSharePriceDeck: List<SharePriceCardInstance>): GameState {
        require(state.phase == GamePhase.SETUP) { "Only a game in setup can be started." }
        val expected = MarketCardDecks.sharePriceCardInstances(state.players.size).groupingBy { it.card }.eachCount()
        require(shuffledSharePriceDeck.size == expected.values.sum()) { "The share-price deck has an invalid size." }
        require(shuffledSharePriceDeck.groupingBy { it.card }.eachCount() == expected) { "The share-price deck inventory is not the approved inventory." }
        require(shuffledSharePriceDeck.map { it.cardId }.distinct().size == shuffledSharePriceDeck.size) { "Physical card IDs must be unique." }
        val dealt = shuffledSharePriceDeck.take(state.players.size * 10)
        val hands = state.players.mapIndexed { index, player ->
            player.copy(informationCards = dealt.drop(index * 10).take(10).map { OwnedSharePriceCard(it.cardId, it.card, player.id) })
        }
        return state.copy(
            players = hands,
            sharePriceDrawPile = shuffledSharePriceDeck.drop(dealt.size),
            sharePriceDiscardPile = emptyList(),
            phase = GamePhase.BARGAINING,
            round = 1,
            activePlayerIndex = state.startingPlayerIndex,
            transactionsRemainingByPlayer = state.players.associate { it.id to 1 },
            shareRoleThresholds = seedRoleThresholds(state.players)
        )
    }

    /** Starts a game by shuffling and dealing one combined deck of all approved card types. */
    fun startMixedGame(state: GameState, shuffledDeck: List<MixedGameCard>): GameState {
        require(state.phase == GamePhase.SETUP) { "Only a game in setup can be started." }
        val expected = MarketCardDecks.mixedCardInstances(state.players.size).associate { it.cardId to it.withoutOwner() }
        val supplied = shuffledDeck.associate { it.cardId to it.withoutOwner() }
        require(shuffledDeck.size == expected.size && supplied == expected) {
            "The mixed deck must contain every approved physical card exactly once."
        }
        require(shuffledDeck.all { it.ownerId == null }) { "Cards in the draw deck cannot already have an owner." }
        val dealt = shuffledDeck.take(state.players.size * 10)
        val hands = state.players.mapIndexed { index, player ->
            val hand = dealt.drop(index * 10).take(10).map { it.copy(ownerId = player.id) }
            val priceCards = hand.mapNotNull { card ->
                card.sharePriceCard?.let { OwnedSharePriceCard(card.cardId, it, player.id) }
            }
            val specials = hand.mapNotNull { it.specialCardType }.groupingBy { it }.eachCount()
            player.copy(informationCards = priceCards, dealtCards = hand, specialCards = specials)
        }
        return state.copy(
            players = hands,
            sharePriceDrawPile = emptyList(),
            sharePriceDiscardPile = emptyList(),
            mixedCardDrawPile = shuffledDeck.drop(dealt.size),
            mixedCardDiscardPile = emptyList(),
            revealedCurrencyCards = emptyList(),
            phase = GamePhase.BARGAINING,
            round = 1,
            activePlayerIndex = state.startingPlayerIndex,
            transactionsRemainingByPlayer = state.players.associate { it.id to 1 },
            shareRoleThresholds = seedRoleThresholds(state.players)
        )
    }

    /** Currency settlement uses only the currency cards actually dealt to players. */
    fun applyDealtCurrencyCards(state: GameState): GameState {
        require(state.phase == GamePhase.SETTLEMENT) { "Currency cards resolve during settlement only." }
        require(state.revealedCurrencyCards.isNotEmpty() || state.players.all { it.dealtCards.isEmpty() }) {
            "The dealt currency cards must be revealed before settlement."
        }
        return applyCurrencyCards(state, state.revealedCurrencyCards)
    }

    fun apply(state: GameState, command: GameCommand): CommandResult {
        if (command is GameCommand.PlayShareSuspended) {
            return playShareSuspended(state, command.playerId, command.company)
        }
        if (command is GameCommand.ResolveCompanyCardReview) {
            return resolveCompanyCardReview(state, command)
        }
        if (state.phase != GamePhase.BARGAINING) {
            return CommandResult.Rejected(RejectionReason.GAME_NOT_BARGAINING)
        }

        val player = state.players[state.activePlayerIndex]
        val pendingIssue = state.pendingRightsIssue
        if (pendingIssue?.isOfferPending(player.id) == true) {
            if (command !is GameCommand.ResolveRightsIssue) {
                return rejected(RejectionReason.RIGHTS_ISSUE_RESPONSE_REQUIRED)
            }
            return resolveRightsIssue(state, player, command.quantity)
        }
        if (command is GameCommand.ResolveRightsIssue) {
            return rejected(RejectionReason.NO_RIGHTS_ISSUE_OFFER)
        }
        if ((state.transactionsRemainingByPlayer[player.id] ?: 0) <= 0) {
            return CommandResult.Rejected(RejectionReason.NO_TRANSACTION_REMAINING)
        }

        val changedPlayers = state.players.toMutableList()
        val nextId = (state.transactionHistory.lastOrNull()?.id ?: 0L) + 1L
        val record: TransactionRecord

        when (command) {
            is GameCommand.ResolveRightsIssue -> return rejected(RejectionReason.NO_RIGHTS_ISSUE_OFFER)
            is GameCommand.ResolveCompanyCardReview -> return rejected(RejectionReason.GAME_NOT_BARGAINING)

            is GameCommand.Buy -> {
                if (command.quantity <= 0) return rejected(RejectionReason.INVALID_QUANTITY)
                val marketState = state.market[command.company]
                    ?: return rejected(RejectionReason.COMPANY_INSOLVENT)
                if (marketState.isInsolvent) return rejected(RejectionReason.COMPANY_INSOLVENT)
                val newHolding = player.sharesIn(command.company) + command.quantity
                if (newHolding > Company.MAX_SHARES_PER_PLAYER_PER_COMPANY) {
                    return rejected(RejectionReason.INVALID_QUANTITY)
                }
                val totalCost = marketState.price * command.quantity
                if (totalCost > player.cash) return rejected(RejectionReason.INSUFFICIENT_CASH)
                changedPlayers[state.activePlayerIndex] = player.copy(
                    cash = player.cash - totalCost,
                    holdings = player.holdings + (command.company to newHolding)
                )
                record = TransactionRecord(nextId, state.bargainPeriod, state.round, player.id,
                    TransactionType.BUY, command.company, command.quantity, marketState.price, -totalCost)
            }

            is GameCommand.Sell -> {
                if (command.quantity <= 0) return rejected(RejectionReason.INVALID_QUANTITY)
                val marketState = state.market[command.company]
                    ?: return rejected(RejectionReason.COMPANY_INSOLVENT)
                if (marketState.isInsolvent) return rejected(RejectionReason.COMPANY_INSOLVENT)
                val currentHolding = player.sharesIn(command.company)
                if (command.quantity > currentHolding) return rejected(RejectionReason.INSUFFICIENT_SHARES)
                val proceeds = marketState.price * command.quantity
                changedPlayers[state.activePlayerIndex] = player.copy(
                    cash = player.cash + proceeds,
                    holdings = player.holdings + (command.company to currentHolding - command.quantity)
                )
                record = TransactionRecord(nextId, state.bargainPeriod, state.round, player.id,
                    TransactionType.SELL, command.company, command.quantity, marketState.price, proceeds)
            }

            is GameCommand.PlayRightsIssue -> {
                if (state.pendingRightsIssue != null) return rejected(RejectionReason.RIGHTS_ISSUE_ALREADY_PENDING)
                if (command.quantity <= 0) return rejected(RejectionReason.INVALID_RIGHTS_ISSUE_QUANTITY)
                if (player.cardsOf(SpecialCardType.RIGHTS_ISSUE) <= 0) {
                    return rejected(RejectionReason.SPECIAL_CARD_NOT_HELD)
                }
                if (state.market.getValue(command.company).isInsolvent) {
                    return rejected(RejectionReason.COMPANY_INSOLVENT)
                }
                val held = player.sharesIn(command.company)
                val entitlement = held / 2
                if (entitlement <= 0 || held >= Company.MAX_SHARES_PER_PLAYER_PER_COMPANY ||
                    command.quantity > entitlement ||
                    held + command.quantity > Company.MAX_SHARES_PER_PLAYER_PER_COMPANY) {
                    return rejected(RejectionReason.INVALID_RIGHTS_ISSUE_QUANTITY)
                }
                val cost = command.quantity * Company.RIGHTS_ISSUE_PRICE
                if (cost > player.cash) return rejected(RejectionReason.INSUFFICIENT_CASH)
                val eligible = clockwisePlayerIndices(state).drop(1).map { index ->
                    state.players[index]
                }.filter { other ->
                    (state.transactionsRemainingByPlayer[other.id] ?: 0) > 0 &&
                        other.sharesIn(command.company) in 2 until Company.MAX_SHARES_PER_PLAYER_PER_COMPANY
                }.map { it.id }
                changedPlayers[state.activePlayerIndex] = player.copy(
                    cash = player.cash - cost,
                    holdings = player.holdings + (command.company to held + command.quantity),
                    specialCards = consumeCard(player, SpecialCardType.RIGHTS_ISSUE)
                )
                record = TransactionRecord(nextId, state.bargainPeriod, state.round, player.id,
                    TransactionType.RIGHTS_ISSUE, command.company, command.quantity,
                    Company.RIGHTS_ISSUE_PRICE, -cost)
                val issueState = state.copy(
                    pendingRightsIssue = if (eligible.isEmpty()) null else
                        PendingRightsIssue(command.company, player.id, eligible)
                )
                val updated = issueState.copy(transactionHistory = issueState.transactionHistory + record)
                return CommandResult.Accepted(advanceAfterTransaction(updated, changedPlayers))
            }

            GameCommand.PlayLoanStockMatured -> {
                if (player.cardsOf(SpecialCardType.LOAN_STOCK_MATURED) <= 0) {
                    return rejected(RejectionReason.SPECIAL_CARD_NOT_HELD)
                }
                changedPlayers[state.activePlayerIndex] = player.copy(
                    cash = player.cash + Company.LOAN_STOCK_MATURED_CREDIT,
                    specialCards = consumeCard(player, SpecialCardType.LOAN_STOCK_MATURED)
                )
                record = TransactionRecord(nextId, state.bargainPeriod, state.round, player.id,
                    TransactionType.LOAN_STOCK_MATURED, null, 0, 0, Company.LOAN_STOCK_MATURED_CREDIT)
            }

            is GameCommand.PlayShareSuspended -> return rejected(RejectionReason.SHARE_SUSPENDED_ONLY_AFTER_TRANSACTIONS)

            is GameCommand.RedeemDebenture -> {
                if (player.cardsOf(SpecialCardType.DEBENTURE) <= 0) {
                    return rejected(RejectionReason.SPECIAL_CARD_NOT_HELD)
                }
                val marketState = state.market[command.company]
                    ?: return rejected(RejectionReason.COMPANY_INSOLVENT)
                if (!marketState.isInsolvent) return rejected(RejectionReason.NO_INSOLVENT_SHARES_FOR_DEBENTURE)
                val quantity = player.sharesIn(command.company)
                if (quantity <= 0) return rejected(RejectionReason.NO_INSOLVENT_SHARES_FOR_DEBENTURE)
                val redemption = quantity * command.company.openingPrice
                changedPlayers[state.activePlayerIndex] = player.copy(
                    cash = player.cash + redemption,
                    holdings = player.holdings + (command.company to 0),
                    specialCards = consumeCard(player, SpecialCardType.DEBENTURE)
                )
                record = TransactionRecord(nextId, state.bargainPeriod, state.round, player.id,
                    TransactionType.DEBENTURE, command.company, quantity, command.company.openingPrice, redemption)
            }

            GameCommand.Pass -> {
                record = TransactionRecord(nextId, state.bargainPeriod, state.round, player.id,
                    TransactionType.PASS, null, 0, 0, 0)
            }
        }

        val updated = state.copy(transactionHistory = state.transactionHistory + record)
        return CommandResult.Accepted(advanceAfterTransaction(updated, changedPlayers))
    }

    private fun playShareSuspended(state: GameState, playerId: PlayerId, company: Company): CommandResult {
        if (state.phase != GamePhase.SETTLEMENT || !state.currencyCardsResolved ||
            state.specialSettlementEffectsResolved) {
            return rejected(RejectionReason.SHARE_SUSPENDED_ONLY_AFTER_TRANSACTIONS)
        }
        if (company in state.shareSuspendedCompanies) {
            return rejected(RejectionReason.COMPANY_ALREADY_SUSPENDED)
        }
        val playerIndex = state.players.indexOfFirst { it.id == playerId }
        if (playerIndex < 0) return rejected(RejectionReason.SPECIAL_CARD_NOT_HELD)
        val player = state.players[playerIndex]
        if (player.cardsOf(SpecialCardType.SHARE_SUSPENDED) <= 0) {
            return rejected(RejectionReason.SPECIAL_CARD_NOT_HELD)
        }
        val current = state.market[company] ?: return rejected(RejectionReason.COMPANY_INSOLVENT)
        val nextPeriod = state.bargainPeriod + 1
        if (nextPeriod > state.configuredBargainPeriods) {
            return rejected(RejectionReason.SHARE_SUSPENDED_ONLY_AFTER_TRANSACTIONS)
        }
        val restoredFromInsolvency = current.isInsolvent
        val frozenPrice = if (restoredFromInsolvency) company.openingPrice else current.price
        val market = state.market + (company to current.copy(
            price = frozenPrice,
            isInsolvent = false,
            latestMovement = if (restoredFromInsolvency) frozenPrice - current.price else 0,
            suspendedForPeriod = nextPeriod
        ))
        val players = state.players.toMutableList()
        players[playerIndex] = player.copy(
            specialCards = consumeCard(player, SpecialCardType.SHARE_SUSPENDED)
        )
        return CommandResult.Accepted(state.copy(
            players = players,
            market = market,
            shareSuspendedCompanies = state.shareSuspendedCompanies + company
        ))
    }


    /** Current company leadership using the approved threshold and tie-break rules. */
    fun leadership(state: GameState, company: Company): CompanyLeadership {
        val chairman = state.players
            .filter { it.sharesIn(company) >= 100 && state.shareRoleThresholds[company]?.get(it.id)?.chairmanReachedAt != null }
            .minWithOrNull(compareBy<PlayerState> { state.shareRoleThresholds.getValue(company).getValue(it.id).chairmanReachedAt }
                .thenBy { state.players.indexOf(it) })?.id
        val director = state.players
            .filter { it.sharesIn(company) in 50..99 && state.shareRoleThresholds[company]?.get(it.id)?.directorReachedAt != null }
            .minWithOrNull(compareByDescending<PlayerState> { it.sharesIn(company) }
                .thenBy { state.shareRoleThresholds.getValue(company).getValue(it.id).directorReachedAt }
                .thenBy { state.players.indexOf(it) })?.id
        return CompanyLeadership(chairman, director)
    }

    /** Begins the review stage after all three Bargain Period rounds are complete. */
    /** Reveals every player's ten private information cards to the settlement process. */
    fun beginSettlementCardReview(state: GameState): GameState =
        beginSettlementCardReview(state, state.players.flatMap { it.informationCards })

    fun beginSettlementCardReview(state: GameState, revealedCards: List<OwnedSharePriceCard>): GameState {
        require(state.phase == GamePhase.SETTLEMENT && state.round == 3) {
            "Card review begins after all three rounds during settlement."
        }
        require(state.settlementCardReview == null) { "Settlement card review has already started." }
        require(revealedCards.all { card -> state.players.any { it.id == card.ownerId } }) {
            "Every revealed card must belong to a game player."
        }
        val handCards = state.players.flatMap { it.informationCards }
        if (handCards.isNotEmpty()) {
            require(revealedCards.map { it.cardId }.toSet() == handCards.map { it.cardId }.toSet()) {
                "Settlement must reveal exactly the share-price cards dealt to players this period."
            }
        }
        val allDealtCards = state.players.flatMap { it.dealtCards }
        val currencyCards = allDealtCards.mapNotNull { it.currencyCard }
        val players = state.players.map { it.copy(informationCards = emptyList()) }
        val newlyDiscarded = revealedCards.map { SharePriceCardInstance(it.cardId, it.card) }
        return state.copy(
            players = players,
            sharePriceDiscardPile = state.sharePriceDiscardPile + newlyDiscarded,
            mixedCardDiscardPile = state.mixedCardDiscardPile,
            revealedCurrencyCards = currencyCards,
            settlementCardReview = SettlementCardReview(revealedCards)
        )
    }

    private fun resolveCompanyCardReview(
        state: GameState,
        command: GameCommand.ResolveCompanyCardReview
    ): CommandResult {
        if (state.phase != GamePhase.SETTLEMENT) return rejected(RejectionReason.GAME_NOT_BARGAINING)
        val review = state.settlementCardReview ?: return rejected(RejectionReason.SETTLEMENT_REVIEW_NOT_STARTED)
        if (command.company in review.completedCompanies) return rejected(RejectionReason.SETTLEMENT_REVIEW_ALREADY_RESOLVED)
        val leadership = leadership(state, command.company)
        val directorId = leadership.director
        val chairmanId = leadership.chairman
        if (command.directorRemovalCardId != null && directorId == null) {
            return rejected(RejectionReason.PLAYER_NOT_AUTHORIZED_FOR_REVIEW)
        }
        if (command.chairmanRemovalCardId != null && chairmanId == null) {
            return rejected(RejectionReason.PLAYER_NOT_AUTHORIZED_FOR_REVIEW)
        }
        val directorCard = command.directorRemovalCardId?.let { id ->
            review.revealedCards.firstOrNull { it.cardId == id && it.card.company == command.company && it.ownerId == directorId }
        }
        if (command.directorRemovalCardId != null && directorCard == null) {
            return rejected(RejectionReason.INVALID_CARD_REMOVAL)
        }
        val chairmanCard = command.chairmanRemovalCardId?.let { id ->
            review.revealedCards.firstOrNull { it.cardId == id && it.card.company == command.company }
        }
        if (command.chairmanRemovalCardId != null && chairmanCard == null) {
            return rejected(RejectionReason.INVALID_CARD_REMOVAL)
        }
        val selected = chairmanCard ?: directorCard
        val removal = selected?.let { card ->
            CompanyCardRemoval(
                cardId = card.cardId,
                removedBy = if (chairmanCard != null) chairmanId!! else directorId!!,
                chairmanOverride = chairmanCard != null && directorCard != null && chairmanCard.cardId != directorCard.cardId
            )
        }
        return CommandResult.Accepted(state.copy(
            settlementCardReview = review.copy(
                removals = if (removal == null) review.removals else review.removals + (command.company to removal),
                completedCompanies = review.completedCompanies + command.company
            )
        ))
    }

    /** Cards shown to the reviewers, grouped by company and ordered most negative to most positive. */
    fun cardsForCompanyReview(state: GameState, company: Company): List<OwnedSharePriceCard> {
        val review = requireNotNull(state.settlementCardReview) { "Settlement card review has not started." }
        return review.revealedCards.filter { it.card.company == company }
            .sortedWith(compareBy<OwnedSharePriceCard> { it.card.movement }.thenBy { it.cardId })
    }

    /** Net price movements after all company card-removal decisions are final. */
    fun reviewedNetMovements(state: GameState): Map<Company, Int> {
        require(state.phase == GamePhase.SETTLEMENT)
        val review = requireNotNull(state.settlementCardReview) { "Settlement card review has not started." }
        require(review.completedCompanies.containsAll(Company.entries)) { "Every company's card review must be completed first." }
        return Company.entries.associateWith { company ->
            review.revealedCards.asSequence()
                .filter { it.card.company == company }
                .filterNot { card -> review.removals[company]?.cardId == card.cardId }
                .sumOf { it.card.movement }
        }
    }

    /** Finalizes reviewed cards and applies the resulting movements in one deterministic step. */
    fun applyReviewedSharePriceMovements(state: GameState): GameState {
        require(!state.reviewedSharePriceMovementsApplied) { "Reviewed share-price movements have already been applied." }
        return applySharePriceMovements(state, reviewedNetMovements(state))
            .copy(reviewedSharePriceMovementsApplied = true)
    }

    /**
     * Applies the net revealed share-price movement during settlement.
     * A Share Suspended company is tradable at its frozen price throughout
     * the period, but its normal movement cards still apply at this settlement.
     * Prices are floored at zero; zero means insolvent.
     */
    fun applySharePriceMovements(
        state: GameState,
        netMovements: Map<Company, Int>
    ): GameState {
        require(state.phase == GamePhase.SETTLEMENT) { "Price movements apply during settlement only." }
        require(!state.sharePriceMovementsResolved) { "Share-price movements have already been applied for this period." }
        val market = state.market.toMutableMap()
        netMovements.forEach { (company, movement) ->
            val previous = market.getValue(company)
            val newPrice = (previous.price + movement).coerceAtLeast(0)
            market[company] = previous.copy(
                price = newPrice,
                isInsolvent = newPrice == 0,
                latestMovement = newPrice - previous.price,
                suspendedForPeriod = null
            )
        }
        // A suspended company with no movement cards still completes its freeze period.
        market.replaceAll { _, value ->
            if (value.suspendedForPeriod == state.bargainPeriod) value.copy(suspendedForPeriod = null)
            else value
        }
        return state.copy(market = market, sharePriceMovementsResolved = true)
    }

    /**
     * Resolves the revealed currency cards once during settlement. A positive
     * net applies +10% to each player's cash in hand; a negative net applies
     * -10%; a zero net leaves cash unchanged. Each adjustment is rounded to
     * the nearest ₹5, with exact halfway values rounded upward.
     */
    fun applyCurrencyCards(state: GameState, cards: List<CurrencyCard>): GameState {
        require(state.phase == GamePhase.SETTLEMENT) { "Currency cards resolve during settlement only." }
        require(state.sharePriceMovementsResolved && state.reviewedSharePriceMovementsApplied) {
            "Complete the reviewed share-price movement stage before currency cards."
        }
        require(!state.currencyCardsResolved) { "Currency cards have already been resolved for this period." }
        val net = cards.sumOf { it.percentage }
        val direction = when {
            net > 0 -> 1
            net < 0 -> -1
            else -> 0
        }
        val players = if (direction == 0) state.players else state.players.map { player ->
            val roundedTenPercent = ((player.cash + 25) / 50) * 5
            player.copy(cash = player.cash + direction * roundedTenPercent)
        }
        return state.copy(players = players, currencyCardsResolved = true, currencyCardNetPercentage = net)
    }

    /**
     * Records the public market outcome after price movements and currency
     * cards have both been resolved. The entry is shared and idempotency is
     * enforced by allowing exactly one record per Bargain Period.
     */
    fun completeSpecialSettlementEffects(state: GameState): GameState {
        require(state.phase == GamePhase.SETTLEMENT) { "Special settlement effects resolve during settlement." }
        require(state.reviewedSharePriceMovementsApplied && state.currencyCardsResolved) {
            "Resolve reviewed share-price movements and currency cards first."
        }
        require(!state.specialSettlementEffectsResolved) { "Special settlement effects are already complete." }
        val expiredCards = state.players.flatMap { it.dealtCards }.map { it.withoutOwner() }
        val players = state.players.map { it.copy(dealtCards = emptyList(), specialCards = emptyMap()) }
        return state.copy(
            players = players,
            mixedCardDiscardPile = state.mixedCardDiscardPile + expiredCards,
            specialSettlementEffectsResolved = true
        )
    }

    fun recordMarketHistory(state: GameState): GameState {
        require(state.phase == GamePhase.SETTLEMENT) { "Market history is recorded during settlement." }
        require(state.reviewedSharePriceMovementsApplied) {
            "Complete all company card reviews and apply reviewed price movements first."
        }
        require(state.currencyCardsResolved) { "Resolve currency cards before recording settlement history." }
        require(state.specialSettlementEffectsResolved) {
            "Complete Share Suspended and other special settlement effects before recording history."
        }
        require(state.marketHistory.none { it.bargainPeriod == state.bargainPeriod }) {
            "Market history for this Bargain Period has already been recorded."
        }
        val entry = MarketHistoryEntry(
            bargainPeriod = state.bargainPeriod,
            companies = Company.entries.associateWith { company ->
                val marketState = state.market.getValue(company)
                CompanyMarketHistory(
                    price = marketState.price,
                    movement = marketState.latestMovement ?: 0,
                    isInsolvent = marketState.isInsolvent,
                    suspendedForNextPeriod = marketState.suspendedForPeriod == state.bargainPeriod + 1
                )
            },
            currencyCardNetPercentage = requireNotNull(state.currencyCardNetPercentage) { "Currency-card result is missing." }
        )
        return state.copy(marketHistory = state.marketHistory + entry)
    }

    /** Completes the final configured Bargain Period after its full settlement is recorded. */
    fun completeGame(state: GameState): GameState {
        require(state.phase == GamePhase.SETTLEMENT) { "A game can be completed only after its final settlement." }
        require(state.bargainPeriod == state.configuredBargainPeriods) {
            "The configured Bargain Periods are not complete."
        }
        require(state.marketHistory.any { it.bargainPeriod == state.bargainPeriod }) {
            "Record the final settlement in shared market history before completing the game."
        }
        require(state.specialSettlementEffectsResolved) {
            "Complete all settlement effects before completing the game."
        }
        return state.copy(phase = GamePhase.COMPLETED)
    }

    /**
     * Starts the next Bargain Period after settlement. A suspended company's
     * price remains tradable at its frozen/restored price for that whole period.
     */
    /** Physical cards available for the session layer to shuffle before the next deal. */
    fun sharePriceCardsAvailableForNextPeriod(state: GameState): List<SharePriceCardInstance> =
        state.sharePriceDrawPile + state.sharePriceDiscardPile + state.players.flatMap { player ->
            player.informationCards.map { SharePriceCardInstance(it.cardId, it.card) }
        }

    /** All physical mixed cards available after the current period's hands expire. */
    fun mixedCardsAvailableForNextPeriod(state: GameState): List<MixedGameCard> =
        state.mixedCardDrawPile + state.mixedCardDiscardPile

    /** Re-shuffles the complete mixed inventory and privately deals ten cards to each player. */
    fun beginNextMixedBargainPeriod(state: GameState, shuffledDeck: List<MixedGameCard>): GameState {
        require(state.phase == GamePhase.SETTLEMENT) { "The previous period must be settled first." }
        require(state.marketHistory.any { it.bargainPeriod == state.bargainPeriod }) {
            "Record the completed settlement before starting the next period."
        }
        require(state.specialSettlementEffectsResolved) { "Complete settlement effects before starting the next period." }
        require(state.bargainPeriod < state.configuredBargainPeriods) { "The configured game is complete." }
        val available = mixedCardsAvailableForNextPeriod(state).associate { it.cardId to it.withoutOwner() }
        val supplied = shuffledDeck.associate { it.cardId to it.withoutOwner() }
        require(shuffledDeck.size == available.size && supplied == available && shuffledDeck.all { it.ownerId == null }) {
            "Next-period mixed deck must preserve every physical card exactly once."
        }
        require(shuffledDeck.size >= state.players.size * 10) { "Not enough cards to deal ten cards to every player." }
        val dealt = shuffledDeck.take(state.players.size * 10)
        val players = state.players.mapIndexed { index, player ->
            val hand = dealt.drop(index * 10).take(10).map { it.copy(ownerId = player.id) }
            val prices = hand.mapNotNull { card ->
                card.sharePriceCard?.let { OwnedSharePriceCard(card.cardId, it, player.id) }
            }
            val specials = hand.mapNotNull { it.specialCardType }.groupingBy { it }.eachCount()
            player.copy(informationCards = prices, dealtCards = hand, specialCards = specials)
        }
        val nextStartingPlayer = (state.startingPlayerIndex + 1) % state.players.size
        val market = state.market.mapValues { (_, marketState) ->
            if (marketState.suspendedForPeriod == state.bargainPeriod + 1) marketState
            else marketState.copy(suspendedForPeriod = null)
        }
        return state.copy(
            bargainPeriod = state.bargainPeriod + 1,
            round = 1,
            startingPlayerIndex = nextStartingPlayer,
            activePlayerIndex = nextStartingPlayer,
            players = players,
            mixedCardDrawPile = shuffledDeck.drop(dealt.size),
            mixedCardDiscardPile = emptyList(),
            revealedCurrencyCards = emptyList(),
            sharePriceDrawPile = emptyList(),
            sharePriceDiscardPile = emptyList(),
            transactionsRemainingByPlayer = state.players.associate { it.id to 1 },
            phase = GamePhase.BARGAINING,
            pendingRightsIssue = null,
            shareSuspendedCompanies = emptySet(),
            currencyCardsResolved = false,
            currencyCardNetPercentage = null,
            settlementCardReview = null,
            sharePriceMovementsResolved = false,
            reviewedSharePriceMovementsApplied = false,
            specialSettlementEffectsResolved = false,
            market = market
        )
    }

    /** Starts the next period using a shuffled permutation supplied by the session layer. */
    fun beginNextBargainPeriod(
        state: GameState,
        shuffledSharePriceDeck: List<SharePriceCardInstance>
    ): GameState {
        require(state.phase == GamePhase.SETTLEMENT) { "The previous period must be settled first." }
        require(state.marketHistory.any { it.bargainPeriod == state.bargainPeriod }) {
            "Record the completed settlement in shared market history before starting the next period."
        }
        require(state.specialSettlementEffectsResolved) { "Complete settlement effects before starting the next period." }
        require(state.bargainPeriod < state.configuredBargainPeriods) { "The configured game is complete." }
        val nextPeriod = state.bargainPeriod + 1
        val availableCards = state.sharePriceDrawPile + state.sharePriceDiscardPile + state.players.flatMap { player ->
            player.informationCards.map { SharePriceCardInstance(it.cardId, it.card) }
        }
        val availableById = availableCards.associate { it.cardId to it.card }
        val shuffledById = shuffledSharePriceDeck.associate { it.cardId to it.card }
        require(shuffledSharePriceDeck.size == availableCards.size && shuffledById == availableById) {
            "Next-period deck must preserve every physical card and contain each one exactly once."
        }
        val dealt = shuffledSharePriceDeck.take(state.players.size * 10)
        require(dealt.size == state.players.size * 10) { "Not enough information cards to deal every player." }
        val playersWithCards = state.players.mapIndexed { index, player ->
            player.copy(informationCards = dealt.drop(index * 10).take(10).map {
                OwnedSharePriceCard(it.cardId, it.card, player.id)
            })
        }
        val nextStartingPlayer = (state.startingPlayerIndex + 1) % state.players.size
        val market = state.market.mapValues { (_, marketState) ->
            if (marketState.suspendedForPeriod == nextPeriod) marketState
            else marketState.copy(suspendedForPeriod = null)
        }
        return state.copy(
            bargainPeriod = nextPeriod,
            round = 1,
            startingPlayerIndex = nextStartingPlayer,
            activePlayerIndex = nextStartingPlayer,
            players = playersWithCards,
            sharePriceDrawPile = shuffledSharePriceDeck.drop(dealt.size),
            sharePriceDiscardPile = emptyList(),
            transactionsRemainingByPlayer = state.players.associate { it.id to 1 },
            phase = GamePhase.BARGAINING,
            pendingRightsIssue = null,
            shareSuspendedCompanies = emptySet(),
            currencyCardsResolved = false,
            currencyCardNetPercentage = null,
            settlementCardReview = null,
            sharePriceMovementsResolved = false,
            reviewedSharePriceMovementsApplied = false,
            specialSettlementEffectsResolved = false,
            market = market
        )
    }

    private fun resolveRightsIssue(state: GameState, player: PlayerState, quantity: Int?): CommandResult {
        val pending = state.pendingRightsIssue ?: return rejected(RejectionReason.NO_RIGHTS_ISSUE_OFFER)
        if (quantity == null) {
            val resolved = pending.copy(resolvedPlayerIds = pending.resolvedPlayerIds + player.id)
            return CommandResult.Accepted(state.copy(
                pendingRightsIssue = if (resolved.resolvedPlayerIds.size == resolved.eligiblePlayerIds.size) null else resolved
            ))
        }
        if (state.market.getValue(pending.company).isInsolvent) {
            return rejected(RejectionReason.COMPANY_INSOLVENT)
        }
        val held = player.sharesIn(pending.company)
        val entitlement = held / 2
        if (quantity <= 0 || quantity > entitlement ||
            held + quantity > Company.MAX_SHARES_PER_PLAYER_PER_COMPANY) {
            return rejected(RejectionReason.INVALID_RIGHTS_ISSUE_QUANTITY)
        }
        val cost = quantity * Company.RIGHTS_ISSUE_PRICE
        if (cost > player.cash) return rejected(RejectionReason.INSUFFICIENT_CASH)
        val updatedPending = pending.copy(resolvedPlayerIds = pending.resolvedPlayerIds + player.id)
        val nextId = (state.transactionHistory.lastOrNull()?.id ?: 0L) + 1L
        val record = TransactionRecord(nextId, state.bargainPeriod, state.round, player.id,
            TransactionType.RIGHTS_ISSUE, pending.company, quantity, Company.RIGHTS_ISSUE_PRICE, -cost)
        val players = state.players.toMutableList()
        players[state.activePlayerIndex] = player.copy(
            cash = player.cash - cost,
            holdings = player.holdings + (pending.company to held + quantity)
        )
        val updated = state.copy(
            pendingRightsIssue = if (updatedPending.resolvedPlayerIds.size == updatedPending.eligiblePlayerIds.size) null else updatedPending,
            transactionHistory = state.transactionHistory + record
        )
        return CommandResult.Accepted(advanceAfterTransaction(updated, players))
    }

    private fun seedRoleThresholds(players: List<PlayerState>): Map<Company, Map<PlayerId, ShareRoleThresholds>> =
        Company.entries.mapNotNull { company ->
            val entries = players.mapNotNull { player ->
                val shares = player.sharesIn(company)
                if (shares < 50) null else player.id to ShareRoleThresholds(
                    directorReachedAt = 0L,
                    chairmanReachedAt = if (shares >= 100) 0L else null
                )
            }.toMap()
            if (entries.isEmpty()) null else company to entries
        }.toMap()

    private fun refreshRoleThresholds(state: GameState, updatedPlayers: List<PlayerState>): Map<Company, Map<PlayerId, ShareRoleThresholds>> {
        val transaction = state.transactionHistory.lastOrNull()
        return Company.entries.mapNotNull { company ->
            val entries = state.shareRoleThresholds[company].orEmpty().toMutableMap()
            state.players.forEachIndexed { index, oldPlayer ->
                val newShares = updatedPlayers[index].sharesIn(company)
                val oldShares = oldPlayer.sharesIn(company)
                val prior = entries[oldPlayer.id] ?: ShareRoleThresholds()
                val isActor = transaction?.playerId == oldPlayer.id && transaction.company == company
                val sequence = if (isActor) transaction.id else (transaction?.id ?: 0L) + index + 1L
                val directorAt = when {
                    newShares < 50 -> null
                    oldShares < 50 -> sequence
                    else -> prior.directorReachedAt ?: sequence
                }
                val chairmanAt = when {
                    newShares < 100 -> null
                    oldShares < 100 -> sequence
                    else -> prior.chairmanReachedAt ?: sequence
                }
                if (directorAt == null && chairmanAt == null) entries.remove(oldPlayer.id)
                else entries[oldPlayer.id] = ShareRoleThresholds(directorAt, chairmanAt)
            }
            if (entries.isEmpty()) null else company to entries.toMap()
        }.toMap()
    }

    private fun clockwisePlayerIndices(state: GameState): List<Int> =
        (state.players.indices).map { offset -> (state.activePlayerIndex + offset) % state.players.size }

    private fun consumeCard(player: PlayerState, type: SpecialCardType): Map<SpecialCardType, Int> {
        val remaining = player.cardsOf(type) - 1
        return if (remaining == 0) player.specialCards - type
        else player.specialCards + (type to remaining)
    }

    private fun rejected(reason: RejectionReason) = CommandResult.Rejected(reason)

    private fun advanceAfterTransaction(state: GameState, players: List<PlayerState>): GameState {
        val currentPlayer = state.players[state.activePlayerIndex]
        val remaining = state.transactionsRemainingByPlayer.toMutableMap()
        remaining[currentPlayer.id] = (remaining[currentPlayer.id] ?: 0) - 1

        val nextPlayerIndex = (state.activePlayerIndex + 1) % state.players.size
        val nextPlayer = players[nextPlayerIndex]
        if ((remaining[nextPlayer.id] ?: 0) > 0) {
            return state.copy(players = players, activePlayerIndex = nextPlayerIndex,
                transactionsRemainingByPlayer = remaining,
                shareRoleThresholds = refreshRoleThresholds(state, players))
        }

        if (remaining.values.all { it == 0 }) {
            if (state.round < 3) {
                return state.copy(players = players, round = state.round + 1,
                    activePlayerIndex = state.startingPlayerIndex,
                    transactionsRemainingByPlayer = players.associate { it.id to 1 },
                    pendingRightsIssue = null,
                    shareRoleThresholds = refreshRoleThresholds(state, players))
            }
            return state.copy(players = players, phase = GamePhase.SETTLEMENT,
                transactionsRemainingByPlayer = remaining,
                shareRoleThresholds = refreshRoleThresholds(state, players))
        }

        return state.copy(players = players, activePlayerIndex = nextPlayerIndex,
            transactionsRemainingByPlayer = remaining,
            shareRoleThresholds = refreshRoleThresholds(state, players))
    }
}

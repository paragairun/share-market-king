package sharemarketking.network

import sharemarketking.game.CommandResult
import sharemarketking.game.Company
import sharemarketking.game.GameCommand
import sharemarketking.game.GameEngine
import sharemarketking.game.GamePhase
import sharemarketking.game.GameState
import sharemarketking.game.PlayerId

/**
 * In-memory authoritative session core. Android transports (Wi-Fi Direct or local
 * Wi-Fi) deliver envelopes here; they do not own or mutate game state themselves.
 *
 * This class intentionally exposes only PlayerGameView projections to callers.
 */
class HostSession(initialState: GameState) {
    private var state: GameState = initialState
    private var revision: Long = 0
    private val processedCommands = linkedMapOf<String, Pair<ClientCommandEnvelope, SessionReply>>()

    @Synchronized
    fun currentRevision(): Long = revision

    @Synchronized
    fun viewFor(playerId: PlayerId) = GameEngine.viewForPlayer(state, playerId)

    /** Public-only market projection for a TV or shared Trading Floor screen. */
    @Synchronized
    fun publicTradingFloor(): PublicTradingFloorView = PublicTradingFloorView(
        revision = revision,
        bargainPeriod = state.bargainPeriod,
        round = state.round,
        phase = state.phase,
        companies = Company.entries.map { company ->
            val market = state.market.getValue(company)
            PublicCompanyRow(
                company = company,
                currentPrice = market.price,
                latestMovement = market.latestMovement,
                isInsolvent = market.isInsolvent,
                holdings = state.players.map { player ->
                    PublicCompanyHolding(
                        playerId = player.id.value,
                        displayName = player.displayName,
                        shares = player.sharesIn(company)
                    )
                }
            )
        },
        marketHistory = state.marketHistory.toList()
    )

    @Synchronized
    fun submit(envelope: ClientCommandEnvelope): SessionReply {
        require(envelope.commandId.isNotBlank()) { "Command ID cannot be blank." }
        require(envelope.commandId.length <= 128) { "Command ID is too long." }

        val cached = processedCommands[envelope.commandId]
        if (cached != null) {
            if (cached.first == envelope) return cached.second
            return reply(
                envelope.commandId,
                accepted = false,
                rejectionCode = "COMMAND_ID_REUSED",
                actorId = envelope.actorId
            )
        }

        if (state.players.none { it.id == envelope.actorId }) {
            return reply(envelope.commandId, false, "UNKNOWN_PLAYER", null)
        }
        if (!isAuthorized(envelope.actorId, envelope.command)) {
            return cache(envelope, reply(envelope.commandId, false, "NOT_YOUR_TURN_OR_ROLE", envelope.actorId))
        }

        val result = GameEngine.apply(state, envelope.command)
        val response = when (result) {
            is CommandResult.Accepted -> {
                state = result.state
                revision += 1
                reply(envelope.commandId, true, null, envelope.actorId)
            }
            is CommandResult.Rejected -> reply(
                envelope.commandId,
                false,
                result.reason.name,
                envelope.actorId
            )
        }
        return cache(envelope, response)
    }

    private fun isAuthorized(actorId: PlayerId, command: GameCommand): Boolean {
        return when (command) {
            is GameCommand.ResolveCompanyCardReview -> {
                val leadership = GameEngine.leadership(state, command.company)
                when {
                    command.chairmanRemovalCardId != null -> leadership.chairman == actorId
                    command.directorRemovalCardId != null -> leadership.director == actorId
                    else -> leadership.chairman == actorId || leadership.director == actorId
                }
            }
            is GameCommand.PlayShareSuspended ->
                state.phase == GamePhase.SETTLEMENT &&
                    state.transactionsRemainingByPlayer.values.all { it == 0 } &&
                    command.playerId == actorId
            else -> state.players.getOrNull(state.activePlayerIndex)?.id == actorId
        }
    }

    private fun reply(
        commandId: String,
        accepted: Boolean,
        rejectionCode: String?,
        actorId: PlayerId?
    ): SessionReply = SessionReply(
        commandId = commandId,
        accepted = accepted,
        rejectionCode = rejectionCode,
        revision = revision,
        playerView = actorId?.let { id ->
            state.players.firstOrNull { it.id == id }?.let { GameEngine.viewForPlayer(state, id) }
        }
    )

    private fun cache(envelope: ClientCommandEnvelope, reply: SessionReply): SessionReply {
        processedCommands[envelope.commandId] = envelope to reply
        return reply
    }
}

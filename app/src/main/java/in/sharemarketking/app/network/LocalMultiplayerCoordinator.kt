package sharemarketking.app.network

import android.content.Context
import android.net.wifi.p2p.WifiP2pDevice
import sharemarketking.game.GameCommand
import sharemarketking.game.GameState
import sharemarketking.game.PlayerGameView
import sharemarketking.game.PlayerId
import sharemarketking.network.AuthenticatedSessionGateway
import sharemarketking.network.HostSession
import sharemarketking.network.LocalRoomHostProtocol
import sharemarketking.network.LocalRoomMessage
import sharemarketking.network.RoomChallenge
import sharemarketking.network.RoomCredential
import sharemarketking.network.RoomProof
import sharemarketking.network.SessionReply
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * Binds the authenticated room protocol to Android Wi-Fi Direct sockets.
 *
 * Host mode owns the only authoritative GameState. Remote devices receive only their
 * own PlayerGameView and the separate public Trading Floor projection.
 */
class LocalMultiplayerCoordinator private constructor(
    context: Context,
    private val listener: Listener,
    private val clientCredential: RoomCredential?
) : WifiDirectTransport.Listener, AutoCloseable {

    interface Listener {
        fun onPeersAvailable(peers: List<WifiP2pDevice>) {}
        fun onConnected() {}
        fun onDisconnected() {}
        fun onPlayerView(view: PlayerGameView, revision: Long) {}
        fun onPublicFloor(floor: sharemarketking.network.PublicTradingFloorView) {}
        fun onSessionReply(reply: SessionReply) {}
        fun onHostStateChanged(state: GameState, revision: Long) {}
        fun onError(message: String)
    }

    private val appContext = context.applicationContext
    private val scheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()
    @Volatile private var transport: WifiDirectTransport? = null
    @Volatile private var hostSession: HostSession? = null
    @Volatile private var hostProtocol: LocalRoomHostProtocol? = null
    @Volatile private var hostGateway: AuthenticatedSessionGateway? = null
    @Volatile private var hostPlayerId: PlayerId? = null
    @Volatile private var clientConnectionId: String? = null
    @Volatile private var authenticated = false
    private val heartbeatStarted = AtomicBoolean(false)
    @Volatile private var closed = false

    data class HostRoom(
        val roomId: String,
        val hostPlayerId: PlayerId,
        /** Invitation payload keyed by the invited player's stable ID. */
        val invitations: Map<PlayerId, String>
    )

    /**
     * Starts a host room. The supplied state must already be initialized by GameEngine.
     * The host is local; every other player receives a separate invitation secret.
     */
    fun startHosting(initialState: GameState, localHostPlayerId: PlayerId): HostRoom {
        check(!closed && transport == null) { "A room is already active or this coordinator is closed." }
        require(initialState.players.any { it.id == localHostPlayerId }) { "Host player is not in this game." }
        val roomId = RoomCredential.newRoomId()
        val credentials = initialState.players
            .filterNot { it.id == localHostPlayerId }
            .map { RoomCredential.create(roomId, it.id.value) }
        require(credentials.isNotEmpty()) { "A local multiplayer room needs at least one remote player." }

        val session = HostSession(initialState)
        val gateway = AuthenticatedSessionGateway(session, roomId, credentials)
        hostSession = session
        hostGateway = gateway
        hostProtocol = LocalRoomHostProtocol(gateway, session)
        hostPlayerId = localHostPlayerId
        transport = WifiDirectTransport(appContext, this)
        transport?.createHostGroup()

        scheduler.scheduleAtFixedRate({
            if (!closed) {
                runCatching {
                    hostProtocol?.expireDisconnectedPlayers(System.currentTimeMillis())
                    publishHostSnapshots()
                }.onFailure { listener.onError("Reconnect handling failed: ${it.message ?: "unknown error"}") }
            }
        }, 1, 1, TimeUnit.SECONDS)

        return HostRoom(
            roomId = roomId,
            hostPlayerId = localHostPlayerId,
            invitations = credentials.associate { PlayerId(it.playerId) to it.encodeInvite() }
        )
    }

    /** Starts discovery on a joining phone after decoding its private invitation. */
    fun startJoining() {
        check(!closed && clientCredential != null) { "This coordinator was not created with a room invitation." }
        check(transport == null) { "A room connection is already active." }
        transport = WifiDirectTransport(appContext, this)
        transport?.startPeerDiscovery()
    }

    fun requestPeers() {
        check(!closed)
        transport?.requestPeers() ?: listener.onError("Start room discovery first.")
    }

    fun joinPeer(deviceAddress: String) {
        check(!closed)
        transport?.joinPeer(deviceAddress) ?: listener.onError("Start room discovery first.")
    }

    /** Submit a player action from a joining phone; identity is bound by the authenticated socket. */
    fun submit(command: GameCommand): String {
        check(!closed && authenticated) { "Join and authenticate to the room before playing." }
        val connectionId = clientConnectionId ?: error("No active host connection.")
        val commandId = UUID.randomUUID().toString()
        transport?.send(connectionId, LocalRoomMessage.encode(LocalRoomMessage.Command(commandId, command)))
            ?: error("The room connection is unavailable.")
        return commandId
    }

    /** Public-only snapshot for the TV presentation controller. */
    fun currentPublicTradingFloor(): sharemarketking.network.PublicTradingFloorView? =
        hostSession?.publicTradingFloor()

    /** Host-local player actions enter the same authoritative session as remote commands. */
    fun submitHostCommand(command: GameCommand): SessionReply {
        val session = hostSession ?: error("This device is not hosting a room.")
        val playerId = hostPlayerId ?: error("The host player is not configured.")
        val reply = session.submitHostCommand(UUID.randomUUID().toString(), playerId, command)
        publishHostSnapshots()
        listener.onHostStateChanged(session.hostStateSnapshot(), session.currentRevision())
        return reply
    }

    /**
     * Host-only settlement orchestration. This runs existing GameEngine transitions
     * against the same authoritative state; it does not create a second game copy.
     */
    fun applyHostTransition(transform: (GameState) -> GameState): GameState {
        val session = hostSession ?: error("This device is not hosting a room.")
        val updated = session.applyHostTransition(transform)
        publishHostSnapshots()
        listener.onHostStateChanged(updated, session.currentRevision())
        return updated
    }

    private fun publishHostSnapshots() {
        val session = hostSession ?: return
        val gateway = hostGateway ?: return
        val activeTransport = transport ?: return
        gateway.authenticatedConnections().forEach { (connectionId, playerId) ->
            runCatching {
                val message = LocalRoomMessage.Authenticated(
                    playerId = playerId.value,
                    revision = session.currentRevision(),
                    playerView = session.viewFor(playerId)
                )
                activeTransport.send(connectionId, LocalRoomMessage.encode(message))
            }.onFailure {
                listener.onError("Could not update a connected player: ${it.message ?: "unknown error"}")
            }
        }
        runCatching {
            activeTransport.broadcast(LocalRoomMessage.encode(
                LocalRoomMessage.PublicFloor(session.publicTradingFloor())
            ))
        }.onFailure {
            listener.onError("Could not update the public Trading Floor: ${it.message ?: "unknown error"}")
        }
        listener.onHostStateChanged(session.hostStateSnapshot(), session.currentRevision())
    }

    override fun onPeersAvailable(peers: List<WifiP2pDevice>) {
        listener.onPeersAvailable(peers)
    }

    override fun onGroupFormed(isGroupOwner: Boolean, ownerAddress: String) {
        if (isGroupOwner) {
            listener.onConnected()
        }
    }

    override fun onConnected(connectionId: String, isHost: Boolean) {
        if (isHost) return
        clientConnectionId = connectionId
        val credential = clientCredential ?: return
        runCatching {
            transport?.send(
                connectionId,
                LocalRoomMessage.encode(LocalRoomMessage.Hello(playerId = credential.playerId))
            )
        }.onFailure { listener.onError("Could not start room authentication: ${it.message ?: "unknown error"}") }
    }

    override fun onMessage(connectionId: String, payload: ByteArray) {
        val message = runCatching { LocalRoomMessage.decode(payload) }.getOrElse {
            listener.onError("The room sent an unreadable message.")
            return
        }
        val protocol = hostProtocol
        if (protocol != null) {
            val response = protocol.receive(connectionId, message, System.currentTimeMillis())
            runCatching { transport?.send(connectionId, LocalRoomMessage.encode(response)) }
                .onFailure { listener.onError("Could not reply to a player: ${it.message ?: "unknown error"}") }
            if (message is LocalRoomMessage.Command && response is LocalRoomMessage.Reply && response.value.accepted) {
                publishHostSnapshots()
            } else if (message is LocalRoomMessage.Proof && response is LocalRoomMessage.Authenticated) {
                publishHostSnapshots()
            }
            return
        }

        when (message) {
            is LocalRoomMessage.Challenge -> {
                val credential = clientCredential ?: return
                val challenge = RoomChallenge(
                    message.roomId, message.playerId, message.nonce, message.issuedAtMillis
                )
                val proof = RoomProof.create(credential, challenge)
                runCatching {
                    transport?.send(connectionId, LocalRoomMessage.encode(LocalRoomMessage.Proof(proof)))
                }.onFailure { listener.onError("Could not authenticate with the host: ${it.message ?: "unknown error"}") }
            }
            is LocalRoomMessage.Authenticated -> {
                val firstAuthentication = !authenticated
                authenticated = true
                listener.onPlayerView(message.playerView, message.revision)
                if (firstAuthentication) listener.onConnected()
                // The host uses this envelope for each private snapshot update. Start
                // exactly one heartbeat task, not one task for every state update.
                if (heartbeatStarted.compareAndSet(false, true)) {
                    scheduler.scheduleAtFixedRate({
                        if (!closed && authenticated) {
                            runCatching {
                                clientConnectionId?.let { id ->
                                    transport?.send(id, LocalRoomMessage.encode(LocalRoomMessage.Heartbeat(System.currentTimeMillis())))
                                }
                            }.onFailure { listener.onError("Room heartbeat failed: ${it.message ?: "unknown error"}") }
                        }
                    }, 10, 10, TimeUnit.SECONDS)
                }
            }
            is LocalRoomMessage.Reply -> {
                listener.onSessionReply(message.value)
                message.value.playerView?.let { listener.onPlayerView(it, message.value.revision) }
            }
            is LocalRoomMessage.PublicFloor -> listener.onPublicFloor(message.value)
            is LocalRoomMessage.Error -> listener.onError(message.message)
            is LocalRoomMessage.HeartbeatAck -> Unit
            else -> listener.onError("Unexpected message received from the host.")
        }
    }

    override fun onDisconnected(connectionId: String) {
        if (connectionId == clientConnectionId) {
            authenticated = false
            clientConnectionId = null
            listener.onDisconnected()
        }
        hostProtocol?.disconnected(connectionId, System.currentTimeMillis())
    }

    override fun onError(message: String) {
        listener.onError(message)
    }

    override fun close() {
        if (closed) return
        closed = true
        authenticated = false
        scheduler.shutdownNow()
        transport?.close()
        transport = null
        hostSession = null
        hostGateway = null
        hostProtocol = null
    }

    companion object {
        fun host(
            context: Context,
            listener: Listener
        ): LocalMultiplayerCoordinator = LocalMultiplayerCoordinator(context, listener, null)

        fun join(
            context: Context,
            invitation: String,
            listener: Listener
        ): LocalMultiplayerCoordinator = LocalMultiplayerCoordinator(
            context,
            listener,
            RoomCredential.decodeInvite(invitation)
        )

        fun requiredRuntimePermissions(): Array<String> =
            WifiDirectTransport.requiredRuntimePermissions()
    }
}

package sharemarketking.app.network

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.NetworkInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pDeviceList
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Wi-Fi Direct peer discovery and multi-peer TCP transport.
 *
 * This class owns connectivity only. It does not know about GameState or game rules.
 * The caller must obtain the runtime permissions returned by [requiredRuntimePermissions]
 * before invoking discovery or group operations.
 */
class WifiDirectTransport(
    context: Context,
    private val listener: Listener,
    private val port: Int = DEFAULT_PORT
) : AutoCloseable {

    interface Listener {
        fun onPeersAvailable(peers: List<WifiP2pDevice>)
        fun onGroupFormed(isGroupOwner: Boolean, ownerAddress: String)
        fun onConnected(connectionId: String, isHost: Boolean)
        fun onMessage(connectionId: String, payload: ByteArray)
        fun onDisconnected(connectionId: String)
        fun onError(message: String)
    }

    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
        ?: throw IllegalStateException("Wi-Fi Direct is not supported on this device.")
    private val channel = manager.initialize(appContext, Looper.getMainLooper(), null)
        ?: throw IllegalStateException("Android could not initialize Wi-Fi Direct.")
    private val mainHandler = Handler(Looper.getMainLooper())
    private val hostGroupRequestInFlight = AtomicBoolean(false)
    private val executor: ExecutorService = Executors.newCachedThreadPool()
    private val closed = AtomicBoolean(false)
    private val serverStarted = AtomicBoolean(false)
    private val clientConnecting = AtomicBoolean(false)
    private val receiverRegistered = AtomicBoolean(false)
    @Volatile private var serverSocket: ServerSocket? = null
    private val connections = ConcurrentHashMap<String, Socket>()
    private val outputStreams = ConcurrentHashMap<String, DataOutputStream>()
    private val outputLocks = ConcurrentHashMap<String, Any>()

    private val peerListListener = WifiP2pManager.PeerListListener { devices: WifiP2pDeviceList ->
        listener.onPeersAvailable(devices.deviceList.toList())
    }

    private val connectionInfoListener = WifiP2pManager.ConnectionInfoListener { info: WifiP2pInfo ->
        if (!info.groupFormed || info.groupOwnerAddress == null || closed.get()) return@ConnectionInfoListener
        val ownerAddress = info.groupOwnerAddress.hostAddress ?: return@ConnectionInfoListener
        listener.onGroupFormed(info.isGroupOwner, ownerAddress)
        if (info.isGroupOwner) {
            startServer()
        } else {
            connectToOwner(ownerAddress)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val state = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
                    if (state == WifiP2pManager.WIFI_P2P_STATE_DISABLED) {
                        closeAllConnections()
                        listener.onError("Wi-Fi Direct is turned off on this device.")
                    }
                }
                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    if (hasRequiredPermissions()) {
                        manager.requestPeers(channel, peerListListener)
                    } else {
                        listener.onError("Nearby-device permission is required to discover players.")
                    }
                }
                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    val networkInfo = if (Build.VERSION.SDK_INT >= 33) {
                        intent.getParcelableExtra(WifiP2pManager.EXTRA_NETWORK_INFO, NetworkInfo::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(WifiP2pManager.EXTRA_NETWORK_INFO) as? NetworkInfo
                    }
                    if (networkInfo?.isConnected == true && hasRequiredPermissions()) {
                        manager.requestConnectionInfo(channel, connectionInfoListener)
                    } else if (networkInfo?.isConnected == false) {
                        closeAllConnections()
                    }
                }
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            appContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            appContext.registerReceiver(receiver, filter)
        }
        receiverRegistered.set(true)
    }

    fun startPeerDiscovery() {
        ensureOpenAndPermitted()
        manager.discoverPeers(channel, actionListener("Peer discovery"))
    }

    fun requestPeers() {
        ensureOpenAndPermitted()
        manager.requestPeers(channel, peerListListener)
    }

    /**
     * Creates a Wi-Fi Direct group on this device; it becomes the session host.
     * Android can return BUSY when a previous group is still being torn down. Check
     * for and remove that stale group first, then make a small number of delayed retries.
     */
    fun createHostGroup() {
        ensureOpenAndPermitted()
        if (!hostGroupRequestInFlight.compareAndSet(false, true)) return
        prepareAndCreateHostGroup(attempt = 0)
    }

    private fun prepareAndCreateHostGroup(attempt: Int) {
        if (closed.get()) {
            hostGroupRequestInFlight.set(false)
            return
        }
        manager.requestGroupInfo(channel) { existingGroup ->
            if (closed.get()) {
                hostGroupRequestInFlight.set(false)
                return@requestGroupInfo
            }
            if (existingGroup != null) {
                manager.removeGroup(channel, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        createHostGroupAttempt(attempt)
                    }

                    override fun onFailure(reason: Int) {
                        retryOrFailHostGroup(attempt, reason)
                    }
                })
            } else {
                createHostGroupAttempt(attempt)
            }
        }
    }

    private fun createHostGroupAttempt(attempt: Int) {
        if (closed.get()) {
            hostGroupRequestInFlight.set(false)
            return
        }
        manager.createGroup(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                hostGroupRequestInFlight.set(false)
            }

            override fun onFailure(reason: Int) {
                retryOrFailHostGroup(attempt, reason)
            }
        })
    }

    private fun retryOrFailHostGroup(attempt: Int, reason: Int) {
        if (reason == WifiP2pManager.BUSY && attempt < MAX_HOST_GROUP_RETRIES && !closed.get()) {
            mainHandler.postDelayed(
                { prepareAndCreateHostGroup(attempt + 1) },
                HOST_GROUP_RETRY_DELAY_MS * (attempt + 1)
            )
        } else {
            hostGroupRequestInFlight.set(false)
            val detail = if (reason == WifiP2pManager.BUSY) {
                "Android Wi-Fi Direct is still busy. Turn Wi-Fi off and on, then try again."
            } else {
                "Wi-Fi Direct rejected the host request (error $reason)."
            }
            listener.onError("Create host group failed. $detail")
        }
    }

    /** Requests connection to a discovered peer. The caller must check its device address. */
    fun joinPeer(deviceAddress: String) {
        ensureOpenAndPermitted()
        require(deviceAddress.isNotBlank()) { "Peer address cannot be blank." }
        val config = WifiP2pConfig().apply {
            this.deviceAddress = deviceAddress
            groupOwnerIntent = 0
        }
        manager.connect(channel, config, actionListener("Join peer"))
    }

    /** Sends a payload to one connected peer using a 4-byte big-endian length prefix. */
    fun send(connectionId: String, payload: ByteArray) {
        require(payload.size in 1..MAX_FRAME_BYTES) { "Payload size is outside the supported frame limit." }
        val output = outputStreams[connectionId]
            ?: throw IllegalStateException("The requested player connection is not active.")
        val lock = outputLocks.getValue(connectionId)
        synchronized(lock) {
            output.writeInt(payload.size)
            output.write(payload)
            output.flush()
        }
    }

    /** Sends the same public/session payload to every connected peer. */
    fun broadcast(payload: ByteArray) {
        connections.keys.toList().forEach { connectionId -> send(connectionId, payload) }
    }

    fun connectedPeerCount(): Int = connections.size

    private fun startServer() {
        if (!serverStarted.compareAndSet(false, true)) return
        executor.execute {
            try {
                val server = ServerSocket()
                server.reuseAddress = true
                server.bind(InetSocketAddress(port))
                if (closed.get()) {
                    server.close()
                    return@execute
                }
                serverSocket = server
                while (!closed.get()) {
                    val accepted = server.accept()
                    if (closed.get()) {
                        accepted.close()
                        break
                    }
                    if (connections.size >= MAX_REMOTE_PLAYERS) {
                        accepted.close()
                    } else {
                        attachSocket(accepted, isHost = true)
                    }
                }
            } catch (error: Exception) {
                if (!closed.get()) listener.onError("Host connection failed: ${error.message ?: "unknown error"}")
                serverStarted.set(false)
            }
        }
    }

    private fun connectToOwner(ownerAddress: String) {
        if (!clientConnecting.compareAndSet(false, true)) return
        executor.execute {
            try {
                val client = Socket()
                client.connect(InetSocketAddress(ownerAddress, port), CONNECT_TIMEOUT_MS)
                if (closed.get()) {
                    client.close()
                    return@execute
                }
                attachSocket(client, isHost = false)
            } catch (error: Exception) {
                clientConnecting.set(false)
                if (!closed.get()) listener.onError("Could not connect to host: ${error.message ?: "unknown error"}")
            }
        }
    }

    private fun attachSocket(connected: Socket, isHost: Boolean) {
        if (closed.get()) {
            runCatching { connected.close() }
            return
        }
        val connectionId = connected.inetAddress.hostAddress + ":" + connected.port
        if (connections.putIfAbsent(connectionId, connected) != null) {
            connected.close()
            return
        }
        outputStreams[connectionId] = DataOutputStream(BufferedOutputStream(connected.getOutputStream()))
        outputLocks[connectionId] = Any()
        listener.onConnected(connectionId, isHost)
        executor.execute {
            try {
                val input = DataInputStream(BufferedInputStream(connected.getInputStream()))
                while (!closed.get() && connected.isConnected && !connected.isClosed) {
                    val length = try {
                        input.readInt()
                    } catch (_: EOFException) {
                        break
                    }
                    if (length !in 1..MAX_FRAME_BYTES) {
                        throw IllegalStateException("Received an invalid network frame length.")
                    }
                    val payload = ByteArray(length)
                    input.readFully(payload)
                    listener.onMessage(connectionId, payload)
                }
            } catch (error: Exception) {
                if (!closed.get()) listener.onError("Player connection lost: ${error.message ?: "unknown error"}")
            } finally {
                if (connections.remove(connectionId, connected)) {
                    outputStreams.remove(connectionId)
                    outputLocks.remove(connectionId)
                    runCatching { connected.close() }
                    if (!isHost) clientConnecting.set(false)
                    if (!closed.get()) listener.onDisconnected(connectionId)
                }
            }
        }
    }

    private fun closeAllConnections() {
        clientConnecting.set(false)
        connections.entries.toList().forEach { (connectionId, connected) ->
            if (connections.remove(connectionId, connected)) {
                outputStreams.remove(connectionId)
                outputLocks.remove(connectionId)
                runCatching { connected.close() }
                if (!closed.get()) listener.onDisconnected(connectionId)
            }
        }
    }

    private fun actionListener(operation: String) = object : WifiP2pManager.ActionListener {
        override fun onSuccess() = Unit
        override fun onFailure(reason: Int) {
            listener.onError("$operation failed (Wi-Fi Direct error $reason).")
        }
    }

    private fun hasRequiredPermissions(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
        return appContext.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun ensureOpenAndPermitted() {
        check(!closed.get()) { "Transport is already closed." }
        check(hasRequiredPermissions()) { "Wi-Fi Direct runtime permission has not been granted." }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        hostGroupRequestInFlight.set(false)
        mainHandler.removeCallbacksAndMessages(null)
        closeAllConnections()
        runCatching { serverSocket?.close() }
        serverSocket = null
        if (receiverRegistered.compareAndSet(true, false)) {
            runCatching { appContext.unregisterReceiver(receiver) }
        }
        runCatching {
            manager.removeGroup(channel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() = Unit
                override fun onFailure(reason: Int) = Unit
            })
        }
        executor.shutdownNow()
    }

    companion object {
        const val DEFAULT_PORT = 39_417

        fun isSupported(context: Context): Boolean =
            context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_WIFI_DIRECT)
        private const val MAX_FRAME_BYTES = 1_048_576
        private const val MAX_REMOTE_PLAYERS = 9
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val MAX_HOST_GROUP_RETRIES = 3
        private const val HOST_GROUP_RETRY_DELAY_MS = 1_000L

        fun requiredRuntimePermissions(sdkInt: Int = Build.VERSION.SDK_INT): Array<String> =
            if (sdkInt >= 33) {
                arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
            } else {
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
            }
    }
}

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
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Wi-Fi Direct peer discovery and one-to-one TCP transport.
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
        fun onConnected(isHost: Boolean)
        fun onMessage(payload: ByteArray)
        fun onDisconnected()
        fun onError(message: String)
    }

    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(Context.WIFI_P2P_SERVICE) as WifiP2pManager
    private val channel = manager.initialize(appContext, Looper.getMainLooper(), null)
    private val executor: ExecutorService = Executors.newCachedThreadPool()
    private val closed = AtomicBoolean(false)
    private val serverStarted = AtomicBoolean(false)
    private val receiverRegistered = AtomicBoolean(false)
    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var socket: Socket? = null
    private val outputLock = Any()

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
                        closeSocket()
                        listener.onDisconnected()
                    }
                }
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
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

    /** Creates a Wi-Fi Direct group on this device; it becomes the session host. */
    fun createHostGroup() {
        ensureOpenAndPermitted()
        manager.createGroup(channel, actionListener("Create host group"))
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

    /** Sends one application payload using a 4-byte big-endian length prefix. */
    fun send(payload: ByteArray) {
        require(payload.size in 1..MAX_FRAME_BYTES) { "Payload size is outside the supported frame limit." }
        val activeSocket = socket ?: throw IllegalStateException("No player connection is established.")
        synchronized(outputLock) {
            val output = DataOutputStream(BufferedOutputStream(activeSocket.getOutputStream()))
            output.writeInt(payload.size)
            output.write(payload)
            output.flush()
        }
    }

    private fun startServer() {
        if (!serverStarted.compareAndSet(false, true)) return
        executor.execute {
            try {
                val server = ServerSocket(port)
                server.reuseAddress = true
                serverSocket = server
                val accepted = server.accept()
                if (closed.get()) {
                    accepted.close()
                    return@execute
                }
                attachSocket(accepted, isHost = true)
            } catch (error: Exception) {
                if (!closed.get()) listener.onError("Host connection failed: ${error.message ?: "unknown error"}")
                serverStarted.set(false)
            }
        }
    }

    private fun connectToOwner(ownerAddress: String) {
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
                if (!closed.get()) listener.onError("Could not connect to host: ${error.message ?: "unknown error"}")
            }
        }
    }

    private fun attachSocket(connected: Socket, isHost: Boolean) {
        closeSocket()
        socket = connected
        listener.onConnected(isHost)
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
                    listener.onMessage(payload)
                }
            } catch (error: Exception) {
                if (!closed.get()) listener.onError("Player connection lost: ${error.message ?: "unknown error"}")
            } finally {
                if (socket === connected) {
                    closeSocket()
                    if (!closed.get()) listener.onDisconnected()
                } else {
                    runCatching { connected.close() }
                }
            }
        }
    }

    private fun closeSocket() {
        val current = socket
        socket = null
        runCatching { current?.close() }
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
        closeSocket()
        runCatching { serverSocket?.close() }
        serverSocket = null
        if (receiverRegistered.compareAndSet(true, false)) {
            runCatching { appContext.unregisterReceiver(receiver) }
        }
        executor.shutdownNow()
    }

    companion object {
        const val DEFAULT_PORT = 39_417
        private const val MAX_FRAME_BYTES = 1_048_576
        private const val CONNECT_TIMEOUT_MS = 10_000

        fun requiredRuntimePermissions(sdkInt: Int = Build.VERSION.SDK_INT): Array<String> =
            if (sdkInt >= 33) {
                arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
            } else {
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
            }
    }
}

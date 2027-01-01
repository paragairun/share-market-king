package sharemarketking.app.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import sharemarketking.network.PublicTradingFloorView
import sharemarketking.network.TvDisplayMessage
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

data class TvDisplayDevice(
    val name: String,
    val host: String,
    val port: Int
)

/** Discovers the companion receiver over the local Wi-Fi network and streams public snapshots. */
class TvDisplayDiscoveryController(
    context: Context,
    private val onDevicesChanged: (List<TvDisplayDevice>) -> Unit,
    private val onConnectionChanged: (Boolean, String) -> Unit
) : AutoCloseable {
    private val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val devices = CopyOnWriteArrayList<TvDisplayDevice>()
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var socket: Socket? = null
    private var writer: BufferedWriter? = null
    @Volatile private var latestFloor: PublicTradingFloorView? = null
    private val sendLock = Any()
    private val sendExecutor = Executors.newSingleThreadExecutor()

    fun discover() {
        stopDiscovery()
        devices.clear()
        onDevicesChanged(emptyList())
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!serviceInfo.serviceType.startsWith(SERVICE_TYPE.removeSuffix("."))) return
                nsd.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        val host = info.host?.hostAddress ?: return
                        val device = TvDisplayDevice(info.serviceName, host, info.port)
                        if (devices.none { it.host == device.host && it.port == device.port }) {
                            devices.add(device)
                            onDevicesChanged(devices.sortedBy { it.name })
                        }
                    }
                })
            }
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                devices.removeAll { it.name == serviceInfo.serviceName }
                onDevicesChanged(devices.sortedBy { it.name })
            }
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                stopDiscovery()
                onConnectionChanged(false, "TV discovery failed (error $errorCode). Check that both devices use the same Wi-Fi.")
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                runCatching { nsd.stopServiceDiscovery(this) }
            }
        }
        discoveryListener = listener
        runCatching { nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onFailure { onConnectionChanged(false, it.message ?: "Could not start TV discovery.") }
    }

    fun connect(device: TvDisplayDevice, pin: String) {
        disconnect(false)
        if (!pin.matches(Regex("[0-9]{6}"))) {
            onConnectionChanged(false, "Enter the six-digit PIN shown on the TV.")
            return
        }
        onConnectionChanged(false, "Connecting to ${device.name}…")
        Thread({
            try {
                val candidate = Socket()
                candidate.connect(InetSocketAddress(device.host, device.port), CONNECT_TIMEOUT_MS)
                candidate.soTimeout = CONNECT_TIMEOUT_MS
                val input = BufferedReader(InputStreamReader(candidate.getInputStream(), Charsets.UTF_8))
                val output = BufferedWriter(OutputStreamWriter(candidate.getOutputStream(), Charsets.UTF_8))
                output.write(TvDisplayMessage.encode(TvDisplayMessage.Hello(pin = pin)))
                output.newLine()
                output.flush()
                val response = input.readLine()?.let(TvDisplayMessage::decode)
                if (response != TvDisplayMessage.Accepted) {
                    candidate.close()
                    val reason = (response as? TvDisplayMessage.Rejected)?.reason ?: "The TV did not accept the connection."
                    onConnectionChanged(false, reason)
                    return@Thread
                }
                candidate.soTimeout = 0
                synchronized(sendLock) {
                    socket = candidate
                    writer = output
                }
                latestFloor?.let(::sendFloor)
                onConnectionChanged(true, "Connected to ${device.name}.")
            } catch (failure: Throwable) {
                onConnectionChanged(false, failure.message ?: "Could not connect to the TV.")
            }
        }, "smk-tv-connect").start()
    }

    fun sendFloor(floor: PublicTradingFloorView) {
        latestFloor = floor
        runCatching {
            sendExecutor.execute {
                val failed = synchronized(sendLock) {
                    val activeWriter = writer ?: return@execute
                    runCatching {
                        activeWriter.write(TvDisplayMessage.encode(TvDisplayMessage.PublicFloor(floor)))
                        activeWriter.newLine()
                        activeWriter.flush()
                    }.isFailure
                }
                if (failed) {
                    disconnect(false)
                    onConnectionChanged(false, "TV connection lost. Reconnect from Connect TV.")
                }
            }
        }
    }

    fun disconnect(updateStatus: Boolean = true) {
        synchronized(sendLock) {
            runCatching { writer?.close() }
            runCatching { socket?.close() }
            writer = null
            socket = null
        }
        if (updateStatus) onConnectionChanged(false, "TV disconnected.")
    }

    private fun stopDiscovery() {
        discoveryListener?.let { listener ->
            runCatching { nsd.stopServiceDiscovery(listener) }
        }
        discoveryListener = null
    }

    override fun close() {
        stopDiscovery()
        disconnect(false)
        sendExecutor.shutdownNow()
    }

    companion object {
        private const val SERVICE_TYPE = "_smk-tv._tcp."
        private const val CONNECT_TIMEOUT_MS = 7000
    }
}

package sharemarketking.tv

import android.app.Activity
import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import sharemarketking.network.PublicTradingFloorView
import sharemarketking.network.TvDisplayMessage
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.Executors

class TvReceiverActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var nsd: NsdManager
    private lateinit var root: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var pinText: TextView
    private lateinit var marketContent: LinearLayout
    private var server: ServerSocket? = null
    private var activeSocket: Socket? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var pin: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        nsd = getSystemService(Context.NSD_SERVICE) as NsdManager
        pin = newPairingPin()
        buildScreen()
        startReceiver()
    }

    private fun buildScreen() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(44, 30, 44, 30)
            setBackgroundColor(0xFF07182D.toInt())
        }
        root.addView(label("SHARE MARKET KING", 32, 0xFFFFD36A.toInt(), true))
        root.addView(label("TV TRADING FLOOR", 22, 0xFFFFFFFF.toInt(), true))
        statusText = label("Starting TV receiver…", 18, 0xFFBFD1E5.toInt(), false)
        root.addView(statusText)
        pinText = label("PAIRING PIN  $pin", 28, 0xFFFFD36A.toInt(), true)
        root.addView(pinText)
        val scroll = ScrollView(this)
        marketContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        scroll.addView(marketContent)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun startReceiver() {
        executor.execute {
            try {
                val socketServer = ServerSocket(0)
                server = socketServer
                registerReceiverService(socketServer.localPort)
                runOnUiThread { statusText.text = "Ready. Open Connect TV on the host phone." }
                while (!socketServer.isClosed) {
                    val client = socketServer.accept()
                    activeSocket = client
                    try {
                        handleClient(client)
                    } catch (failure: Throwable) {
                        runOnUiThread {
                            if (!isFinishing) {
                                statusText.text = "Connection ended. Ready for another phone connection."
                                pinText.visibility = View.VISIBLE
                                marketContent.removeAllViews()
                            }
                        }
                    }
                }
            } catch (failure: Throwable) {
                if (!isFinishing) runOnUiThread {
                    statusText.text = "Receiver unavailable: ${failure.message ?: "network error"}"
                }
            }
        }
    }

    private fun registerReceiverService(port: Int) {
        val info = NsdServiceInfo().apply {
            serviceName = "Share Market King TV ${android.os.Build.MODEL}"
            serviceType = SERVICE_TYPE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                runOnUiThread { statusText.text = "TV discovery registration failed ($errorCode)." }
            }
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
    }

    private fun handleClient(client: Socket) {
        client.use { connection ->
            connection.soTimeout = 12_000
            val input = BufferedReader(InputStreamReader(connection.getInputStream(), Charsets.UTF_8))
            val output = BufferedWriter(OutputStreamWriter(connection.getOutputStream(), Charsets.UTF_8))
            val first = input.readLine()?.let(TvDisplayMessage::decode)
            if (first !is TvDisplayMessage.Hello || first.protocolVersion != TvDisplayMessage.CURRENT_VERSION || first.pin != pin) {
                output.write(TvDisplayMessage.encode(TvDisplayMessage.Rejected("Incorrect TV pairing PIN.")))
                output.newLine()
                output.flush()
                return
            }
            output.write(TvDisplayMessage.encode(TvDisplayMessage.Accepted))
            output.newLine()
            output.flush()
            connection.soTimeout = 0
            runOnUiThread {
                statusText.text = "CONNECTED • Receiving public Trading Floor"
                pinText.visibility = View.GONE
            }
            while (!connection.isClosed) {
                val line = input.readLine() ?: break
                when (val message = TvDisplayMessage.decode(line)) {
                    is TvDisplayMessage.PublicFloor -> runOnUiThread { renderFloor(message.value) }
                    else -> Unit
                }
            }
        }
        activeSocket = null
        if (!isFinishing) runOnUiThread {
            pin = newPairingPin()
            statusText.text = "Disconnected. Ready for another phone connection."
            pinText.text = "PAIRING PIN  $pin"
            pinText.visibility = View.VISIBLE
            marketContent.removeAllViews()
        }
    }

    private fun renderFloor(floor: PublicTradingFloorView) {
        marketContent.removeAllViews()
        marketContent.addView(label(
            "BARGAIN PERIOD ${floor.bargainPeriod}     ROUND ${floor.round}     ${floor.phase}",
            19, 0xFFFFFFFF.toInt(), true
        ))
        floor.companies.forEach { company ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(18, 12, 18, 12)
                setBackgroundColor(0xFF132B47.toInt())
            }
            val movement = company.latestMovement?.let {
                if (it >= 0) "+₹$it" else "−₹${-it}"
            } ?: "—"
            card.addView(label(
                "${company.company.displayName}     ₹${company.currentPrice}     $movement",
                22, if (company.isInsolvent) 0xFFFF7777.toInt() else 0xFFFFFFFF.toInt(), true
            ))
            val holdings = company.holdings.joinToString("     ") { "${it.displayName}: ${it.shares}" }
            card.addView(label(holdings, 16, 0xFFBFD1E5.toInt(), false))
            marketContent.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 12 })
        }
        marketContent.addView(label("PUBLIC MARKET HISTORY", 20, 0xFFFFD36A.toInt(), true))
        floor.marketHistory.takeLast(8).asReversed().forEach { history ->
            val prices = history.companies.entries.joinToString("    ") {
                "${it.key.displayName}: ₹${it.value.price}"
            }
            marketContent.addView(label("Period ${history.bargainPeriod}   $prices", 15, 0xFFFFFFFF.toInt(), false))
        }
    }

    private fun newPairingPin(): String = "%06d".format(SecureRandom().nextInt(1_000_000))

    private fun label(value: String, size: Int, color: Int, bold: Boolean) =
        TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(color)
            setPadding(6, 8, 6, 8)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

    override fun onDestroy() {
        registrationListener?.let { runCatching { nsd.unregisterService(it) } }
        runCatching { activeSocket?.close() }
        runCatching { server?.close() }
        executor.shutdownNow()
        super.onDestroy()
    }

    companion object {
        private const val SERVICE_TYPE = "_smk-tv._tcp."
    }
}

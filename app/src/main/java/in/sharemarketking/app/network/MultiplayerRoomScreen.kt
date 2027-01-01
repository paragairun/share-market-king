package sharemarketking.app.network

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.net.wifi.p2p.WifiP2pDevice
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import sharemarketking.app.Gold
import sharemarketking.app.BoardFeltBrush
import sharemarketking.app.GameButton
import sharemarketking.game.GameEngine
import sharemarketking.game.GamePhase
import sharemarketking.game.GameState
import sharemarketking.game.MarketCardDecks
import sharemarketking.game.PlayerId
import sharemarketking.game.PlayerState

@Composable
fun MultiplayerRoomScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    fun dispatchToMain(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action()
        else mainHandler.post(action)
    }
    var mode by remember { mutableStateOf("choose") }
    var playerCount by remember { mutableStateOf("2") }
    var periods by remember { mutableStateOf("9") }
    var names by remember { mutableStateOf((1..10).map { "Player $it" }) }
    var invite by remember { mutableStateOf("") }
    var roomInvites by remember { mutableStateOf<Map<PlayerId, String>>(emptyMap()) }
    var peers by remember { mutableStateOf<List<WifiP2pDevice>>(emptyList()) }
    var selectedPeer by remember { mutableStateOf<WifiP2pDevice?>(null) }
    var coordinator by remember { mutableStateOf<LocalMultiplayerCoordinator?>(null) }
    var hostState by remember { mutableStateOf<GameState?>(null) }
    var playerView by remember { mutableStateOf<sharemarketking.game.PlayerGameView?>(null) }
    var myPlayerId by remember { mutableStateOf<PlayerId?>(null) }
    var connected by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var tvAvailable by remember { mutableStateOf(false) }
    var tvDevices by remember { mutableStateOf<List<TvDisplayDevice>>(emptyList()) }
    var selectedTv by remember { mutableStateOf<TvDisplayDevice?>(null) }
    var tvPin by remember { mutableStateOf("") }
    var tvDiscoveryOpen by remember { mutableStateOf(false) }
    var tvConnected by remember { mutableStateOf(false) }
    var tvConnectionStatus by remember { mutableStateOf("TV not connected.") }
    var pendingPermissionAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val tvController = remember(context) { TvTradingFloorController(context) { tvAvailable = it } }
    DisposableEffect(tvController) { onDispose { tvController.close() } }
    val tvDiscovery = remember(context) {
        TvDisplayDiscoveryController(
            context,
            onDevicesChanged = { value -> dispatchToMain { tvDevices = value } },
            onConnectionChanged = { active, message ->
                dispatchToMain {
                    tvConnected = active
                    tvConnectionStatus = message
                    if (active) tvDiscoveryOpen = false
                }
            }
        )
    }
    DisposableEffect(tvDiscovery) { onDispose { tvDiscovery.close() } }

    val permissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results.values.all { it }
        if (!granted) {
            error = "Nearby-device permission is required for Wi-Fi Direct multiplayer."
            pendingPermissionAction = null
        } else {
            status = "Permission granted."
            pendingPermissionAction?.invoke()
            pendingPermissionAction = null
        }
    }

    fun requestPermissions(onGranted: () -> Unit) {
        val required = LocalMultiplayerCoordinator.requiredRuntimePermissions()
        val missing = required.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) onGranted()
        else {
            pendingPermissionAction = onGranted
            permissions.launch(missing.toTypedArray())
        }
    }

    fun disposeCoordinator() {
        tvDiscovery.disconnect(false)
        coordinator?.close()
        coordinator = null
        connected = false
    }

    DisposableEffect(Unit) {
        onDispose { disposeCoordinator() }
    }

    val multiplayerFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedLabelColor = Gold,
        unfocusedLabelColor = Color.LightGray,
        cursorColor = Gold,
        focusedBorderColor = Gold,
        unfocusedBorderColor = Color.LightGray
    )

    CompositionLocalProvider(LocalContentColor provides Color.White) {
    Column(
        Modifier.fillMaxSize().background(BoardFeltBrush).verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("SHARE MARKET", color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
        Text("KING", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
        Text("LOCAL MULTIPLAYER", color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
        Text("Play together on 2–10 phones. The host keeps the authoritative game; every player gets their own private hand.", color = Color(0xFFD2DCE8))

        when (mode) {
            "choose" -> {
                Card(colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color(0xFFFBF3E1)), shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("START A LOCAL GAME", color = Color(0xFF1C2430), fontWeight = FontWeight.Black)
                        Text("Create a room and invite nearby players, or join a room hosted on another phone.", color = Color(0xFF566174), fontSize = 12.sp)
                        GameButton("CREATE GAME", onClick = { mode = "host" })
                        OutlinedButton(onClick = { mode = "join" }, modifier = Modifier.fillMaxWidth()) { Text("JOIN GAME") }
                    }
                }
            }
            "host" -> {
                Text("HOST SETUP")
                OutlinedTextField(
                    value = playerCount,
                    onValueChange = { playerCount = it.filter(Char::isDigit).take(2) },
                    label = { Text("Total players (2–10)") },
                    colors = multiplayerFieldColors
                )
                OutlinedTextField(
                    value = periods,
                    onValueChange = { periods = it.filter(Char::isDigit).take(2) },
                    label = { Text("Bargain periods (3–15)") },
                    colors = multiplayerFieldColors
                )
                val count = (playerCount.toIntOrNull() ?: 2).coerceIn(2, 10)
                (0 until count).forEach { index ->
                    OutlinedTextField(
                        value = names[index],
                        onValueChange = { value -> names = names.toMutableList().also { it[index] = value.take(24) } },
                        label = { Text(if (index == 0) "Host player" else "Player ${index + 1}") },
                        modifier = Modifier.fillMaxWidth(),
                        colors = multiplayerFieldColors
                    )
                }
                Button(onClick = {
                    requestPermissions {
                        runCatching {
                            val players = (0 until count).map { index ->
                                PlayerState(
                                    PlayerId("player_${index + 1}"),
                                    displayName = names[index].trim().ifBlank { "Player ${index + 1}" }
                                )
                            }
                            val initial = GameEngine.startMixedGame(
                                GameState(
                                    players = players,
                                    configuredBargainPeriods = (periods.toIntOrNull() ?: 9).coerceIn(3, 15)
                                ),
                                MarketCardDecks.mixedCardInstances(players.size).shuffled()
                            )
                            val hostId = players.first().id
                            val newCoordinator = LocalMultiplayerCoordinator.host(context, object : LocalMultiplayerCoordinator.Listener {
                                override fun onPeersAvailable(value: List<WifiP2pDevice>) {
                                    dispatchToMain { peers = value }
                                }
                                override fun onConnected() {
                                    dispatchToMain { connected = true; status = "Host room is ready for players." }
                                }
                                override fun onDisconnected() {
                                    dispatchToMain { connected = false; status = "A player disconnected. Reconnect within 60 seconds." }
                                }
                                override fun onHostStateChanged(state: GameState, revision: Long) {
                                    dispatchToMain {
                                        hostState = state
                                        playerView = GameEngine.viewForPlayer(state, hostId)
                                        coordinator?.currentPublicTradingFloor()?.let { floor ->
                                            tvController.update(floor)
                                            tvDiscovery.sendFloor(floor)
                                        }
                                    }
                                }
                                override fun onError(message: String) {
                                    dispatchToMain { error = message }
                                }
                            })
                            val room = try {
                                newCoordinator.startHosting(initial, hostId)
                            } catch (failure: Throwable) {
                                newCoordinator.close()
                                throw failure
                            }
                            coordinator = newCoordinator
                            hostState = initial
                            myPlayerId = hostId
                            playerView = GameEngine.viewForPlayer(initial, hostId)
                            coordinator?.currentPublicTradingFloor()?.let { floor ->
                                tvController.update(floor)
                                tvDiscovery.sendFloor(floor)
                            }
                            roomInvites = room.invitations
                            mode = "hostRoom"
                            status = "Room created. Share each player's private invitation."
                        }.onFailure { error = it.message ?: "Could not create the room." }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Create room") }
            }
            "hostRoom" -> {
                Text(if (connected) "HOST • PHONE LINK ACTIVE" else "HOST • WAITING FOR PLAYERS")
                Card(
                    colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Color(0xFFFBF3E1)),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("TV TRADING FLOOR", color = Color(0xFF1C2430), fontWeight = FontWeight.Black)
                        Text(
                            if (tvConnected) "Connected — public market updates are streaming."
                            else "Show only the public Trading Floor on an Android TV running the companion app.",
                            color = Color(0xFF566174), fontSize = 12.sp
                        )
                        if (tvConnected) {
                            OutlinedButton(
                                onClick = { tvDiscovery.disconnect() },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Disconnect TV") }
                        } else {
                            Button(
                                onClick = {
                                    selectedTv = null
                                    tvPin = ""
                                    tvDiscoveryOpen = true
                                    tvConnectionStatus = "Searching for Share Market King TVs on this Wi-Fi…"
                                    tvDiscovery.discover()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Connect TV") }
                        }
                        if (tvDiscoveryOpen) {
                            Text("AVAILABLE TVs", color = Color(0xFF1C2430), fontWeight = FontWeight.Bold)
                            if (tvDevices.isEmpty()) {
                                Text("Searching… Keep the Share Market King TV app open on your television.", color = Color(0xFF566174), fontSize = 12.sp)
                            }
                            tvDevices.forEach { device ->
                                OutlinedButton(
                                    onClick = { selectedTv = device },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(device.name) }
                            }
                            selectedTv?.let { device ->
                                Text("Selected: ${device.name}", color = Color(0xFF1C2430), fontWeight = FontWeight.Bold)
                                OutlinedTextField(
                                    value = tvPin,
                                    onValueChange = { tvPin = it.filter(Char::isDigit).take(6) },
                                    label = { Text("6-digit PIN shown on TV") },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = Color(0xFF1C2430),
                                        unfocusedTextColor = Color(0xFF1C2430),
                                        focusedLabelColor = Color(0xFF8B641B),
                                        unfocusedLabelColor = Color(0xFF566174)
                                    ),
                                    singleLine = true
                                )
                                Button(
                                    onClick = { tvDiscovery.connect(device, tvPin) },
                                    enabled = tvPin.length == 6,
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Connect to ${device.name}") }
                            }
                            TextButton(onClick = { tvDiscoveryOpen = false }) { Text("Cancel") }
                        }
                        Text(tvConnectionStatus, color = Color(0xFF566174), fontSize = 12.sp)
                    }
                }
                Text(if (tvAvailable) "External presentation display available" else "No Android presentation display detected.")
                status?.let { Text(it) }
                Text("Share the correct invitation with each player:")
                roomInvites.forEach { (playerId, code) ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(playerView?.players?.firstOrNull { it.id == playerId }?.displayName ?: playerId.value)
                            Text(code)
                            TextButton(onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Share Market King invitation", code))
                                status = "Invitation copied. Send it only to that player."
                            }) { Text("Copy invitation") }
                        }
                    }
                }
                Button(onClick = { coordinator?.requestPeers() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Refresh nearby phones")
                }
                peers.forEach { peer ->
                    OutlinedButton(onClick = {
                        requestPermissions { coordinator?.joinPeer(peer.deviceAddress) }
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text("Connect ${peer.deviceName}")
                    }
                }
                playerView?.let { view ->
                    RemotePlayerScreen(
                        view = view,
                        connected = true,
                        message = error,
                        onCommand = { command ->
                            runCatching { coordinator?.submitHostCommand(command) }
                                .onFailure { error = it.message }
                        },
                        onLeave = { disposeCoordinator(); mode = "choose" }
                    )
                    hostState?.let { state ->
                        HostSettlementControls(state) { transition ->
                            runCatching { coordinator?.applyHostTransition(transition) }
                                .onFailure { error = it.message }
                        }
                    }
                }
            }
            "join" -> {
                Text("JOIN A GAME")
                OutlinedTextField(
                    value = invite,
                    onValueChange = { invite = it.trim() },
                    label = { Text("Paste your private invitation") },
                    modifier = Modifier.fillMaxWidth(),
                    colors = multiplayerFieldColors
                )
                Button(onClick = {
                    requestPermissions {
                        runCatching {
                            val newCoordinator = LocalMultiplayerCoordinator.join(
                                context, invite,
                                object : LocalMultiplayerCoordinator.Listener {
                                    override fun onPeersAvailable(value: List<WifiP2pDevice>) {
                                        dispatchToMain { peers = value }
                                    }
                                    override fun onConnected() {
                                        dispatchToMain { connected = true; status = "Authenticated with host." }
                                    }
                                    override fun onDisconnected() {
                                        dispatchToMain { connected = false; status = "Disconnected. Reconnect within 60 seconds." }
                                    }
                                    override fun onPlayerView(view: sharemarketking.game.PlayerGameView, revision: Long) {
                                        dispatchToMain {
                                            playerView = view
                                            myPlayerId = view.viewerId
                                        }
                                    }
                                    override fun onError(message: String) {
                                        dispatchToMain { error = message }
                                    }
                                }
                            )
                            try {
                                newCoordinator.startJoining()
                            } catch (failure: Throwable) {
                                newCoordinator.close()
                                throw failure
                            }
                            coordinator = newCoordinator
                            mode = "joining"
                            status = "Searching for the host phone…"
                        }.onFailure { error = it.message ?: "Invitation is invalid." }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Find host") }
            }
            "joining" -> {
                Text(status ?: "Searching for host…")
                Button(onClick = { coordinator?.requestPeers() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Refresh nearby phones")
                }
                peers.forEach { peer ->
                    OutlinedButton(onClick = {
                        selectedPeer = peer
                        coordinator?.joinPeer(peer.deviceAddress)
                        status = "Connecting to ${peer.deviceName}…"
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text("Join ${peer.deviceName}")
                    }
                }
                playerView?.let { view ->
                    RemotePlayerScreen(
                        view = view,
                        connected = connected,
                        message = error,
                        onCommand = { command ->
                            runCatching { coordinator?.submit(command) }
                                .onFailure { error = it.message }
                        },
                        onLeave = { disposeCoordinator(); mode = "choose"; playerView = null }
                    )
                }
            }
        }

        error?.let { Text(it, color = androidx.compose.material3.MaterialTheme.colorScheme.error) }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = {
            disposeCoordinator()
            onBack()
        }) { Text("Back") }
    }
    }
}


@Composable
private fun HostSettlementControls(
    state: GameState,
    onTransition: ((GameState) -> GameState) -> Unit
) {
    if (state.phase != GamePhase.SETTLEMENT) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("HOST SETTLEMENT CONTROLS")
            when {
                state.settlementCardReview == null -> Button(
                    onClick = { onTransition(GameEngine::beginSettlementCardReview) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Reveal cards and begin company reviews") }
                !state.settlementCardReview!!.completedCompanies.containsAll(sharemarketking.game.Company.entries) ->
                    Text("Waiting for each company Director / Chairman to submit their review from their own phone.")
                !state.reviewedSharePriceMovementsApplied -> Button(
                    onClick = { onTransition(GameEngine::applyReviewedSharePriceMovements) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Apply reviewed share-price movements") }
                !state.currencyCardsResolved -> Button(
                    onClick = { onTransition(GameEngine::applyDealtCurrencyCards) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Resolve currency cards") }
                !state.specialSettlementEffectsResolved -> Button(
                    onClick = {
                        onTransition { current ->
                            var finished = GameEngine.completeSpecialSettlementEffects(current)
                            finished = GameEngine.recordMarketHistory(finished)
                            if (finished.bargainPeriod == finished.configuredBargainPeriods) {
                                finished = GameEngine.completeGame(finished)
                            }
                            finished
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Skip unused Share Suspended cards and finish settlement") }
                state.bargainPeriod < state.configuredBargainPeriods -> Button(
                    onClick = {
                        onTransition { current ->
                            GameEngine.beginNextMixedBargainPeriod(
                                current, GameEngine.mixedCardsAvailableForNextPeriod(current).shuffled()
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Start Bargain Period ${state.bargainPeriod + 1}") }
                else -> Text("The game is complete.")
            }
        }
    }
}

package sharemarketking.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Canvas
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import sharemarketking.game.CommandResult
import sharemarketking.game.Company
import sharemarketking.game.GameCommand
import sharemarketking.game.GameEngine
import sharemarketking.game.GamePhase
import sharemarketking.game.GameState
import sharemarketking.game.GameStateCodec
import sharemarketking.game.MarketCardDecks
import sharemarketking.game.PlayerId
import sharemarketking.game.PlayerState
import sharemarketking.game.SpecialCardType
import sharemarketking.game.TransactionType
import sharemarketking.app.multiplayer.MultiplayerEntryScreen
import sharemarketking.app.profile.LocalPlayerProfileRepository
import sharemarketking.app.profile.PlayerProfileScreen

private val Navy = CardInk
private val Green = GainGreen
private val Red = LossRed
private val Page = CardCream
private const val GAME_SAVE_PREFERENCES = "share_market_king_save"
private const val GAME_SAVE_KEY = "active_game"

private fun loadSavedGame(context: Context): GameState? {
    val preferences = context.getSharedPreferences(GAME_SAVE_PREFERENCES, Context.MODE_PRIVATE)
    val serialized = preferences.getString(GAME_SAVE_KEY, null) ?: return null
    return runCatching { GameStateCodec.decode(serialized) }.getOrElse {
        preferences.edit().remove(GAME_SAVE_KEY).apply()
        null
    }
}

private fun persistGame(context: Context, state: GameState?) {
    val preferences = context.getSharedPreferences(GAME_SAVE_PREFERENCES, Context.MODE_PRIVATE)
    val editor = preferences.edit()
    if (state == null) editor.remove(GAME_SAVE_KEY)
    else editor.putString(GAME_SAVE_KEY, GameStateCodec.encode(state))
    editor.apply()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(
                primary = Gold,
                secondary = GainGreen,
                background = CardCream,
                surface = Color.White
            )) {
                ShareMarketKingApp()
            }
        }
    }
}

@Composable
private fun ShareMarketKingApp() {
    val context = LocalContext.current
    val profileRepository = remember(context) { LocalPlayerProfileRepository(context) }
    var playerProfile by remember(profileRepository) { mutableStateOf(profileRepository.getOrCreate()) }
    var profileReturnScreen by remember { mutableStateOf("home") }
    var game by remember { mutableStateOf(loadSavedGame(context)) }
    var screen by remember {
        mutableStateOf(
            when {
                game == null -> "home"
                game?.phase == GamePhase.BARGAINING -> "handover"
                else -> "game"
            }
        )
    }
    var playerCount by remember { mutableIntStateOf(2) }
    var periodCount by remember { mutableIntStateOf(9) }
    var playerNames by remember { mutableStateOf((1..10).map { "Player $it" }) }
    LaunchedEffect(game) { persistGame(context, game) }
    var selectedCompany by remember { mutableStateOf<Company?>(null) }
    var selectedHistoryCompany by remember { mutableStateOf<Company?>(null) }
    var showMarketHistory by remember { mutableStateOf(false) }
    var tradeType by remember { mutableStateOf("BUY") }
    var quantityText by remember { mutableStateOf("1") }
    var message by remember { mutableStateOf<String?>(null) }
    var transactionConfirmation by remember { mutableStateOf<String?>(null) }

    fun prepareAcceptedState(candidate: GameState): GameState =
        if (candidate.phase == GamePhase.SETTLEMENT && candidate.settlementCardReview == null) {
            GameEngine.beginSettlementCardReview(candidate)
        } else candidate

    Surface(modifier = Modifier.fillMaxSize(), color = BoardNavy) {
        when (screen) {
            "profile" -> PlayerProfileScreen(
                profile = playerProfile,
                onSave = { updated ->
                    profileRepository.save(updated)
                    playerProfile = updated
                    screen = profileReturnScreen
                },
                onBack = { screen = "home" }
            )
            "home" -> HomeScreen(
                hasSavedGame = game != null,
                onResumeGame = {
                    screen = if (game?.phase == GamePhase.BARGAINING) "handover" else "game"
                },
                onNewGame = { screen = "setup" },
                onMultiplayer = {
                    if (profileRepository.hasCompletedSetup()) screen = "multiplayer"
                    else { profileReturnScreen = "multiplayer"; screen = "profile" }
                },
                onProfile = { profileReturnScreen = "home"; screen = "profile" }
            )
            "multiplayer" -> MultiplayerEntryScreen(
                profile = playerProfile,
                onBack = { screen = "home" }
            )
            "setup" -> SetupScreen(
                playerCount = playerCount,
                periodCount = periodCount,
                playerNames = playerNames,
                onPlayerNameChange = { index, name ->
                    playerNames = playerNames.toMutableList().also { it[index] = name }
                },
                onPlayersChange = { playerCount = it },
                onPeriodsChange = { periodCount = it },
                onBack = { screen = "home" },
                onStart = {
                    val players = (1..playerCount).map { number ->
                        PlayerState(PlayerId("player_$number"), displayName = playerNames[number - 1].trim().ifBlank { "Player $number" })
                    }
                    game = GameEngine.startMixedGame(
                        GameState(players = players, configuredBargainPeriods = periodCount),
                        MarketCardDecks.mixedCardInstances(players.size).shuffled()
                    )
                    message = null
                    screen = "handover"
                }
            )
            "handover" -> {
                val current = game
                if (current != null) {
                    val nextPlayer = current.players[current.activePlayerIndex]
                    HandoverScreen(
                        playerLabel = nextPlayer.displayName,
                        period = current.bargainPeriod,
                        round = current.round,
                        onReady = { screen = "game" }
                    )
                }
            }
            else -> {
                val current = game
                if (current != null) {
                    TradingScreen(
                        state = current,
                        message = message,
                        onPass = {
                            when (val result = GameEngine.apply(current, GameCommand.Pass)) {
                                is CommandResult.Accepted -> {
                                    val prepared = prepareAcceptedState(result.state)
                                    game = prepared
                                    message = null
                                    if (prepared.phase == GamePhase.BARGAINING &&
                                        (prepared.activePlayerIndex != current.activePlayerIndex ||
                                            prepared.round != current.round)) screen = "handover"
                                }
                                is CommandResult.Rejected -> message = "Action not accepted: ${result.reason}"
                            }
                        },
                        onCompany = { selectedCompany = it; tradeType = "BUY"; quantityText = "1" },
                        onHistoryCompany = { selectedHistoryCompany = it },
                        onMarketHistory = { showMarketHistory = true },
                        onRightsIssueCompany = { company, quantity ->
                            selectedCompany = company
                            tradeType = "RIGHTS ISSUE"
                            quantityText = quantity.toString()
                        },
                        onExit = { screen = "home" },
                        onBeginReview = {
                            game = GameEngine.beginSettlementCardReview(current)
                        },
                        onSpecialAction = { command ->
                            when (val result = GameEngine.apply(current, command)) {
                                is CommandResult.Accepted -> {
                                    val prepared = prepareAcceptedState(result.state)
                                    game = prepared
                                    message = null
                                    if (prepared.phase == GamePhase.BARGAINING &&
                                        (prepared.activePlayerIndex != current.activePlayerIndex ||
                                            prepared.round != current.round)) screen = "handover"
                                }
                                is CommandResult.Rejected -> message = "Action not accepted: ${result.reason}"
                            }
                        },
                        onResolveCompanyReview = { command ->
                            when (val result = GameEngine.apply(current, command)) {
                                is CommandResult.Accepted -> game = result.state
                                is CommandResult.Rejected -> message = "Review not accepted: ${result.reason}"
                            }
                        },
                        onApplyReviewedMovements = {
                            game = GameEngine.applyReviewedSharePriceMovements(current)
                        },
                        onResolveCurrencyCards = {
                            game = GameEngine.applyDealtCurrencyCards(current)
                        },
                        onPlayShareSuspended = { playerId, company ->
                            when (val result = GameEngine.apply(
                                current, GameCommand.PlayShareSuspended(playerId, company)
                            )) {
                                is CommandResult.Accepted -> game = result.state
                                is CommandResult.Rejected -> message = "Card not played: ${result.reason}"
                            }
                        },
                        onFinishSettlementEffects = {
                            var finished = GameEngine.completeSpecialSettlementEffects(current)
                            finished = GameEngine.recordMarketHistory(finished)
                            if (finished.bargainPeriod == finished.configuredBargainPeriods) {
                                finished = GameEngine.completeGame(finished)
                            }
                            game = finished
                        },
                        onNextPeriod = {
                            game = GameEngine.beginNextMixedBargainPeriod(
                                current, GameEngine.mixedCardsAvailableForNextPeriod(current).shuffled()
                            )
                            screen = "handover"
                        }
                    )
                }
            }
        }
    }

    val state = game
    val company = selectedCompany
    if (state != null && company != null) {
        AlertDialog(
            onDismissRequest = { selectedCompany = null },
            title = { Text(company.displayName, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    if (tradeType != "RIGHTS ISSUE") {
                        Text("SELECT STOCK", color = Color.Gray, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Company.entries.forEach { option ->
                                OutlinedButton(
                                    onClick = { selectedCompany = option },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = if (option == company) Gold else Navy
                                    )
                                ) {
                                    Text(companyShortName(option), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    Text("Current price  ₹${state.market.getValue(company).price}")
                    Text("Your shares  ${state.players[state.activePlayerIndex].sharesIn(company)}")
                    Spacer(Modifier.height(12.dp))
                    if (tradeType != "RIGHTS ISSUE") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { tradeType = "BUY" }) { Text("Buy") }
                            OutlinedButton(onClick = { tradeType = "SELL" }) { Text("Sell") }
                        }
                    } else {
                        Text("Rights Issue price: ₹" + Company.RIGHTS_ISSUE_PRICE + " per share")
                        Text("Your maximum entitlement: " + (state.players[state.activePlayerIndex].sharesIn(company) / 2))
                    }
                    OutlinedTextField(
                        value = quantityText,
                        onValueChange = { value -> quantityText = value.filter(Char::isDigit).take(3) },
                        label = { Text("Quantity") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                    val unitPrice = if (tradeType == "RIGHTS ISSUE") Company.RIGHTS_ISSUE_PRICE else state.market.getValue(company).price
                    Text("Estimated total  ₹${(quantityText.toIntOrNull() ?: 0) * unitPrice}")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val quantity = quantityText.toIntOrNull() ?: 0
                    val command = when (tradeType) {
                        "BUY" -> GameCommand.Buy(company, quantity)
                        "SELL" -> GameCommand.Sell(company, quantity)
                        else -> GameCommand.PlayRightsIssue(company, quantity)
                    }
                    when (val result = GameEngine.apply(state, command)) {
                        is CommandResult.Accepted -> {
                            val prepared = prepareAcceptedState(result.state)
                            game = prepared
                            val confirmedUnitPrice = if (tradeType == "RIGHTS ISSUE") Company.RIGHTS_ISSUE_PRICE
                                else state.market.getValue(company).price
                            val confirmedTotal = quantity * confirmedUnitPrice
                            transactionConfirmation = buildString {
                                append(company.displayName)
                                append("\n")
                                append(tradeType)
                                append(" confirmed")
                                append("\nQuantity: ")
                                append(quantity)
                                append(" shares")
                                append("\nPrice per share: ₹")
                                append(confirmedUnitPrice)
                                append("\nTotal: ₹")
                                append(confirmedTotal)
                            }
                            message = null
                            selectedCompany = null
                            if (prepared.phase == GamePhase.BARGAINING &&
                                (prepared.activePlayerIndex != state.activePlayerIndex ||
                                    prepared.round != state.round)) screen = "handover"
                        }
                        is CommandResult.Rejected -> message = "Not accepted: ${result.reason}"
                    }
                }) { Text("Confirm $tradeType") }
            },
            dismissButton = { TextButton(onClick = { selectedCompany = null }) { Text("Cancel") } }
        )
    }
    if (state != null && showMarketHistory) {
        MarketHistoryDialog(
            state = state,
            onDismiss = { showMarketHistory = false }
        )
    }

    val historyCompany = selectedHistoryCompany
    if (state != null && historyCompany != null) {
        val marketHistory = state.marketHistory.mapNotNull { entry ->
            entry.companies[historyCompany]?.let { entry.bargainPeriod to it }
        }
        val pricePoints = buildList {
            add(historyCompany.openingPrice)
            marketHistory.forEach { add(it.second.price) }
            val currentPrice = state.market.getValue(historyCompany).price
            if (lastOrNull() != currentPrice) add(currentPrice)
        }
        AlertDialog(
            onDismissRequest = { selectedHistoryCompany = null },
            title = { Text(historyCompany.displayName + " — Price History", color = Navy, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Opening ₹${historyCompany.openingPrice}   •   Current ₹${state.market.getValue(historyCompany).price}")
                    if (pricePoints.size > 1) {
                        val low = pricePoints.minOrNull() ?: 0
                        val high = pricePoints.maxOrNull() ?: 0
                        Canvas(Modifier.fillMaxWidth().height(150.dp)) {
                            val span = (high - low).coerceAtLeast(1).toFloat()
                            val xStep = if (pricePoints.size > 1) size.width / (pricePoints.size - 1) else 0f
                            val points = pricePoints.mapIndexed { index, price ->
                                Offset(index * xStep, size.height - ((price - low) / span) * (size.height - 12.dp.toPx()) - 6.dp.toPx())
                            }
                            for (index in 0 until points.lastIndex) {
                                drawLine(Green, points[index], points[index + 1], strokeWidth = 4.dp.toPx())
                            }
                            points.forEach { drawCircle(Navy, radius = 4.dp.toPx(), center = it) }
                        }
                        Text("Low ₹$low   •   High ₹$high", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text("Price history will appear after the first settlement.", color = Color.Gray)
                    }
                    marketHistory.asReversed().forEach { (period, record) ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Period $period")
                            Text(
                                "₹${record.price}  " + when {
                                    record.isInsolvent -> "• Insolvent"
                                    record.suspendedForNextPeriod -> "• Suspended next period"
                                    record.movement > 0 -> "• +₹${record.movement}"
                                    record.movement < 0 -> "• −₹${-record.movement}"
                                    else -> "• No change"
                                },
                                color = if (record.isInsolvent) Red else Navy
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedHistoryCompany = null }) { Text("Close") }
            }
        )
    }

    val confirmedTrade = transactionConfirmation
    if (confirmedTrade != null) {
        AlertDialog(
            onDismissRequest = { transactionConfirmation = null },
            title = { Text("Transaction successful", fontWeight = FontWeight.Bold) },
            text = { Text(confirmedTrade) },
            confirmButton = {
                TextButton(onClick = { transactionConfirmation = null }) { Text("Done") }
            }
        )
    }
}


@Composable
private fun SettlementScreen(
    state: GameState,
    onBeginReview: () -> Unit,
    onResolveCompanyReview: (GameCommand.ResolveCompanyCardReview) -> Unit,
    onApplyReviewedMovements: () -> Unit,
    onResolveCurrencyCards: () -> Unit,
    onPlayShareSuspended: (PlayerId, Company) -> Unit,
    onFinishSettlementEffects: () -> Unit,
    onNextPeriod: () -> Unit
) {
    val review = state.settlementCardReview
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("SETTLEMENT", color = Navy, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
        Text("Complete each stage in the approved order.", color = Color.Gray)
        when {
            review == null -> Button(onClick = onBeginReview, modifier = Modifier.fillMaxWidth()) {
                Text("Reveal information cards and begin review")
            }
            !review.completedCompanies.containsAll(Company.entries) -> {
                val company = Company.entries.first { it !in review.completedCompanies }
                val leadership = GameEngine.leadership(state, company)
                val directorId = leadership.director
                val chairmanId = leadership.chairman
                val cards = GameEngine.cardsForCompanyReview(state, company)
                var directorSelection by remember(state.bargainPeriod, company) { mutableStateOf<String?>(null) }
                var chairmanSelection by remember(state.bargainPeriod, company) { mutableStateOf<String?>(null) }
                Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Company review " + (review.completedCompanies.size + 1) + "/7", color = Green, fontWeight = FontWeight.Bold)
                        Text(company.displayName, color = Navy, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        if (cards.isEmpty()) Text("No price cards for this company.")
                        cards.forEach { card ->
                            val movementLabel = if (card.card.movement >= 0) "+₹" + card.card.movement else "−₹" + -card.card.movement
                            Text(movementLabel + "  •  " + (state.players.firstOrNull { it.id == card.ownerId }?.displayName ?: card.ownerId.value))
                        }
                        if (directorId != null) {
                            Text("Director: " + (state.players.firstOrNull { it.id == directorId }?.displayName ?: directorId.value), color = Navy, fontWeight = FontWeight.SemiBold)
                            Text("Choose one card from the Director's own hand to remove.")
                            OutlinedButton(onClick = { directorSelection = null }) {
                                Text(if (directorSelection == null) "Director: no removal" else "Clear Director selection")
                            }
                            cards.filter { it.ownerId == leadership.director }.forEach { card ->
                                OutlinedButton(onClick = { directorSelection = card.cardId }) {
                                    Text((if (directorSelection == card.cardId) "Selected: " else "Remove: ") +
                                        card.card.company.displayName + " " + card.card.movement)
                                }
                            }
                        }
                        if (chairmanId != null) {
                            Text("Chairman: " + (state.players.firstOrNull { it.id == chairmanId }?.displayName ?: chairmanId.value), color = Navy, fontWeight = FontWeight.SemiBold)
                            Text("Chairman has final authority and may replace the Director's choice.")
                            OutlinedButton(onClick = { chairmanSelection = null }) {
                                Text(if (chairmanSelection == null) "Chairman: keep Director's choice" else "Clear Chairman override")
                            }
                            cards.forEach { card ->
                                OutlinedButton(onClick = { chairmanSelection = card.cardId }) {
                                    Text((if (chairmanSelection == card.cardId) "Chairman selected: " else "Chairman remove: ") +
                                        card.card.company.displayName + " " + card.card.movement)
                                }
                            }
                        }
                        Button(
                            onClick = {
                                onResolveCompanyReview(
                                    GameCommand.ResolveCompanyCardReview(company, directorSelection, chairmanSelection)
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Confirm " + company.displayName + " review") }
                    }
                }
            }
            !state.reviewedSharePriceMovementsApplied -> {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("All seven company reviews are complete.", color = Navy, fontWeight = FontWeight.Bold)
                        Button(onClick = onApplyReviewedMovements, modifier = Modifier.fillMaxWidth()) {
                            Text("Apply reviewed share-price movements")
                        }
                    }
                }
            }
            !state.currencyCardsResolved -> {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Share prices updated.", color = Navy, fontWeight = FontWeight.Bold)
                        Text("Reveal and resolve the currency cards for this period.")
                        Button(onClick = onResolveCurrencyCards, modifier = Modifier.fillMaxWidth()) {
                            Text("Reveal and resolve currency cards")
                        }
                    }
                }
            }
            !state.specialSettlementEffectsResolved -> {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Share Suspended cards", color = Navy, fontWeight = FontWeight.Bold)
                        Text("Share Suspended is OPTIONAL. Play a card now, or skip it; unused cards expire when settlement ends.")
                        if (state.bargainPeriod < state.configuredBargainPeriods) {
                            state.players.filter { it.cardsOf(SpecialCardType.SHARE_SUSPENDED) > 0 }.forEach { holder ->
                                Text(holder.displayName + " — " + holder.cardsOf(SpecialCardType.SHARE_SUSPENDED) + " card(s)")
                                Company.entries.filter { it !in state.shareSuspendedCompanies }.forEach { company ->
                                    OutlinedButton(
                                        onClick = { onPlayShareSuspended(holder.id, company) },
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text("Suspend " + company.displayName + " for next period") }
                                }
                            }
                        }
                        Button(onClick = onFinishSettlementEffects, modifier = Modifier.fillMaxWidth()) {
                            Text("Skip unused Share Suspended cards & finish settlement")
                        }
                    }
                }
            }
            state.bargainPeriod == state.configuredBargainPeriods -> {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Final settlement recorded.", color = Green, fontWeight = FontWeight.Bold)
                        Text("The game is complete.")
                    }
                }
            }
            else -> {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Settlement recorded in shared market history.", color = Green, fontWeight = FontWeight.Bold)
                        Button(onClick = onNextPeriod, modifier = Modifier.fillMaxWidth()) {
                            Text("Start Bargain Period " + (state.bargainPeriod + 1))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HandoverScreen(
    playerLabel: String,
    period: Int,
    round: Int,
    onReady: () -> Unit
) {
    var revealed by remember(playerLabel, period, round) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(BoardFeltBrush)) {
        Column(
            modifier = Modifier.fillMaxSize().padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("PASS THE DEVICE", color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
            Spacer(Modifier.height(22.dp))
            FlipReveal(
                revealed = revealed,
                modifier = Modifier.fillMaxWidth().height(200.dp)
                    .clickable(enabled = !revealed) { GameSounds.cardFlip(); revealed = true },
                back = {
                    Box(
                        Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp))
                            .background(Brush.linearGradient(listOf(BoardNavy, BoardPlum)))
                            .border(2.dp, Gold.copy(alpha = 0.6f), RoundedCornerShape(18.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("♠ ♥ ♦ ♣", color = Gold.copy(alpha = 0.7f), fontSize = 20.sp)
                            Spacer(Modifier.height(10.dp))
                            Text("TAP TO REVEAL", color = Color.White, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                        }
                    }
                },
                front = {
                    Box(
                        Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp))
                            .background(CardCream)
                            .border(2.dp, Gold, RoundedCornerShape(18.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            PlayerAvatar(playerLabel, 0, size = 56.dp)
                            Spacer(Modifier.height(10.dp))
                            Text(playerLabel, color = CardInk, fontSize = 24.sp, fontWeight = FontWeight.Black)
                            Text("It's your turn", color = CardInk.copy(alpha = 0.7f))
                        }
                    }
                }
            )
            Spacer(Modifier.height(18.dp))
            Text("Bargain Period " + period + "  •  Round " + round, color = Color(0xFFB7C7D9))
            Spacer(Modifier.height(24.dp))
            AnimatedVisibility(visible = revealed, enter = fadeIn() + slideInVertically()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Make sure the previous player cannot see your private cards before continuing.",
                        color = Color(0xFFD2DCE8), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(20.dp))
                    GameButton("I'M READY — SHOW MY TURN", onClick = onReady)
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(
    hasSavedGame: Boolean,
    onResumeGame: () -> Unit,
    onNewGame: () -> Unit,
    onMultiplayer: () -> Unit,
    onProfile: () -> Unit
) {
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }
    Box(Modifier.fillMaxSize().background(BoardFeltBrush)) {
        Column(
            modifier = Modifier.fillMaxSize().padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedVisibility(visible = appeared, enter = fadeIn(tween(500)) + slideInVertically(tween(500)) { it / 4 }) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        painter = painterResource(R.drawable.market_hero),
                        contentDescription = "Rising stock market illustration",
                        modifier = Modifier.size(132.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("SHARE MARKET", color = Color(0xFFD2DCE8), fontSize = 20.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                    Text("KING", color = Gold, fontSize = 52.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier.clip(RoundedCornerShape(20.dp)).background(Gold.copy(alpha = 0.15f))
                            .border(1.dp, Gold.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("RULE THE MARKET. BECOME THE KING.", color = Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    }
                }
            }
            Spacer(Modifier.height(44.dp))
            if (hasSavedGame) {
                GameButton("RESUME SAVED GAME", containerColor = Color.White.copy(alpha = 0.92f), onClick = onResumeGame)
                Spacer(Modifier.height(12.dp))
            }
            GameButton("NEW PASS & PLAY GAME", onClick = onNewGame)
            Spacer(Modifier.height(10.dp))
            GameButton("LOCAL MULTIPLAYER", containerColor = Color(0xFFFFD36A), onClick = onMultiplayer)
            Spacer(Modifier.height(10.dp))
            GameButton("PLAYER PROFILE", containerColor = Color.White.copy(alpha = 0.92f), onClick = onProfile)
            Spacer(Modifier.height(16.dp))
            Text("Build your portfolio. Outsmart the market.", color = Color(0xFFB7C7D9))
        }
    }
}

@Composable
private fun SetupScreen(
    playerCount: Int,
    periodCount: Int,
    playerNames: List<String>,
    onPlayerNameChange: (Int, String) -> Unit,
    onPlayersChange: (Int) -> Unit,
    onPeriodsChange: (Int) -> Unit,
    onBack: () -> Unit,
    onStart: () -> Unit
) {
    Box(Modifier.fillMaxSize().background(BoardFeltBrush)) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("NEW GAME", color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
            Text("Pass & Play Setup", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
            SetupStepper("Players", playerCount, "2", "10",
                { onPlayersChange((playerCount - 1).coerceAtLeast(2)) },
                { onPlayersChange((playerCount + 1).coerceAtMost(10)) })
            SetupStepper("Bargain Periods", periodCount, "3", "15",
                { onPeriodsChange((periodCount - 1).coerceAtLeast(3)) },
                { onPeriodsChange((periodCount + 1).coerceAtMost(15)) })
            Text("PLAYER NAMES", color = Gold, fontWeight = FontWeight.Black, fontSize = 13.sp, letterSpacing = 1.sp)
            (0 until playerCount).forEach { index ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PlayerAvatar(playerNames[index].ifBlank { "Player " + (index + 1) }, index)
                    OutlinedTextField(
                        value = playerNames[index],
                        onValueChange = { onPlayerNameChange(index, it.take(24)) },
                        label = { Text("Player " + (index + 1)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                            unfocusedTextColor = Color.White,
                            focusedTextColor = Color.White,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.35f),
                            focusedBorderColor = Gold,
                            unfocusedLabelColor = Color.White.copy(alpha = 0.6f),
                            focusedLabelColor = Gold,
                            cursorColor = Gold
                        )
                    )
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = CardCream), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("📜 Starting conditions", fontWeight = FontWeight.Black, color = CardInk)
                    Text("₹500 cash per player", color = CardInk.copy(alpha = 0.8f))
                    Text("No shares initially", color = CardInk.copy(alpha = 0.8f))
                    Text("3 rounds per Bargain Period", color = CardInk.copy(alpha = 0.8f))
                    Text("1 transaction per player per round", color = CardInk.copy(alpha = 0.8f))
                }
            }
            Spacer(Modifier.height(4.dp))
            GameButton("START GAME", onClick = onStart)
            OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Back", color = Color.White) }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun SetupStepper(
    label: String,
    value: Int,
    minimum: String,
    maximum: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(label, color = Navy, fontWeight = FontWeight.SemiBold)
                Text("Range $minimum–$maximum", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = onMinus) { Text("−") }
                Text("$value", modifier = Modifier.width(42.dp), fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = onPlus) { Text("+") }
            }
        }
    }
}

@Composable
private fun MarketHistoryDialog(
    state: GameState,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Shared Market History", color = Navy, fontWeight = FontWeight.Bold)
                Text(
                    "Settlement results visible to every player",
                    color = Color.Gray,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        text = {
            if (state.marketHistory.isEmpty()) {
                Text("No settlement has been completed yet. Company prices will appear here after the first Bargain Period.")
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().height(420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    state.marketHistory.asReversed().forEach { entry ->
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFEAF0F7))) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Bargain Period ${entry.bargainPeriod}", color = Navy, fontWeight = FontWeight.Bold)
                                    val currency = entry.currencyCardNetPercentage
                                    Text(
                                        "Currency ${if (currency > 0) "+" else ""}${currency}%",
                                        color = when {
                                            currency > 0 -> Green
                                            currency < 0 -> Red
                                            else -> Color.Gray
                                        },
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Company.entries.forEach { company ->
                                    val result = entry.companies.getValue(company)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(company.displayName, color = Navy, modifier = Modifier.weight(1f))
                                        Text(
                                            when {
                                                result.isInsolvent -> "₹0  •  Insolvent"
                                                result.suspendedForNextPeriod -> "₹${result.price}  •  Suspended next"
                                                result.movement > 0 -> "₹${result.price}  •  +₹${result.movement}"
                                                result.movement < 0 -> "₹${result.price}  •  −₹${-result.movement}"
                                                else -> "₹${result.price}  •  No change"
                                            },
                                            color = when {
                                                result.isInsolvent || result.movement < 0 -> Red
                                                result.movement > 0 -> Green
                                                else -> Navy
                                            },
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun TradingScreen(
    state: GameState, message: String?, onPass: () -> Unit, onCompany: (Company) -> Unit,
    onHistoryCompany: (Company) -> Unit, onMarketHistory: () -> Unit,
    onRightsIssueCompany: (Company, Int) -> Unit, onExit: () -> Unit,
    onBeginReview: () -> Unit, onSpecialAction: (GameCommand) -> Unit,
    onResolveCompanyReview: (GameCommand.ResolveCompanyCardReview) -> Unit,
    onApplyReviewedMovements: () -> Unit, onResolveCurrencyCards: () -> Unit,
    onPlayShareSuspended: (PlayerId, Company) -> Unit,
    onFinishSettlementEffects: () -> Unit, onNextPeriod: () -> Unit
) {
    val player = state.players[state.activePlayerIndex]
    val rightsOffer = state.pendingRightsIssue?.takeIf { it.isOfferPending(player.id) }
    var rightsResponseQuantity by remember(state.bargainPeriod, state.round, player.id) { mutableStateOf("1") }
    val portfolioValue = Company.entries.sumOf { c -> player.sharesIn(c) * state.market.getValue(c).price }
    val wealth = player.cash + portfolioValue
    val trading = state.phase == GamePhase.BARGAINING
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFFFF4E9), Color(0xFFEAF4FF), Color(0xFFF5EDFF)))).verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("📈 THE TRADING FLOOR", color = Color(0xFF25234A), fontSize = 18.sp, fontWeight = FontWeight.Black)
                    Text("All 7 stocks • all player holdings • live prices", color = Color(0xFF69798E), fontSize = 10.sp)
                }
                TextButton(onClick = onMarketHistory) { Text("🕘", fontSize = 16.sp) }
            }
            TickerTape(items = Company.entries.map { company ->
                val market = state.market.getValue(company)
                val movement = market.latestMovement ?: 0
                companyShortName(company) + " ₹" + market.price + "  " + when {
                    market.isInsolvent -> "✕ INSOLVENT"
                    movement > 0 -> "▲ +₹" + movement
                    movement < 0 -> "▼ −₹" + (-movement)
                    else -> "● FLAT"
                }
            }, modifier = Modifier.fillMaxWidth().height(20.dp))
            Spacer(Modifier.height(5.dp))
            Card(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(3.dp)
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 5.dp, vertical = 6.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("COMPANY", Modifier.width(91.dp), color = Color(0xFF7A8798), fontSize = 8.sp, fontWeight = FontWeight.ExtraBold)
                        Text("PRICE", Modifier.width(57.dp), color = Color(0xFF7A8798), fontSize = 8.sp, fontWeight = FontWeight.ExtraBold)
                        state.players.forEachIndexed { index, holder ->
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                Text(
                                    if (holder.id == player.id) "★" else (index + 1).toString(),
                                    color = if (holder.id == player.id) Color(0xFF159B70) else Color(0xFF7A8798),
                                    fontSize = 9.sp, fontWeight = FontWeight.Black
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Company.entries.forEachIndexed { index, company ->
                        val market = state.market.getValue(company)
                        val move = market.latestMovement ?: 0
                        val accent = when {
                            market.isInsolvent || move < 0 -> Color(0xFFE94B5B)
                            move > 0 -> Color(0xFF08A875)
                            else -> Color(0xFF8B72C7)
                        }
                        Row(
                            Modifier.fillMaxWidth()
                                .background(if (index % 2 == 0) Color(0xFFF5F7FB) else Color.White)
                                .padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                Modifier.width(91.dp).clickable { onHistoryCompany(company) },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier.size(27.dp).clip(RoundedCornerShape(7.dp))
                                        .background(companyBrandColor(company)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(companyWordmark(company), color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Black)
                                }
                                Spacer(Modifier.width(4.dp))
                                Text(companyShortName(company), color = Navy, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                            }
                            Column(Modifier.width(57.dp).clickable { onHistoryCompany(company) }, horizontalAlignment = Alignment.Start) {
                                Text("₹" + market.price, color = Navy, fontSize = 12.sp, fontWeight = FontWeight.Black, maxLines = 1)
                                Text(
                                    when { market.isInsolvent -> "✕" ; move > 0 -> "▲" + move; move < 0 -> "▼" + -move; else -> "●" },
                                    color = accent, fontSize = 8.sp, fontWeight = FontWeight.Black, maxLines = 1
                                )
                            }
                            state.players.forEach { holder ->
                                val count = holder.sharesIn(company)
                                Box(
                                    Modifier.weight(1f).padding(horizontal = 1.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (holder.id == player.id) Color(0xFFDDF4E7) else Color(0xFFF0F2F6))
                                        .clickable { onCompany(company) }
                                        .padding(vertical = 5.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        count.toString(),
                                        color = if (holder.id == player.id) Color(0xFF087A4B) else Navy,
                                        fontSize = if (state.players.size > 7) 8.sp else 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        if (index < Company.entries.lastIndex) {
                            androidx.compose.material3.HorizontalDivider(color = Color(0xFFE9EDF3), thickness = 0.5.dp)
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("★ YOU  •  Tap company name for chart", color = Color(0xFF758397), fontSize = 8.sp, fontWeight = FontWeight.Bold)
                        TextButton(
                            onClick = { onCompany(Company.IDEA) },
                            contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)
                        ) { Text("＋ TRADE", color = Color(0xFFE65F2E), fontSize = 9.sp, fontWeight = FontWeight.Black) }
                    }
                    if (state.market.values.any { it.isInsolvent }) {
                        Text("✕ Insolvent stocks cannot be traded.", color = Color(0xFFE94B5B), fontSize = 8.sp)
                    }
                }
            }
        }

        Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF182C58), Color(0xFF472A72), Color(0xFF0C5B69)))).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Column(Modifier.weight(1f)) {
                        Text("SHARE MARKET", color = Color(0xFFFFD166), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                        Text("KING", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                        Text("RULE THE MARKET", color = Color(0xFF71F2B4), fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("BARGAIN PERIOD", color = Color(0xFF9FB3CC), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(state.bargainPeriod.toString() + " / " + state.configuredBargainPeriods, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
                    Text("ROUND " + state.round + " OF 3", color = Color(0xFF62D99A), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Color(0xFF243D68)).padding(13.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("CURRENT PLAYER", color = Color(0xFF91A8C5), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    Text(player.displayName, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(if (trading) "Your move. Make it count." else "Settlement in progress", color = Color(0xFFB7C7D9), fontSize = 11.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("CASH", color = Color(0xFF91A8C5), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    Text("₹" + player.cash, color = Color(0xFF72E2A5), fontSize = 24.sp, fontWeight = FontWeight.Black)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                MetricTile("PORTFOLIO", "₹" + portfolioValue, Modifier.weight(1f), Color(0xFF2764B5))
                MetricTile("TOTAL WEALTH", "₹" + wealth, Modifier.weight(1f), Color(0xFF159B70))
                MetricTile("SHARES", Company.entries.sumOf { player.sharesIn(it) }.toString(), Modifier.weight(1f), Color(0xFF8751C8))
            }
        }

        if (trading && rightsOffer != null) {
            val company = rightsOffer.company
            val held = player.sharesIn(company)
            val maximum = minOf(held / 2, Company.MAX_SHARES_PER_PLAYER_PER_COMPANY - held, player.cash / Company.RIGHTS_ISSUE_PRICE)
            ActionPanel("RIGHTS ISSUE OFFER", "Your eligible subscription for this round.") {
                Text(company.displayName + " • ₹" + Company.RIGHTS_ISSUE_PRICE + " per share • Entitlement " + held / 2, color = Navy)
                OutlinedTextField(value = rightsResponseQuantity, onValueChange = { rightsResponseQuantity = it.filter(Char::isDigit).take(3) },
                    label = { Text("Quantity to buy") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                Button(onClick = { onSpecialAction(GameCommand.ResolveRightsIssue(rightsResponseQuantity.toIntOrNull())) },
                    enabled = (rightsResponseQuantity.toIntOrNull() ?: 0) in 1..maximum, modifier = Modifier.fillMaxWidth()) { Text("ACCEPT & BUY") }
                OutlinedButton(onClick = { onSpecialAction(GameCommand.ResolveRightsIssue(null)) }, modifier = Modifier.fillMaxWidth()) { Text("DECLINE OFFER") }
            }
        } else if (trading) {
            if (player.cardsOf(SpecialCardType.LOAN_STOCK_MATURED) > 0) {
                OutlinedButton(onClick = { onSpecialAction(GameCommand.PlayLoanStockMatured) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Text("PLAY LOAN STOCK MATURED • RECEIVE ₹100")
                }
            }
            if (player.cardsOf(SpecialCardType.RIGHTS_ISSUE) > 0 && state.pendingRightsIssue == null) {
                ActionPanel("RIGHTS ISSUE", "Choose an eligible company.") {
                    Company.entries.filter { c ->
                        val held = player.sharesIn(c)
                        held >= 2 && held < Company.MAX_SHARES_PER_PLAYER_PER_COMPANY && player.cash >= Company.RIGHTS_ISSUE_PRICE && !state.market.getValue(c).isInsolvent
                    }.forEach { c ->
                        OutlinedButton(onClick = {
                            val held = player.sharesIn(c)
                            val quantity = minOf(held / 2, Company.MAX_SHARES_PER_PLAYER_PER_COMPANY - held, player.cash / Company.RIGHTS_ISSUE_PRICE).coerceAtLeast(1)
                            onRightsIssueCompany(c, quantity)
                        }, Modifier.fillMaxWidth()) { Text("PLAY RIGHTS ISSUE — " + c.displayName) }
                    }
                }
            }
            if (player.cardsOf(SpecialCardType.DEBENTURE) > 0) {
                ActionPanel("DEBENTURE", "Redeem shares held in an insolvent company.") {
                    state.market.filter { (c, m) -> m.isInsolvent && player.sharesIn(c) > 0 }.forEach { (c, _) ->
                        OutlinedButton(onClick = { onSpecialAction(GameCommand.RedeemDebenture(c)) }, Modifier.fillMaxWidth()) { Text("REDEEM " + c.displayName) }
                    }
                }
            }
        }

        if (trading) {
            ActionPanel("YOUR PRIVATE CARDS • 10 DEALT THIS PERIOD", "One mixed hand: share-price, currency and special cards. Private to the active player.") {
                player.informationCards.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { owned ->
                            val move = owned.card.movement
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(9.dp))
                                .background(if (move >= 0) Color(0xFFE7F5ED) else Color(0xFFFBEAEC)).padding(10.dp)) {
                                Text(owned.card.company.displayName, color = Navy, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text(if (move > 0) "+₹" + move else "−₹" + (-move), color = if (move > 0) Green else Red, fontSize = 18.sp, fontWeight = FontWeight.Black)
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                player.dealtCards.filter { it.currencyCard != null || it.specialCardType != null }.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { dealt ->
                            val currency = dealt.currencyCard
                            val special = dealt.specialCardType
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(9.dp))
                                .background(if ((currency?.percentage ?: 0) >= 0) Color(0xFFE8F1FF) else Color(0xFFFFF0E5)).padding(10.dp)) {
                                Text(if (currency != null) "CURRENCY" else "SPECIAL CARD", color = Navy, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                                Text(currency?.let { if (it.percentage > 0) "+10% CASH" else "−10% CASH" }
                                    ?: special?.name?.replace('_', ' ' ).orEmpty(),
                                    color = if ((currency?.percentage ?: 0) >= 0) Green else Red,
                                    fontSize = 13.sp, fontWeight = FontWeight.Black)
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        ActionPanel("YOUR RECENT TRANSACTIONS", "Private to you • latest five") {
            val history = state.transactionHistory.filter { it.playerId == player.id }.takeLast(5).asReversed()
            if (history.isEmpty()) Text("Your trades will appear here after your first transaction.", color = Color.Gray)
            history.forEach { t ->
                val label = when (t.type) {
                    TransactionType.BUY -> "Bought " + t.quantity + " " + t.company?.displayName.orEmpty()
                    TransactionType.SELL -> "Sold " + t.quantity + " " + t.company?.displayName.orEmpty()
                    else -> t.type.name.replace('_', ' ')
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(label, color = Navy, fontWeight = FontWeight.SemiBold)
                        Text("Period " + t.bargainPeriod + " • Round " + t.round, color = Color.Gray, fontSize = 10.sp)
                    }
                    Text((if (t.cashDelta >= 0) "+" else "−") + "₹" + kotlin.math.abs(t.cashDelta),
                        color = if (t.cashDelta >= 0) Green else Red, fontWeight = FontWeight.Bold)
                }
            }
        }

        when (state.phase) {
            GamePhase.BARGAINING -> GameButton("PASS THIS TURN", modifier = Modifier.padding(horizontal = 16.dp), onClick = onPass)
            GamePhase.SETTLEMENT -> SettlementScreen(state, onBeginReview, onResolveCompanyReview, onApplyReviewedMovements,
                onResolveCurrencyCards, onPlayShareSuspended, onFinishSettlementEffects, onNextPeriod)
            GamePhase.COMPLETED -> ActionPanel("GAME COMPLETE", "Final wealth leaderboard") {
                state.players.sortedByDescending { p -> p.cash + Company.entries.sumOf { c -> p.sharesIn(c) * state.market.getValue(c).price } }.forEachIndexed { index, p ->
                    val total = p.cash + Company.entries.sumOf { c -> p.sharesIn(c) * state.market.getValue(c).price }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text((index + 1).toString() + ". " + p.displayName, color = Navy, fontWeight = FontWeight.Bold)
                        Text("₹" + total, color = Green, fontWeight = FontWeight.Black)
                    }
                }
            }
            else -> Unit
        }
        AnimatedVisibility(visible = message != null, enter = fadeIn() + slideInVertically()) {
            Text(message.orEmpty(), Modifier.padding(16.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFFFE2A8)).padding(13.dp),
                color = Color(0xFF70440B), fontWeight = FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("RULE THE MARKET. BECOME THE KING.", color = Color(0xFF7C899A), fontSize = 9.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = onExit) { Text("EXIT GAME") }
        }
        Spacer(Modifier.height(24.dp))
    }
}



private fun companyWordmark(company: Company): String = when (company) {
    Company.IDEA -> "idea"
    Company.KOTAK_BANK -> "K"
    Company.TATA_MOTORS -> "TATA"
    Company.ONGC -> "ONGC"
    Company.HAL -> "HAL"
    Company.L_AND_T -> "L&T"
    Company.RELIANCE -> "R"
}

private fun companyShortName(company: Company): String = when (company) {
    Company.IDEA -> "IDEA"
    Company.KOTAK_BANK -> "KOTAK"
    Company.TATA_MOTORS -> "TATA"
    Company.ONGC -> "ONGC"
    Company.HAL -> "HAL"
    Company.L_AND_T -> "L&T"
    Company.RELIANCE -> "RELIANCE"
}

private fun companyBrandColor(company: Company): Color = when (company) {
    Company.IDEA -> Color(0xFFE85B32)
    Company.KOTAK_BANK -> Color(0xFFED6B21)
    Company.TATA_MOTORS -> Color(0xFF2764B5)
    Company.ONGC -> Color(0xFF138C68)
    Company.HAL -> Color(0xFF284C80)
    Company.L_AND_T -> Color(0xFF1768A8)
    Company.RELIANCE -> Color(0xFF2C4C91)
}


private fun companyArtwork(company: Company): Int = when (company) {
    Company.IDEA -> R.drawable.company_idea
    Company.KOTAK_BANK -> R.drawable.company_kotak
    Company.TATA_MOTORS -> R.drawable.company_tata
    Company.ONGC -> R.drawable.company_ongc
    Company.HAL -> R.drawable.company_hal
    Company.L_AND_T -> R.drawable.company_lt
    Company.RELIANCE -> R.drawable.company_reliance
}

@Composable
private fun MetricTile(label: String, value: String, modifier: Modifier, tint: Color) {
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(tint).padding(9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, color = Color(0xFFD2DCE8), fontSize = 8.sp, fontWeight = FontWeight.Bold)
        Text(value, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black, maxLines = 1)
    }
}

@Composable
private fun ActionPanel(title: String, subtitle: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp), shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(title, color = Navy, fontSize = 13.sp, fontWeight = FontWeight.Black)
            Text(subtitle, color = Color(0xFF758397), fontSize = 11.sp)
            content()
        }
    }
}

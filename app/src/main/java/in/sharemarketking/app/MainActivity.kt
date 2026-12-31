package sharemarketking.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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

private val Navy = Color(0xFF14243A)
private val Green = Color(0xFF16834A)
private val Red = Color(0xFFC43D42)
private val Page = Color(0xFFF4F6F8)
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
                primary = Navy,
                secondary = Green,
                background = Page,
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

    Surface(modifier = Modifier.fillMaxSize(), color = Page) {
        when (screen) {
            "home" -> HomeScreen(
                hasSavedGame = game != null,
                onResumeGame = {
                    screen = if (game?.phase == GamePhase.BARGAINING) "handover" else "game"
                },
                onNewGame = { screen = "setup" }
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
                    game = GameEngine.startGame(
                        GameState(players = players, configuredBargainPeriods = periodCount),
                        MarketCardDecks.sharePriceCardInstances(players.size).shuffled()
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
                            game = GameEngine.applyCurrencyCards(
                                current, MarketCardDecks.currencyCards(current.players.size).shuffled()
                            )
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
                            game = GameEngine.beginNextBargainPeriod(
                                current, GameEngine.sharePriceCardsAvailableForNextPeriod(current).shuffled()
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
                        Text("Use any Share Suspended cards now, after all transactions and currency settlement.")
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
                            Text("Finish special effects and record market history")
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
    Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("PASS THE DEVICE", color = Green, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(18.dp))
        Text(playerLabel, color = Navy, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black)
        Text("It's your turn", color = Navy, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))
        Text("Bargain Period $period  •  Round $round", color = Color.Gray)
        Spacer(Modifier.height(28.dp))
        Text("Make sure the previous player cannot see your private information cards before continuing.",
            color = Color.DarkGray, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(28.dp))
        Button(onClick = onReady, modifier = Modifier.fillMaxWidth()) {
            Text("I'm ready — show my turn")
        }
    }
}

@Composable
private fun HomeScreen(
    hasSavedGame: Boolean,
    onResumeGame: () -> Unit,
    onNewGame: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("SHARE MARKET", color = Navy, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
        Text("KING", color = Green, style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(8.dp))
        Text("Rule the Market. Become the King.", color = Navy, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(36.dp))
        if (hasSavedGame) {
            OutlinedButton(onClick = onResumeGame, modifier = Modifier.fillMaxWidth()) {
                Text("Resume Saved Game", modifier = Modifier.padding(vertical = 6.dp))
            }
            Spacer(Modifier.height(8.dp))
        }
        Button(onClick = onNewGame, modifier = Modifier.fillMaxWidth()) {
            Text("New Pass & Play Game", modifier = Modifier.padding(vertical = 6.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text("Build your portfolio. Outsmart the market.", color = Color.DarkGray)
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
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Text("New game", style = MaterialTheme.typography.headlineLarge, color = Navy, fontWeight = FontWeight.Bold)
        Text("Pass & Play", color = Green, style = MaterialTheme.typography.titleMedium)
        SetupStepper("Players", playerCount, "2", "10", { onPlayersChange((playerCount - 1).coerceAtLeast(2)) }, { onPlayersChange((playerCount + 1).coerceAtMost(10)) })
        SetupStepper("Bargain Periods", periodCount, "3", "15", { onPeriodsChange((periodCount - 1).coerceAtLeast(3)) }, { onPeriodsChange((periodCount + 1).coerceAtMost(15)) })
        Text("Player names", color = Navy, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        (0 until playerCount).forEach { index ->
            OutlinedTextField(
                value = playerNames[index],
                onValueChange = { onPlayerNameChange(index, it.take(24)) },
                label = { Text("Player " + (index + 1)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Starting conditions", fontWeight = FontWeight.Bold, color = Navy)
                Text("₹500 cash per player")
                Text("No shares initially")
                Text("3 rounds per Bargain Period")
                Text("1 transaction per player per round")
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) { Text("Start Game") }
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Back") }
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
    state: GameState,
    message: String?,
    onPass: () -> Unit,
    onCompany: (Company) -> Unit,
    onHistoryCompany: (Company) -> Unit,
    onMarketHistory: () -> Unit,
    onRightsIssueCompany: (Company, Int) -> Unit,
    onExit: () -> Unit,
    onBeginReview: () -> Unit,
    onSpecialAction: (GameCommand) -> Unit,
    onResolveCompanyReview: (GameCommand.ResolveCompanyCardReview) -> Unit,
    onApplyReviewedMovements: () -> Unit,
    onResolveCurrencyCards: () -> Unit,
    onPlayShareSuspended: (PlayerId, Company) -> Unit,
    onFinishSettlementEffects: () -> Unit,
    onNextPeriod: () -> Unit
) {
    val player = state.players[state.activePlayerIndex]
    val rightsOffer = state.pendingRightsIssue?.takeIf { it.isOfferPending(player.id) }
    var rightsResponseQuantity by remember(state.bargainPeriod, state.round, player.id) { mutableStateOf("1") }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Column {
                Text("SHARE MARKET KING", color = Navy, fontWeight = FontWeight.Black)
                Text("Period ${state.bargainPeriod}/${state.configuredBargainPeriods}  •  Round ${state.round}/3", color = Color.Gray)
            }
            TextButton(onClick = onExit) { Text("Exit") }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Navy), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("CURRENT TURN", color = Color(0xFFB9C9DA), style = MaterialTheme.typography.labelMedium)
                Text(player.displayName, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Cash  ₹${player.cash}", color = Color.White)
                Text("One transaction available", color = Color(0xFFB9C9DA))
            }
        }
        val portfolioValue = Company.entries.sumOf { company ->
            player.sharesIn(company) * state.market.getValue(company).price
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("YOUR PORTFOLIO", color = Navy, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Shares value")
                    Text("₹$portfolioValue", fontWeight = FontWeight.SemiBold)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Total wealth")
                    Text("₹${player.cash + portfolioValue}", color = Green, fontWeight = FontWeight.Bold)
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFEAF0F7))) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("YOUR PRIVATE INFORMATION CARDS", color = Navy, fontWeight = FontWeight.Bold)
                Text("Only you should view these. You may consult them throughout all 3 rounds.",
                    color = Color.DarkGray, style = MaterialTheme.typography.bodySmall)
                player.informationCards.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { owned ->
                            Card(
                                modifier = Modifier.weight(1f),
                                colors = CardDefaults.cardColors(containerColor = Color.White)
                            ) {
                                Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                    Text(owned.card.company.displayName, color = Navy, fontWeight = FontWeight.SemiBold)
                                    val movement = owned.card.movement
                                    Text(
                                        if (movement > 0) "+₹$movement" else "−₹${-movement}",
                                        color = if (movement > 0) Green else Red,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        if (state.phase == GamePhase.BARGAINING && rightsOffer != null) {
            val company = rightsOffer.company
            val held = player.sharesIn(company)
            val maxEntitlement = minOf(
                held / 2,
                Company.MAX_SHARES_PER_PLAYER_PER_COMPANY - held,
                player.cash / Company.RIGHTS_ISSUE_PRICE
            )
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFEAF0F7))) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("RIGHTS ISSUE OFFER", color = Navy, fontWeight = FontWeight.Bold)
                    Text(company.displayName + "  •  ₹" + Company.RIGHTS_ISSUE_PRICE + " per share")
                    Text("Your entitlement: " + (held / 2) + " shares. Affordable now: " + maxEntitlement)
                    OutlinedTextField(
                        value = rightsResponseQuantity,
                        onValueChange = { rightsResponseQuantity = it.filter(Char::isDigit).take(3) },
                        label = { Text("Quantity to buy") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                    Button(
                        onClick = { onSpecialAction(GameCommand.ResolveRightsIssue(rightsResponseQuantity.toIntOrNull())) },
                        enabled = (rightsResponseQuantity.toIntOrNull() ?: 0) in 1..maxEntitlement,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Accept and buy shares") }
                    OutlinedButton(
                        onClick = { onSpecialAction(GameCommand.ResolveRightsIssue(null)) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Decline offer") }
                }
            }
        } else if (state.phase == GamePhase.BARGAINING) {
            if (player.cardsOf(SpecialCardType.LOAN_STOCK_MATURED) > 0) {
                OutlinedButton(
                    onClick = { onSpecialAction(GameCommand.PlayLoanStockMatured) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Use Loan Stock Matured — receive ₹100") }
            }
            if (player.cardsOf(SpecialCardType.RIGHTS_ISSUE) > 0 && state.pendingRightsIssue == null) {
                Text("Rights Issue", color = Navy, fontWeight = FontWeight.Bold)
                Company.entries.filter { company ->
                    val held = player.sharesIn(company)
                    held >= 2 && held < Company.MAX_SHARES_PER_PLAYER_PER_COMPANY &&
                        player.cash >= Company.RIGHTS_ISSUE_PRICE &&
                        !state.market.getValue(company).isInsolvent
                }.forEach { company ->
                    OutlinedButton(
                        onClick = {
                            val held = player.sharesIn(company)
                            val quantity = minOf(
                                held / 2,
                                Company.MAX_SHARES_PER_PLAYER_PER_COMPANY - held,
                                player.cash / Company.RIGHTS_ISSUE_PRICE
                            ).coerceAtLeast(1)
                            onRightsIssueCompany(company, quantity)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Play Rights Issue — " + company.displayName) }
                }
            }
            if (player.cardsOf(SpecialCardType.DEBENTURE) > 0) {
                state.market.filter { (company, market) ->
                    market.isInsolvent && player.sharesIn(company) > 0
                }.forEach { (company, _) ->
                    OutlinedButton(
                        onClick = { onSpecialAction(GameCommand.RedeemDebenture(company)) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Redeem Debenture — " + company.displayName) }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Trading floor", style = MaterialTheme.typography.titleLarge, color = Navy, fontWeight = FontWeight.Bold)
            TextButton(onClick = onMarketHistory) { Text("Market history") }
        }
        Company.entries.forEach { company ->
            val market = state.market.getValue(company)
            val holding = player.sharesIn(company)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(company.displayName, color = Navy, fontWeight = FontWeight.Bold)
                        Text("All players' holdings", color = Color.Gray, style = MaterialTheme.typography.labelSmall)
                        state.players.forEach { holder ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    holder.displayName + if (holder.id == player.id) " (you)" else "",
                                    color = if (holder.id == player.id) Navy else Color.DarkGray,
                                    fontWeight = if (holder.id == player.id) FontWeight.Bold else FontWeight.Normal,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    "${holder.sharesIn(company)} shares",
                                    color = if (holder.sharesIn(company) > 0) Navy else Color.Gray,
                                    fontWeight = if (holder.sharesIn(company) > 0) FontWeight.SemiBold else FontWeight.Normal,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("₹${market.price}", color = Navy, fontWeight = FontWeight.Bold)
                        val movement = market.latestMovement ?: 0
                        Text(
                            if (market.isInsolvent) "INSOLVENT" else if (movement > 0) "↑ ₹$movement" else if (movement < 0) "↓ ₹${-movement}" else "—",
                            color = if (market.isInsolvent) Red else if (movement > 0) Green else if (movement < 0) Red else Color.Gray,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    Column {
                        TextButton(onClick = { onHistoryCompany(company) }) { Text("History") }
                        TextButton(
                            onClick = { onCompany(company) },
                            enabled = state.phase == GamePhase.BARGAINING && rightsOffer == null
                        ) { Text("Trade") }
                    }
                }
            }
        }
        Text("Your transaction history", style = MaterialTheme.typography.titleLarge, color = Navy, fontWeight = FontWeight.Bold)
        val personalHistory = state.transactionHistory.filter { it.playerId == player.id }.takeLast(5).asReversed()
        Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (personalHistory.isEmpty()) {
                    Text("Your completed transactions will appear here.", color = Color.Gray)
                } else {
                    personalHistory.forEach { transaction ->
                        val description = when (transaction.type) {
                            TransactionType.BUY -> "Bought ${transaction.quantity} ${transaction.company?.displayName.orEmpty()}"
                            TransactionType.SELL -> "Sold ${transaction.quantity} ${transaction.company?.displayName.orEmpty()}"
                            else -> transaction.type.name.replace('_', ' ')
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Text(description, color = Navy, fontWeight = FontWeight.Medium)
                                Text("Period ${transaction.bargainPeriod} • Round ${transaction.round}", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                            }
                            Text(if (transaction.cashDelta >= 0) "+₹${transaction.cashDelta}" else "−₹${-transaction.cashDelta}",
                                color = if (transaction.cashDelta >= 0) Green else Red)
                        }
                    }
                }
            }
        }
        when (state.phase) {
            GamePhase.BARGAINING -> Button(onClick = onPass, modifier = Modifier.fillMaxWidth()) {
                Text("Pass this transaction")
            }
            GamePhase.SETTLEMENT -> SettlementScreen(
                state, onBeginReview, onResolveCompanyReview, onApplyReviewedMovements,
                onResolveCurrencyCards, onPlayShareSuspended,
                onFinishSettlementEffects, onNextPeriod
            )
            GamePhase.COMPLETED -> Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("GAME COMPLETE", color = Green, fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleLarge)
                    Text("Final wealth", color = Navy, fontWeight = FontWeight.Bold)
                    state.players.sortedByDescending { finalPlayer ->
                        finalPlayer.cash + Company.entries.sumOf { company ->
                            finalPlayer.sharesIn(company) * state.market.getValue(company).price
                        }
                    }.forEach { finalPlayer ->
                        val wealth = finalPlayer.cash + Company.entries.sumOf { company ->
                            finalPlayer.sharesIn(company) * state.market.getValue(company).price
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(finalPlayer.displayName)
                            Text("₹" + wealth, color = Green, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            else -> Unit
        }
        if (message != null) Text(message, color = Navy, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))
    }
}

package sharemarketking.app.network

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import sharemarketking.game.Company
import sharemarketking.game.GameCommand
import sharemarketking.game.GamePhase
import sharemarketking.game.PlayerGameView
import sharemarketking.game.SpecialCardType

/**
 * Remote player's private screen. It only accepts PlayerGameView, never GameState;
 * all actions are commands sent to the host for validation and application.
 */
@Composable
fun RemotePlayerScreen(
    view: PlayerGameView,
    connected: Boolean,
    message: String?,
    onCommand: (GameCommand) -> Unit,
    onLeave: () -> Unit
) {
    var selectedCompany by remember { mutableStateOf<Company?>(null) }
    var quantity by remember { mutableStateOf("1") }
    var reviewSelections by remember { mutableStateOf<Map<Company, String?>>(emptyMap()) }
    val me = view.players.first { it.id == view.viewerId }
    val isMyTurn = view.activePlayerId == view.viewerId

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("SHARE MARKET KING", style = MaterialTheme.typography.headlineSmall)
        Text(
            if (connected) "Connected • Revision ${view.revisionLabel()}" else "Reconnecting…",
            color = if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
        )
        Text("Bargain Period ${view.bargainPeriod} • Round ${view.round} • ${view.phase}")
        Text("Welcome, ${me.displayName}", style = MaterialTheme.typography.titleLarge)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("YOUR PRIVATE PORTFOLIO", style = MaterialTheme.typography.titleMedium)
                Text("Cash: ₹${view.ownPortfolio.cash}")
                Company.entries.forEach { company ->
                    Text("${company.displayName}: ${view.ownPortfolio.holdings[company] ?: 0} shares")
                }
                Text("Special cards: " + view.ownPortfolio.specialCards.entries.joinToString {
                    "${it.key}: ${it.value}"
                })
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("MARKET", style = MaterialTheme.typography.titleMedium)
                Company.entries.forEach { company ->
                    val market = view.market.getValue(company)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(company.displayName)
                        Text(if (market.isInsolvent) "INSOLVENT" else "₹${market.price}")
                    }
                }
            }
        }
        if (view.phase == GamePhase.BARGAINING) {
            Text(if (isMyTurn) "YOUR TURN" else "Waiting for ${view.players.first { it.id == view.activePlayerId }.displayName}")
            if (isMyTurn) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { selectedCompany = Company.entries.first(); quantity = "1" }) {
                        Text("Buy / Sell")
                    }
                    Button(onClick = { onCommand(GameCommand.Pass) }) { Text("Pass") }
                }
                if ((view.ownPortfolio.specialCards[SpecialCardType.LOAN_STOCK_MATURED] ?: 0) > 0) {
                    OutlinedButton(onClick = { onCommand(GameCommand.PlayLoanStockMatured) }) {
                        Text("Play Loan Stock Matured")
                    }
                }
                val pendingRightsIssue = view.pendingRightsIssue
                if (pendingRightsIssue?.isOfferPending(view.viewerId) == true) {
                    Text("Rights Issue offer: ${pendingRightsIssue.company.displayName}")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onCommand(GameCommand.ResolveRightsIssue(null)) }) { Text("Decline") }
                        OutlinedButton(onClick = { onCommand(GameCommand.ResolveRightsIssue(1)) }) { Text("Accept 1") }
                    }
                }
                Company.entries.filter {
                    (view.ownPortfolio.specialCards[SpecialCardType.DEBENTURE] ?: 0) > 0 &&
                        view.market.getValue(it).isInsolvent && (view.ownPortfolio.holdings[it] ?: 0) > 0
                }.forEach { company ->
                    OutlinedButton(onClick = { onCommand(GameCommand.RedeemDebenture(company)) }) {
                        Text("Redeem Debenture: ${company.displayName}")
                    }
                }
            }
        } else if (view.phase == GamePhase.SETTLEMENT) {
            Text("SETTLEMENT")
            val review = view.settlementCardReview
            if (review != null) {
                Company.entries.forEach { company ->
                    val leadership = view.leadership[company]
                    val isDirector = leadership?.director == view.viewerId
                    val isChairman = leadership?.chairman == view.viewerId
                    if ((isDirector || isChairman) && company !in review.completedCompanies) {
                        val cards = review.revealedCards.filter { it.card.company == company }
                        Text("${company.displayName} review")
                        cards.forEach { card ->
                            val selected = reviewSelections[company] == card.cardId
                            OutlinedButton(onClick = {
                                reviewSelections = reviewSelections + (company to if (selected) null else card.cardId)
                            }) {
                                Text((if (selected) "Selected: " else "Choose removal: ") + card.card.movement)
                            }
                        }
                        Button(onClick = {
                            val chosen = reviewSelections[company]
                            onCommand(GameCommand.ResolveCompanyCardReview(
                                company = company,
                                directorRemovalCardId = if (isDirector) chosen else null,
                                chairmanRemovalCardId = if (isChairman) chosen else null
                            ))
                        }) { Text("Submit ${company.displayName} review") }
                    }
                }
            }
            if ((view.ownPortfolio.specialCards[SpecialCardType.SHARE_SUSPENDED] ?: 0) > 0 &&
                view.bargainPeriod < view.configuredBargainPeriods) {
                Text("Share Suspended is optional. You may skip it.")
                Company.entries.filter { it !in view.shareSuspendedCompanies }.forEach { company ->
                    OutlinedButton(onClick = {
                        onCommand(GameCommand.PlayShareSuspended(view.viewerId, company))
                    }) { Text("Suspend ${company.displayName} next period") }
                }
            }
            Text("The host coordinates settlement stages and period changes.")
        }
        Text("YOUR DEALT CARDS", style = MaterialTheme.typography.titleMedium)
        view.ownDealtCards.forEach { card -> Text(card.toString()) }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onLeave, modifier = Modifier.fillMaxWidth()) { Text("Leave room") }
    }

    val company = selectedCompany
    if (company != null) {
        AlertDialog(
            onDismissRequest = { selectedCompany = null },
            title = { Text(company.displayName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Company.entries.forEach { option ->
                        Text("${option.displayName}: ₹${view.market.getValue(option).price}")
                    }
                    OutlinedTextField(
                        value = quantity,
                        onValueChange = { quantity = it.filter(Char::isDigit).take(3) },
                        label = { Text("Quantity") }
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        onCommand(GameCommand.Buy(company, quantity.toIntOrNull() ?: 0))
                        selectedCompany = null
                    }) { Text("Buy") }
                    TextButton(onClick = {
                        onCommand(GameCommand.Sell(company, quantity.toIntOrNull() ?: 0))
                        selectedCompany = null
                    }) { Text("Sell") }
                }
            },
            dismissButton = { TextButton(onClick = { selectedCompany = null }) { Text("Cancel") } }
        )
    }
}

private fun PlayerGameView.revisionLabel(): String = "live"

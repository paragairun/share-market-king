package sharemarketking.app.network

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sharemarketking.app.R
import sharemarketking.game.Company
import sharemarketking.game.GameCommand
import sharemarketking.game.GamePhase
import sharemarketking.game.MixedGameCard
import sharemarketking.game.PlayerGameView
import sharemarketking.game.SpecialCardType

private val FloorNavy = Color(0xFF182C58)
private val FloorGold = Color(0xFFFFD166)
private val FloorInk = Color(0xFF25234A)
private val FloorGreen = Color(0xFF159B70)
private val FloorRed = Color(0xFFE94B5B)
private val FloorMuted = Color(0xFF758397)


private fun MixedGameCard.displayLabel(): String {
    val share = sharePriceCard
    if (share != null) {
        val movement = share.movement
        return "${share.company.displayName} ${if (movement > 0) "+" else "−"}₹${kotlin.math.abs(movement)}"
    }

    val currency = currencyCard
    if (currency != null) {
        return "CURRENCY • ${if (currency.percentage > 0) "+" else ""}${currency.percentage}%"
    }

    return when (specialCardType) {
        SpecialCardType.LOAN_STOCK_MATURED -> "LOAN STOCK MATURED"
        SpecialCardType.RIGHTS_ISSUE -> "RIGHTS ISSUE"
        SpecialCardType.DEBENTURE -> "DEBENTURE"
        SpecialCardType.SHARE_SUSPENDED -> "SHARE SUSPENDED"
        null -> "UNKNOWN CARD"
    }
}

private fun companyLogo(company: Company): Int = when (company) {
    Company.IDEA -> R.drawable.company_idea
    Company.KOTAK_BANK -> R.drawable.company_kotak
    Company.TATA_MOTORS -> R.drawable.company_tata
    Company.ONGC -> R.drawable.company_ongc
    Company.HAL -> R.drawable.company_hal
    Company.L_AND_T -> R.drawable.company_lt
    Company.RELIANCE -> R.drawable.company_reliance
}

/** Player-safe version of the standard game UI. It accepts only the viewer-scoped projection. */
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
    val active = view.players.firstOrNull { it.id == view.activePlayerId }
    val myTurn = view.activePlayerId == view.viewerId
    val portfolio = Company.entries.sumOf { (view.ownPortfolio.holdings[it] ?: 0) * view.market.getValue(it).price }
    val wealth = portfolio + view.ownPortfolio.cash

    Column(
        Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0xFFFFF4E9), Color(0xFFEAF4FF), Color(0xFFF5EDFF))))
    ) {
        // The Trading Floor stays first, matching the standard game screen.
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("📈 THE TRADING FLOOR", color = FloorInk, fontSize = 18.sp, fontWeight = FontWeight.Black)
                    Text("All 7 stocks • all player holdings • live prices", color = FloorMuted, fontSize = 10.sp)
                }
                Text(if (connected) "● LIVE" else "● RECONNECTING", color = if (connected) FloorGreen else FloorRed, fontSize = 9.sp, fontWeight = FontWeight.Black)
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(7.dp)).background(FloorNavy).padding(7.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Company.entries.forEach { company ->
                    val market = view.market.getValue(company)
                    val movement = market.latestMovement ?: 0
                    Text(
                        "${company.name.replace('_', ' ')} ₹${market.price} " + when {
                            market.isInsolvent -> "✕"
                            movement > 0 -> "▲"
                            movement < 0 -> "▼"
                            else -> "●"
                        },
                        color = when { market.isInsolvent || movement < 0 -> Color(0xFFFF8B94); movement > 0 -> Color(0xFF71F2B4); else -> Color.White },
                        fontSize = 7.sp, fontWeight = FontWeight.Bold, maxLines = 1
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = Color.White), elevation = CardDefaults.cardElevation(3.dp)) {
                Column(Modifier.fillMaxWidth().padding(7.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Text("COMPANY", Modifier.weight(1.6f), color = FloorMuted, fontSize = 8.sp, fontWeight = FontWeight.ExtraBold)
                        Text("PRICE", Modifier.weight(1f), color = FloorMuted, fontSize = 8.sp, fontWeight = FontWeight.ExtraBold)
                        view.players.forEachIndexed { index, holder ->
                            Text(
                                if (holder.id == view.viewerId) "★" else (index + 1).toString(),
                                Modifier.weight(1f), color = if (holder.id == view.viewerId) FloorGreen else FloorMuted,
                                fontSize = 8.sp, fontWeight = FontWeight.ExtraBold,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                    Company.entries.forEachIndexed { index, company ->
                        val market = view.market.getValue(company)
                        val movement = market.latestMovement ?: 0
                        Row(
                            Modifier.fillMaxWidth().background(if (index % 2 == 0) Color(0xFFF5F7FB) else Color.White).padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(Modifier.weight(1.6f), verticalAlignment = Alignment.CenterVertically) {
                                Image(painterResource(companyLogo(company)), contentDescription = company.displayName, modifier = Modifier.size(27.dp).clip(RoundedCornerShape(7.dp)))
                                Text(company.displayName, Modifier.padding(start = 5.dp), color = FloorInk, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                            }
                            Column(Modifier.weight(1f)) {
                                Text("₹${market.price}", color = FloorInk, fontSize = 12.sp, fontWeight = FontWeight.Black)
                                Text(
                                    when { market.isInsolvent -> "INSOLVENT"; movement > 0 -> "▲ +₹${movement}"; movement < 0 -> "▼ −₹${-movement}"; else -> "● FLAT" },
                                    color = when { market.isInsolvent || movement < 0 -> FloorRed; movement > 0 -> FloorGreen; else -> FloorMuted },
                                    fontSize = 8.sp, fontWeight = FontWeight.Bold
                                )
                            }
                            view.players.forEach { holder ->
                                Text(
                                    holder.sharesIn(company).toString(), Modifier.weight(1f),
                                    color = if (holder.id == view.viewerId) FloorGreen else FloorInk,
                                    fontSize = 11.sp, fontWeight = FontWeight.Black,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                    }
                    Text(
                        view.players.mapIndexed { index, holder ->
                            (if (holder.id == view.viewerId) "★ YOU: " else "${index + 1}: ") + holder.displayName
                        }.joinToString("  •  "),
                        color = FloorMuted, fontSize = 8.sp
                    )
                }
            }
        }

        Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(FloorNavy, Color(0xFF472A72), Color(0xFF0C5B69)))).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("SHARE MARKET", color = FloorGold, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    Text("KING", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                    Text("RULE THE MARKET", color = Color(0xFF71F2B4), fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("BARGAIN PERIOD", color = Color(0xFF9FB3CC), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text("${view.bargainPeriod} / ${view.configuredBargainPeriods}", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
                    Text("ROUND ${view.round} OF 3", color = Color(0xFF62D99A), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Color(0xFF243D68)).padding(13.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("CURRENT PLAYER", color = Color(0xFF91A8C5), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    Text(me.displayName, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(if (myTurn) "Your move. Make it count." else "Waiting for ${active?.displayName ?: "the next player"}", color = Color(0xFFB7C7D9), fontSize = 11.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("CASH", color = Color(0xFF91A8C5), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    Text("₹${view.ownPortfolio.cash}", color = Color(0xFF72E2A5), fontSize = 24.sp, fontWeight = FontWeight.Black)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Metric("PORTFOLIO", "₹$portfolio", Modifier.weight(1f), Color(0xFF2764B5))
                Metric("TOTAL WEALTH", "₹$wealth", Modifier.weight(1f), FloorGreen)
                Metric("SHARES", Company.entries.sumOf { view.ownPortfolio.holdings[it] ?: 0 }.toString(), Modifier.weight(1f), Color(0xFF8751C8))
            }
        }

        if (view.phase == GamePhase.BARGAINING) {
            Panel("YOUR TRADING ACTIONS", if (myTurn) "Choose a company to trade, or pass this round." else "Waiting for ${active?.displayName ?: "the active player"}.") {
                if (myTurn) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { selectedCompany = Company.entries.first(); quantity = "1" }, modifier = Modifier.weight(1f)) { Text("＋ BUY / SELL") }
                        OutlinedButton(onClick = { onCommand(GameCommand.Pass) }, modifier = Modifier.weight(1f)) { Text("PASS") }
                    }
                    if ((view.ownPortfolio.specialCards[SpecialCardType.LOAN_STOCK_MATURED] ?: 0) > 0) {
                        OutlinedButton(onClick = { onCommand(GameCommand.PlayLoanStockMatured) }, modifier = Modifier.fillMaxWidth()) { Text("PLAY LOAN STOCK MATURED") }
                    }
                    view.pendingRightsIssue?.takeIf { it.isOfferPending(view.viewerId) }?.let { pending ->
                        Text("RIGHTS ISSUE • ${pending.company.displayName}", color = FloorInk, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onCommand(GameCommand.ResolveRightsIssue(null)) }, modifier = Modifier.weight(1f)) { Text("DECLINE") }
                            Button(onClick = { onCommand(GameCommand.ResolveRightsIssue(1)) }, modifier = Modifier.weight(1f)) { Text("ACCEPT 1") }
                        }
                    }
                    if ((view.ownPortfolio.specialCards[SpecialCardType.DEBENTURE] ?: 0) > 0) {
                        Company.entries.filter { view.market.getValue(it).isInsolvent && (view.ownPortfolio.holdings[it] ?: 0) > 0 }.forEach { company ->
                            OutlinedButton(onClick = { onCommand(GameCommand.RedeemDebenture(company)) }) { Text("REDEEM DEBENTURE • ${company.displayName}") }
                        }
                    }
                } else {
                    Text("Your controls activate when it is your turn.", color = FloorMuted)
                }
            }
        }

        if (view.phase == GamePhase.SETTLEMENT) {
            Panel("SETTLEMENT", "Settlement controls follow the standard game card style.") {
                val review = view.settlementCardReview
                if (review != null) Company.entries.forEach { company ->
                    val leadership = view.leadership[company]
                    val director = leadership?.director == view.viewerId
                    val chairman = leadership?.chairman == view.viewerId
                    if ((director || chairman) && company !in review.completedCompanies) {
                        Text("${company.displayName} REVIEW", color = FloorInk, fontWeight = FontWeight.Black)
                        review.revealedCards.filter { it.card.company == company }.forEach { card ->
                            val selected = reviewSelections[company] == card.cardId
                            OutlinedButton(onClick = { reviewSelections = reviewSelections + (company to if (selected) null else card.cardId) }) {
                                Text((if (selected) "✓ SELECTED • " else "CHOOSE REMOVAL • ") + card.card.movement)
                            }
                        }
                        Button(onClick = {
                            val choice = reviewSelections[company]
                            onCommand(GameCommand.ResolveCompanyCardReview(company = company, directorRemovalCardId = if (director) choice else null, chairmanRemovalCardId = if (chairman) choice else null))
                        }) { Text("SUBMIT ${company.displayName} REVIEW") }
                    }
                }
                if ((view.ownPortfolio.specialCards[SpecialCardType.SHARE_SUSPENDED] ?: 0) > 0 && view.bargainPeriod < view.configuredBargainPeriods) {
                    Text("SHARE SUSPENDED", color = FloorInk, fontWeight = FontWeight.Black)
                    Text("Playing this card is optional. You may skip it.", color = FloorMuted, fontSize = 11.sp)
                    Company.entries.filter { it !in view.shareSuspendedCompanies }.forEach { company ->
                        OutlinedButton(onClick = { onCommand(GameCommand.PlayShareSuspended(view.viewerId, company)) }) { Text("SUSPEND ${company.displayName} NEXT PERIOD") }
                    }
                }
                Text("The host coordinates shared settlement stages and period changes.", color = FloorMuted, fontSize = 10.sp)
            }
        }

        Panel("YOUR DEALT CARDS", "Private cards visible only on your device.") {
            if (view.ownDealtCards.isEmpty()) Text("No dealt cards are currently available.", color = FloorMuted)
            view.ownDealtCards.forEachIndexed { index, card ->
                Row(Modifier.fillMaxWidth().background(Color(0xFFF5F7FB), RoundedCornerShape(8.dp)).padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("CARD ${index + 1}", color = FloorMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    Text(card.displayLabel(), color = FloorInk, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Panel("YOUR TRANSACTION HISTORY", "Only your own transactions are shown.") {
            if (view.ownTransactionHistory.isEmpty()) Text("No transactions yet.", color = FloorMuted)
            view.ownTransactionHistory.asReversed().forEach { record ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${record.type} • ${record.company?.displayName ?: "Market"} ×${record.quantity}", color = FloorInk, fontSize = 10.sp)
                    Text("₹${record.cashDelta}", color = if (record.cashDelta >= 0) FloorGreen else FloorRed, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        message?.let { Text(it, Modifier.padding(horizontal = 14.dp), color = FloorRed, fontWeight = FontWeight.SemiBold) }
        TextButton(onClick = onLeave, modifier = Modifier.fillMaxWidth()) { Text("LEAVE ROOM", color = FloorNavy, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(12.dp))
    }

    selectedCompany?.let { company ->
        var companyMenuExpanded by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { selectedCompany = null },
            title = { Text("BUY / SELL SHARES", color = FloorInk, fontWeight = FontWeight.Black) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box {
                        OutlinedButton(
                            onClick = { companyMenuExpanded = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("STOCK  •  ${company.displayName}")
                        }
                        DropdownMenu(
                            expanded = companyMenuExpanded,
                            onDismissRequest = { companyMenuExpanded = false }
                        ) {
                            Company.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.displayName) },
                                    onClick = {
                                        selectedCompany = option
                                        companyMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    Text("MARKET PRICE  ₹${view.market.getValue(company).price}", color = FloorInk, fontWeight = FontWeight.Bold)
                    Text("YOUR HOLDING  ${view.ownPortfolio.holdings[company] ?: 0} shares", color = FloorMuted)
                    OutlinedTextField(quantity, { quantity = it.filter(Char::isDigit).take(3) }, label = { Text("Quantity") })
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { onCommand(GameCommand.Buy(company, quantity.toIntOrNull() ?: 0)); selectedCompany = null }) { Text("BUY") }
                    TextButton(onClick = { onCommand(GameCommand.Sell(company, quantity.toIntOrNull() ?: 0)); selectedCompany = null }) { Text("SELL") }
                }
            },
            dismissButton = { TextButton(onClick = { selectedCompany = null }) { Text("CANCEL") } }
        )
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier, tint: Color) {
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(tint).padding(9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, color = Color(0xFFD2DCE8), fontSize = 8.sp, fontWeight = FontWeight.Bold)
        Text(value, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black, maxLines = 1)
    }
}

@Composable
private fun Panel(title: String, subtitle: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp), shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(title, color = FloorInk, fontSize = 13.sp, fontWeight = FontWeight.Black)
            Text(subtitle, color = FloorMuted, fontSize = 11.sp)
            content()
        }
    }
}

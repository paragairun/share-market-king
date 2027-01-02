package sharemarketking.app.multiplayer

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sharemarketking.app.BoardFeltBrush
import sharemarketking.app.Gold
import sharemarketking.app.profile.PlayerProfile

private enum class MultiplayerPage { HOME, CREATE, JOIN, LOBBY_PREVIEW }

@Composable
fun MultiplayerEntryScreen(
    profile: PlayerProfile,
    onBack: () -> Unit
) {
    var page by remember { mutableStateOf(MultiplayerPage.HOME) }
    var roomCode by remember { mutableStateOf("") }
    var playerLimit by remember { mutableStateOf("6") }
    var bargainPeriods by remember { mutableStateOf("9") }
    val avatar = when (profile.avatarId) {
        "bull" -> "🐂"
        "tiger" -> "🐯"
        "eagle" -> "🦅"
        "lion" -> "🦁"
        "fox" -> "🦊"
        "rocket" -> "🚀"
        "diamond" -> "💎"
        else -> "👑"
    }

    Column(
        Modifier.fillMaxSize().background(BoardFeltBrush).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("SHARE MARKET KING", color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
        Text(
            when (page) {
                MultiplayerPage.HOME -> "MULTIPLAYER"
                MultiplayerPage.CREATE -> "CREATE GAME"
                MultiplayerPage.JOIN -> "JOIN GAME"
                MultiplayerPage.LOBBY_PREVIEW -> "WAITING LOBBY"
            },
            color = Color.White,
            fontSize = 27.sp,
            fontWeight = FontWeight.Black
        )

        when (page) {
            MultiplayerPage.HOME -> {
                Text("Your saved profile is ready. Secure account sign-in will identify you across devices when online rooms are enabled.", color = Color(0xFFD2DCE8))
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFBF3E1)),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("YOUR PLAYER", color = Color(0xFF657184), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(avatar, fontSize = 34.sp)
                            Column {
                                Text(profile.displayName, color = Color(0xFF1C2430), fontSize = 19.sp, fontWeight = FontWeight.Black)
                                Text("Profile ready", color = Color(0xFF657184), fontSize = 12.sp)
                            }
                        }
                    }
                }
                Button(onClick = { page = MultiplayerPage.CREATE }, modifier = Modifier.fillMaxWidth()) {
                    Text("CREATE GAME")
                }
                OutlinedButton(onClick = { page = MultiplayerPage.JOIN }, modifier = Modifier.fillMaxWidth()) {
                    Text("JOIN GAME")
                }
                BackendNotice()
            }
            MultiplayerPage.CREATE -> {
                Text("Choose the game settings. Players will join using one shared four-digit room code.", color = Color(0xFFD2DCE8))
                OutlinedTextField(
                    value = playerLimit,
                    onValueChange = { playerLimit = it.filter(Char::isDigit).take(2) },
                    label = { Text("Maximum players (2–10)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = bargainPeriods,
                    onValueChange = { bargainPeriods = it.filter(Char::isDigit).take(2) },
                    label = { Text("Bargain periods (3–15)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) {
                    Text("CREATE ROOM")
                }
                OutlinedButton(onClick = { page = MultiplayerPage.LOBBY_PREVIEW }, modifier = Modifier.fillMaxWidth()) {
                    Text("PREVIEW WAITING LOBBY")
                }
                BackendNotice()
            }
            MultiplayerPage.JOIN -> {
                Text("Enter the four-digit code shown on the host's screen. Your account profile will identify you automatically once secure sign-in is connected.", color = Color(0xFFD2DCE8))
                OutlinedTextField(
                    value = roomCode,
                    onValueChange = { roomCode = it.filter { ch -> ch in '0'..'9' }.take(4) },
                    label = { Text("Four-digit game code") },
                    placeholder = { Text("e.g. 0472") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) {
                    Text("JOIN ROOM")
                }
                BackendNotice()
            }
            MultiplayerPage.LOBBY_PREVIEW -> {
                Text("This is the planned lobby layout. It is a preview, not a live room.", color = Color(0xFFD2DCE8))
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFBF3E1)),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("ROOM CODE", color = Color(0xFF657184), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text("----", color = Color(0xFF1C2430), fontSize = 34.sp, fontWeight = FontWeight.Black, letterSpacing = 6.sp)
                        Text("The host shares this one code with everyone.", color = Color(0xFF657184), fontSize = 12.sp)
                        Text("Up to $playerLimit players • $bargainPeriods bargain periods", color = Color(0xFF657184), fontSize = 12.sp)
                        Spacer(Modifier.height(4.dp))
                        Text("PLAYERS", color = Color(0xFF657184), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(avatar, fontSize = 30.sp)
                            Column {
                                Text(profile.displayName, color = Color(0xFF1C2430), fontWeight = FontWeight.Bold)
                                Text("Host • your profile", color = Color(0xFF657184), fontSize = 12.sp)
                            }
                        }
                        Text("Other players appear here automatically as they join.", color = Color(0xFF657184), fontSize = 12.sp)
                    }
                }
                BackendNotice()
            }
        }

        TextButton(onClick = {
            when (page) {
                MultiplayerPage.HOME -> onBack()
                MultiplayerPage.CREATE, MultiplayerPage.JOIN -> page = MultiplayerPage.HOME
                MultiplayerPage.LOBBY_PREVIEW -> page = MultiplayerPage.CREATE
            }
        }) { Text("BACK") }
    }
}

@Composable
private fun BackendNotice() {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF28364A)),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("ONLINE ROOMS NOT CONNECTED YET", color = Gold, fontSize = 11.sp, fontWeight = FontWeight.Black)
            Text(
                "The profile and room-code experience is being prepared. Create and Join will activate when secure account sign-in and the room service are connected. No local-only or pretend room will be created.",
                color = Color(0xFFE1E7EF),
                fontSize = 12.sp
            )
        }
    }
}

package sharemarketking.app.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sharemarketking.app.BoardFeltBrush
import sharemarketking.app.Gold

private data class ProfileAvatar(val id: String, val art: String)

private val profileAvatars = listOf(
    ProfileAvatar("crown", "👑"),
    ProfileAvatar("bull", "🐂"),
    ProfileAvatar("tiger", "🐯"),
    ProfileAvatar("eagle", "🦅"),
    ProfileAvatar("lion", "🦁"),
    ProfileAvatar("fox", "🦊"),
    ProfileAvatar("rocket", "🚀"),
    ProfileAvatar("diamond", "💎")
)

@Composable
fun PlayerProfileScreen(
    profile: PlayerProfile,
    onSave: (PlayerProfile) -> Unit,
    onBack: () -> Unit
) {
    var displayName by remember(profile.playerId, profile.displayName) {
        mutableStateOf(profile.displayName)
    }
    var selectedAvatar by remember(profile.playerId, profile.avatarId) {
        mutableStateOf(profile.avatarId)
    }
    val selectedArt = profileAvatars.firstOrNull { it.id == selectedAvatar }?.art ?: "👑"

    Column(
        Modifier.fillMaxSize().background(BoardFeltBrush).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("PLAYER PROFILE", color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
        Text("Your identity at the Trading Floor", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Black)

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFFFBF3E1))
        ) {
            Column(
                Modifier.fillMaxWidth().padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    Modifier.size(88.dp).background(Color(0xFFFFE3A0), CircleShape)
                        .border(2.dp, Gold, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(selectedArt, fontSize = 42.sp)
                }
                Text(displayName.ifBlank { "Player" }, color = Color(0xFF1C2430), fontSize = 21.sp, fontWeight = FontWeight.Black)
                Text("PLAYER ID", color = Color(0xFF657184), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text(profile.playerId, color = Color(0xFF26344A), fontSize = 11.sp)
                Text("Device profile • account sign-in not connected", color = Color(0xFF8A5A12), fontSize = 10.sp)
            }
        }

        Text("DISPLAY NAME", color = Gold, fontWeight = FontWeight.Black, fontSize = 12.sp)
        OutlinedTextField(
            value = displayName,
            onValueChange = { displayName = it.take(LocalPlayerProfileRepository.MAX_DISPLAY_NAME_LENGTH) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Player name") }
        )

        Text("CHOOSE YOUR AVATAR", color = Gold, fontWeight = FontWeight.Black, fontSize = 12.sp)
        profileAvatars.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { avatar ->
                    val selected = avatar.id == selectedAvatar
                    Box(
                        Modifier.weight(1f).size(62.dp)
                            .background(if (selected) Color(0xFFFFE3A0) else Color.White.copy(alpha = 0.12f), RoundedCornerShape(13.dp))
                            .border(if (selected) 2.dp else 1.dp, if (selected) Gold else Color.White.copy(alpha = 0.25f), RoundedCornerShape(13.dp))
                            .clickable { selectedAvatar = avatar.id },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(avatar.art, fontSize = 28.sp)
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFBF3E1))) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ACCOUNT SIGN-IN", color = Color(0xFF1C2430), fontWeight = FontWeight.Black)
                Text(
                    "Google and email/password sign-in will be activated when the Supabase authentication service is connected. This local profile is not an authenticated account and cannot yet be used to verify players on other devices.",
                    color = Color(0xFF566174),
                    fontSize = 12.sp
                )
                OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) {
                    Text("Continue with Google • coming soon")
                }
                OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) {
                    Text("Continue with email • coming soon")
                }
            }
        }

        Button(
            onClick = {
                onSave(profile.copy(displayName = displayName.trim(), avatarId = selectedAvatar))
            },
            enabled = displayName.trim().isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) { Text("SAVE PROFILE") }
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("BACK") }
        Spacer(Modifier.height(10.dp))
    }
}

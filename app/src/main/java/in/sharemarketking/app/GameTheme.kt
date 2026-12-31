package sharemarketking.app

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Shared "feel" layer for Share Market King: colors, board textures, tactile
 * buttons, playing-card components, ticker tape, confetti and sound/haptic
 * feedback. Pure presentation — nothing here talks to GameEngine directly.
 */

// Palette
val BoardNavy = Color(0xFF0D1B33)
val BoardEmerald = Color(0xFF0B3B2E)
val BoardPlum = Color(0xFF2A1B45)
val Gold = Color(0xFFE8C14C)
val GoldDim = Color(0xFFB8963A)
val CardCream = Color(0xFFFBF3E1)
val CardInk = Color(0xFF1C2430)
val GainGreen = Color(0xFF17B978)
val LossRed = Color(0xFFE5484D)
val CurrencyBlue = Color(0xFF3E7BFA)
val SpecialPurple = Color(0xFF8E5BE0)

val BoardFeltBrush = Brush.verticalGradient(listOf(BoardNavy, BoardPlum, BoardEmerald))
val HeaderBrush = Brush.linearGradient(listOf(Color(0xFF14233F), Color(0xFF3B2360), Color(0xFF0B4A52)))
val GoldFoilBrush = Brush.horizontalGradient(listOf(GoldDim, Gold, GoldDim))

// Sound and haptics
object GameSounds {
    private val generator: ToneGenerator? by lazy {
        runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 75) }.getOrNull()
    }

    fun tap() = play(ToneGenerator.TONE_PROP_BEEP, 35)
    fun confirmTrade() = play(ToneGenerator.TONE_PROP_ACK, 130)
    fun rejected() = play(ToneGenerator.TONE_PROP_NACK, 160)
    fun cardFlip() = play(ToneGenerator.TONE_PROP_PROMPT, 60)
    fun fanfare() = play(ToneGenerator.TONE_CDMA_CONFIRM, 450)

    private fun play(tone: Int, durationMs: Int) {
        runCatching { generator?.startTone(tone, durationMs) }
    }
}

@Composable
fun hapticTap() {
    val haptics = LocalHapticFeedback.current
    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
}

@Composable
fun hapticConfirm() {
    val haptics = LocalHapticFeedback.current
    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
}

// Tactile primary button
@Composable
fun GameButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = Gold,
    contentColor: Color = CardInk,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) 0.96f else 1f, label = "buttonScale")
    val haptics = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .height(52.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (enabled) containerColor else containerColor.copy(alpha = 0.35f))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                GameSounds.tap()
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            color = if (enabled) contentColor else contentColor.copy(alpha = 0.6f),
            fontWeight = FontWeight.Black,
            fontSize = 15.sp,
            letterSpacing = 0.5.sp
        )
    }
}

@Composable
fun GameChip(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = CardCream,
    contentColor: Color = CardInk,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.90f else 1f, label = "chipScale")
    Box(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor)
            .clickable(interactionSource = interactionSource, indication = null) {
                GameSounds.tap()
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = contentColor, fontWeight = FontWeight.Black)
    }
}

@Composable
fun AnimatedRupeeText(
    value: Int,
    color: Color,
    fontSize: TextUnit = 20.sp,
    fontWeight: FontWeight = FontWeight.Black
) {
    val animated by animateIntAsState(targetValue = value, animationSpec = tween(600), label = "rupeeCount")
    Text("₹$animated", color = color, fontSize = fontSize, fontWeight = fontWeight, maxLines = 1)
}

@Composable
fun CrownBadge(modifier: Modifier = Modifier, size: TextUnit = 14.sp) {
    Text("\uD83D\uDC51", fontSize = size, modifier = modifier)
}

@Composable
fun FlipReveal(
    revealed: Boolean,
    modifier: Modifier = Modifier,
    back: @Composable () -> Unit,
    front: @Composable () -> Unit
) {
    val rotation = remember { Animatable(if (revealed) 180f else 0f) }
    LaunchedEffect(revealed) {
        rotation.animateTo(if (revealed) 180f else 0f, animationSpec = tween(420))
    }
    Box(
        modifier = modifier.graphicsLayer {
            rotationY = rotation.value
            cameraDistance = 16f * density
        }
    ) {
        if (rotation.value <= 90f) {
            back()
        } else {
            Box(Modifier.graphicsLayer { rotationY = 180f }) { front() }
        }
    }
}

@Composable
fun CardBack(modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Brush.linearGradient(listOf(BoardNavy, BoardPlum)))
            .padding(1.dp),
        contentAlignment = Alignment.Center
    ) {
        Text("♠ SMK ♣", color = Gold.copy(alpha = 0.7f), fontSize = 10.sp, fontWeight = FontWeight.Black)
    }
}

@Composable
fun InformationCardFace(
    topLabel: String,
    mainText: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(CardCream)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(topLabel, color = CardInk.copy(alpha = 0.65f), fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Text(mainText, color = accent, fontSize = 16.sp, fontWeight = FontWeight.Black, maxLines = 2)
    }
}

@Composable
fun TickerTape(items: List<String>, modifier: Modifier = Modifier, accent: Color = Gold) {
    if (items.isEmpty()) return
    val listState = rememberLazyListState()
    LaunchedEffect(items) {
        while (true) {
            delay(28)
            listState.scrollBy(1.4f)
        }
    }
    LazyRow(state = listState, modifier = modifier, userScrollEnabled = false) {
        items(count = Int.MAX_VALUE) { index ->
            Row {
                Text(
                    items[index % items.size],
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Spacer(Modifier.width(22.dp))
                Text("•", color = accent.copy(alpha = 0.4f), fontSize = 11.sp)
                Spacer(Modifier.width(22.dp))
            }
        }
    }
}

private class ConfettiParticle(seed: Int) {
    private val random = kotlin.random.Random(seed * 7919 + 13)
    val xFraction = random.nextFloat()
    val phase = random.nextFloat()
    val colorIndex = random.nextInt(4)
    val radiusDp = 3f + random.nextFloat() * 4f
}

@Composable
fun ConfettiOverlay(modifier: Modifier = Modifier) {
    val colors = listOf(Gold, GainGreen, CurrencyBlue, SpecialPurple)
    val infinite = rememberInfiniteTransition(label = "confetti")
    val progress by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3200, easing = LinearEasing)),
        label = "confettiProgress"
    )
    val particles = remember { List(50) { index -> ConfettiParticle(index) } }
    Canvas(modifier) {
        particles.forEach { p ->
            val y = ((progress + p.phase) % 1f) * size.height
            val sway = kotlin.math.sin(((progress + p.phase) % 1f) * 2 * Math.PI).toFloat() * 16.dp.toPx()
            val x = (p.xFraction * size.width + sway).coerceIn(0f, size.width)
            drawCircle(
                color = colors[p.colorIndex % colors.size],
                radius = p.radiusDp.dp.toPx(),
                center = Offset(x, y),
                alpha = 0.9f
            )
        }
    }
}

private val AvatarPalette = listOf(
    Color(0xFFE8C14C), Color(0xFF3E7BFA), Color(0xFF17B978),
    Color(0xFFE5484D), Color(0xFF8E5BE0), Color(0xFFEB7A3E),
    Color(0xFF2FAFC9), Color(0xFFC2558B), Color(0xFF6FBF3C), Color(0xFF9A6B3F)
)

fun avatarColorFor(index: Int): Color = AvatarPalette[index % AvatarPalette.size]

@Composable
fun PlayerAvatar(name: String, index: Int, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 34.dp) {
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(avatarColorFor(index)),
        contentAlignment = Alignment.Center
    ) {
        Text(initial, color = Color.White, fontWeight = FontWeight.Black, fontSize = (size.value * 0.42f).sp)
    }
}

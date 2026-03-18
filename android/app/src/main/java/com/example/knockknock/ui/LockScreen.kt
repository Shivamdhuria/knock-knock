package com.example.knockknock.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.knockknock.ui.theme.DeepPurple
import com.example.knockknock.ui.theme.Gold
import com.example.knockknock.ui.theme.LightPurple
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.random.Random

enum class LockScreenState {
    LISTENING,
    SUCCESS,
    FAILURE,
    LOCKOUT,
    TOO_FEW_KNOCKS
}

@Composable
fun LockScreen(
    state: LockScreenState,
    isListening: Boolean,
    failureAttempts: Int,
    lockoutRemainingSeconds: Int,
    knockCount: Int,
    onToggleListening: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(DeepPurple, Color.Black)
                )
            )
            .pointerInput(Unit) {
                detectTapGestures(onLongPress = { onLongPress() })
            },
        contentAlignment = Alignment.Center
    ) {
        // Ripple effect on knock
        if (state == LockScreenState.LISTENING && knockCount > 0) {
            RippleEffect(knockCount)
        }

        when (state) {
            LockScreenState.LISTENING -> ListeningContent(isListening)
            LockScreenState.SUCCESS -> SuccessContent()
            LockScreenState.FAILURE -> FailureContent(failureAttempts)
            LockScreenState.LOCKOUT -> LockoutContent(lockoutRemainingSeconds)
            LockScreenState.TOO_FEW_KNOCKS -> TooFewKnocksContent()
        }

        // Start/Stop button at the bottom
        ListenButton(
            isListening = isListening,
            onClick = onToggleListening,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 64.dp)
        )
    }
}

@Composable
private fun ListenButton(isListening: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.material3.Button(
        onClick = onClick,
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
            containerColor = if (isListening) Color(0xFF8B0000) else Gold
        ),
        modifier = modifier
    ) {
        Text(
            text = if (isListening) "Stop Listening" else "Start Listening",
            color = if (isListening) Color.White else Color.Black,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp
        )
    }
}

@Composable
private fun ListeningContent(isListening: Boolean) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    Text(
        text = if (isListening) "knock knock\u2026" else "tap Start to listen",
        color = if (isListening) LightPurple else LightPurple.copy(alpha = 0.4f),
        fontSize = 28.sp,
        fontStyle = FontStyle.Italic,
        modifier = Modifier.alpha(if (isListening) alpha else 1f)
    )
}

@Composable
private fun RippleEffect(knockCount: Int) {
    var trigger by remember { mutableIntStateOf(0) }
    LaunchedEffect(knockCount) { trigger = knockCount }

    val scale = remember { Animatable(0f) }
    val rippleAlpha = remember { Animatable(0.6f) }

    LaunchedEffect(trigger) {
        scale.snapTo(0f)
        rippleAlpha.snapTo(0.6f)
        scale.animateTo(3f, animationSpec = tween(600))
        rippleAlpha.animateTo(0f, animationSpec = tween(600))
    }

    Canvas(
        modifier = Modifier
            .size(200.dp)
            .scale(scale.value)
            .alpha(rippleAlpha.value)
    ) {
        drawCircle(
            color = Gold,
            radius = size.minDimension / 2
        )
    }
}

@Composable
private fun SuccessContent() {
    val scale by animateFloatAsState(
        targetValue = 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "successScale"
    )

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // Door open emoji as placeholder for animation
        Text(
            text = "\uD83D\uDEAA",
            fontSize = 80.sp,
            modifier = Modifier.scale(scale)
        )
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = "Welcome back, boss",
            color = Gold,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
        )
    }

    // Confetti
    ConfettiOverlay()
}

@Composable
private fun ConfettiOverlay() {
    val particles = remember {
        List(40) {
            ConfettiParticle(
                x = Random.nextFloat(),
                speed = 1f + Random.nextFloat() * 2f,
                color = listOf(Gold, LightPurple, Color.White, Color(0xFFFF6B6B)).random(),
                size = 4f + Random.nextFloat() * 8f
            )
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "confetti")
    val progress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "confettiProgress"
    )

    Canvas(modifier = Modifier.fillMaxSize()) {
        particles.forEach { p ->
            val y = ((progress * p.speed) % 1f) * size.height
            val x = p.x * size.width
            drawCircle(
                color = p.color,
                radius = p.size,
                center = Offset(x, y)
            )
        }
    }
}

private data class ConfettiParticle(
    val x: Float,
    val speed: Float,
    val color: Color,
    val size: Float
)

@Composable
private fun FailureContent(attempts: Int) {
    val sassyMessages = remember {
        listOf(
            "Nice try, stranger.",
            "That ain't it, chief.",
            "Nope. Not even close.",
            "Who taught you to knock?",
            "The door stays shut.",
            "I don't know her.",
            "Wrong. So wrong.",
            "Maybe try the doorbell?"
        )
    }

    val message = remember(attempts) {
        sassyMessages[attempts % sassyMessages.size]
    }

    val shakeOffset = remember { Animatable(0f) }
    LaunchedEffect(attempts) {
        repeat(4) {
            shakeOffset.animateTo(12f, tween(40))
            shakeOffset.animateTo(-12f, tween(40))
        }
        shakeOffset.animateTo(0f, tween(40))
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
    ) {
        Text(
            text = message,
            color = MaterialTheme.colorScheme.error,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "$attempts of 5",
            color = LightPurple.copy(alpha = 0.6f),
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun LockoutContent(remainingSeconds: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = "WHO ARE YOU??",
            color = MaterialTheme.colorScheme.error,
            fontSize = 36.sp,
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = "${remainingSeconds}s",
            color = LightPurple.copy(alpha = 0.5f),
            fontSize = 48.sp,
            fontWeight = FontWeight.Light,
        )
    }
}

@Composable
private fun TooFewKnocksContent() {
    val alpha by animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(500),
        label = "tooFewAlpha"
    )

    Text(
        text = "try again\u2026",
        color = LightPurple.copy(alpha = 0.5f),
        fontSize = 18.sp,
        fontStyle = FontStyle.Italic,
        modifier = Modifier.alpha(alpha)
    )
}

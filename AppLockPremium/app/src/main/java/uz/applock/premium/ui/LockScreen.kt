package uz.applock.premium.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.hypot
import kotlinx.coroutines.delay
import uz.applock.premium.domain.SecretPolicy
import uz.applock.premium.domain.SecretType

private data class Palette(
    val page: Color, val card: Color, val cell: Color, val ink: Color, val mute: Color, val line: Color, val glow: Color,
)

@Composable
private fun palette(phase: Phase): Palette {
    val dark = isSystemInDarkTheme()
    val base = if (dark) {
        Palette(Color(0xFF000000), Color(0xFF0D0E11), Color(0xFF16181D), Color.White, Color(0xFFA7ADBA), Color(0xFF5B6375), Color(0xFF8B96AD))
    } else {
        Palette(Color(0xFFCDD9EA), Color(0xFFEEF1F4), Color.White, Color(0xFF15171C), Color(0xFF565B66), Color(0xFF4B5262), Color(0xFF8B96AD))
    }
    return when (phase) {
        Phase.ERROR -> base.copy(
            page = if (dark) Color(0xFF6E0A1F) else Color(0xFFF7C9D3),
            card = if (dark) Color(0xFF24060D) else Color(0xFFFFF0F3),
            line = if (dark) Color(0xFFFF5C80) else Color(0xFFC01843),
            glow = Color(0xFFFF2D60),
        )
        Phase.SUCCESS -> base.copy(
            page = if (dark) Color(0xFF0B5C2A) else Color(0xFFC3EBD0),
            card = if (dark) Color(0xFF06200F) else Color(0xFFEEFBF2),
            line = if (dark) Color(0xFF3DDC74) else Color(0xFF20A352),
            glow = Color(0xFF3DFF85),
        )
        else -> base
    }
}

/** The one authentication screen: used for setup, for the app itself and for locked apps. */
@Composable
fun LockScreen(
    state: LockUiState,
    onInput: (String) -> Unit,
    onSubmit: () -> Unit,
    onMethod: (SecretType) -> Unit,
    onReset: () -> Unit,
    onBiometric: (() -> Unit)?,
    onUnlocked: () -> Unit,
) {
    val target = palette(state.phase)
    val page by animateColorAsState(target.page, tween(500), label = "page")
    val card by animateColorAsState(target.card, tween(500), label = "card")
    val colors = target.copy(page = page, card = card)

    // Runs only after the ViewModel has verified the secret; the delay lets the door open.
    LaunchedEffect(state.phase) {
        if (state.phase == Phase.SUCCESS) {
            delay(2600)
            onUnlocked()
        }
    }
    val shake = remember { Animatable(0f) }
    LaunchedEffect(state.phase) {
        if (state.phase == Phase.ERROR) {
            listOf(-10f, 10f, -10f, 10f, 0f).forEach { shake.animateTo(it, tween(90)) }
        }
    }

    Box(
        Modifier.fillMaxSize().background(colors.page).safeDrawingPadding().imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .then(if (state.method == SecretType.PATTERN) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(12.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .background(colors.card, RoundedCornerShape(34.dp))
                .border(1.dp, colors.ink.copy(alpha = .12f), RoundedCornerShape(34.dp))
                .padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Seyf Login", color = colors.mute, fontSize = 13.sp, letterSpacing = 2.sp)
            Text(
                state.title,
                color = if (state.phase == Phase.ERROR) colors.line else colors.ink,
                fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            )
            Text(
                state.message,
                color = if (state.phase == Phase.ERROR) colors.line else colors.mute,
                textAlign = TextAlign.Center,
            )

            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp)
                    .graphicsLayer { translationX = shake.value * density }
                    .corners(colors.line)
                    .padding(12.dp)
            ) {
                when (state.method) {
                    SecretType.PIN -> PinCells(state, colors, onInput)
                    SecretType.PASSWORD -> PasswordField(state.input, colors, onInput, onSubmit)
                    SecretType.PATTERN -> PatternPad(colors.line, colors.glow) { onInput(it); onSubmit() }
                }
                if (state.phase == Phase.BUSY) ScanLine(colors.glow, Modifier.matchParentSize())
            }

            if (state.method != SecretType.PATTERN) {
                VaultDoor(
                    turn = state.turn, glow = colors.glow, open = state.phase == Phase.SUCCESS,
                    modifier = Modifier.weight(1f, fill = false),
                ) { GrantedPanel() }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                OutlinedButton(onClick = onReset) { Text("Qaytadan", color = colors.ink) }
                if (onBiometric != null) {
                    OutlinedButton(onClick = onBiometric) { Text("Biometriya", color = colors.ink) }
                }
            }
            if (!state.setup && state.methods.size > 1) {
                Row {
                    state.methods.filter { it != state.method }.forEach { method ->
                        TextButton(onClick = { onMethod(method) }) {
                            Text(
                                when (method) {
                                    SecretType.PIN -> "PIN"
                                    SecretType.PASSWORD -> "Parol"
                                    SecretType.PATTERN -> "Grafik kalit"
                                },
                                color = colors.line,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The four corner brackets around the code. */
private fun Modifier.corners(color: Color) = drawBehind {
    val arm = 20.dp.toPx()
    val w = 3.dp.toPx()
    listOf(
        Offset(0f, 0f) to (1f to 1f), Offset(size.width, 0f) to (-1f to 1f),
        Offset(0f, size.height) to (1f to -1f), Offset(size.width, size.height) to (-1f to -1f),
    ).forEach { (p, d) ->
        drawLine(color, p, Offset(p.x + arm * d.first, p.y), w)
        drawLine(color, p, Offset(p.x, p.y + arm * d.second), w)
    }
}

@Composable
private fun PinCells(state: LockUiState, colors: Palette, onInput: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(state.phase) {
        // Hide the keyboard while checking so the turning door is visible.
        if (state.phase == Phase.BUSY || state.phase == Phase.SUCCESS) focusManager.clearFocus()
    }
    BasicTextField(
        value = state.input,
        onValueChange = onInput,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
        decorationBox = {
            Row(
                Modifier.fillMaxWidth().clickable { focus.requestFocus() },
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                repeat(SecretPolicy.PIN_LENGTH) { i ->
                    val shape = RoundedCornerShape(10.dp)
                    Box(
                        Modifier
                            .weight(1f)
                            .height(54.dp)
                            .background(colors.cell, shape)
                            .border(if (i == state.input.length) 3.dp else 1.5.dp, colors.line, shape),
                        contentAlignment = Alignment.Center,
                    ) {
                        // Masked, so nobody can read the real PIN over your shoulder.
                        if (i < state.input.length) Text("●", color = colors.ink, fontSize = 18.sp)
                    }
                }
            }
        },
    )
}

@Composable
private fun PasswordField(value: String, colors: Palette, onInput: (String) -> Unit, onSubmit: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        BasicTextField(
            value = value,
            onValueChange = onInput,
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            textStyle = androidx.compose.ui.text.TextStyle(color = colors.ink, fontSize = 22.sp),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.line),
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.cell, shape)
                .border(1.5.dp, colors.line, shape)
                .padding(14.dp),
        )
        TextButton(onClick = onSubmit) { Text("Kirish", color = colors.line) }
    }
}

@Composable
fun PatternPad(line: Color, glow: Color, onDone: (String) -> Unit) {
    var dots by remember { mutableStateOf(listOf<Int>()) }
    var finger by remember { mutableStateOf<Offset?>(null) }
    val done by rememberUpdatedState(onDone)
    Canvas(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .pointerInput(Unit) {
                awaitEachGesture {
                    fun visit(p: Offset) {
                        val cell = size.width / 3f
                        for (i in 0..8) {
                            val c = Offset((i % 3 + .5f) * cell, (i / 3 + .5f) * cell)
                            if (i !in dots && hypot(p.x - c.x, p.y - c.y) < cell * .3f) dots = dots + i
                        }
                        finger = p
                    }
                    val down = awaitFirstDown()
                    dots = emptyList()
                    visit(down.position)
                    down.consume()
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        visit(change.position)
                        change.consume() // keeps the page from scrolling while drawing
                    }
                    if (dots.isNotEmpty()) done(dots.joinToString("-"))
                    dots = emptyList()
                    finger = null
                }
            }
    ) {
        val cell = size.width / 3f
        fun at(i: Int) = Offset((i % 3 + .5f) * cell, (i / 3 + .5f) * cell)
        dots.zipWithNext().forEach { (a, b) -> drawLine(glow, at(a), at(b), 5.dp.toPx()) }
        val last = dots.lastOrNull()
        val end = finger
        if (last != null && end != null) drawLine(glow.copy(alpha = .5f), at(last), end, 5.dp.toPx())
        for (i in 0..8) drawCircle(if (i in dots) glow else line, if (i in dots) 14.dp.toPx() else 9.dp.toPx(), at(i))
    }
}

@Composable
private fun ScanLine(glow: Color, modifier: Modifier) {
    val y by rememberInfiniteTransition(label = "scan").animateFloat(
        -34f, 34f, infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse), label = "y"
    )
    Canvas(modifier) {
        val at = size.height / 2 + y.dp.toPx()
        drawLine(glow.copy(alpha = .25f), Offset(0f, at), Offset(size.width, at), 14.dp.toPx())
        drawLine(glow, Offset(0f, at), Offset(size.width, at), 3.dp.toPx())
    }
}

@Composable
private fun BoxScope.GrantedPanel() {
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .align(Alignment.Center)
            .fillMaxWidth(.84f)
            .background(Color(0xFF0C2213), shape)
            .border(1.5.dp, Color(0xFF2F8A4D), shape)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Kirish ruxsat etildi", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text("Himoyalangan panel", color = Color(0xFFB8D8C2))
    }
}

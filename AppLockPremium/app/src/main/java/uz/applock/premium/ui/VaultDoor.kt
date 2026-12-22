package uz.applock.premium.ui

import android.graphics.Paint
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb

/**
 * The safe door from seyf-login.html, drawn in the same 400 x 400 coordinates.
 * When opened it splits down the middle; [behind] is revealed.
 */
@Composable
fun VaultDoor(turn: Float, glow: Color, open: Boolean, modifier: Modifier = Modifier, behind: @Composable BoxScope.() -> Unit) {
    val angle by animateFloatAsState(turn, tween(1800, easing = CubicBezierEasing(.65f, 0f, .25f, 1f)), label = "turn")
    val split by animateFloatAsState(
        if (open) 1f else 0f, tween(1300, delayMillis = 500, easing = CubicBezierEasing(.7f, 0f, .2f, 1f)), label = "split"
    )
    Box(modifier.aspectRatio(1f)) {
        if (open) behind()
        listOf(-1f, 1f).forEach { side ->
            Canvas(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = side * split * size.width * .52f
                        alpha = 1f - ((split - .75f) * 4f).coerceIn(0f, 1f)
                    }
                    .drawWithContent {
                        clipRect(
                            left = if (side < 0) -size.width * .1f else size.width / 2,
                            top = -size.height * .1f,
                            right = if (side < 0) size.width / 2 else size.width * 1.1f,
                            bottom = size.height * 1.1f,
                        ) { this@drawWithContent.drawContent() }
                    }
            ) {
                scale(size.width / 400f, pivot = Offset.Zero) { door(angle, glow) }
            }
        }
    }
}

private val center = Offset(200f, 200f)

private fun DrawScope.ring(count: Int, offset: Float = 0f, draw: DrawScope.(Int) -> Unit) =
    repeat(count) { i -> rotate(i * 360f / count + offset, center) { draw(i) } }

private fun DrawScope.disc(radius: Float, color: Color) = drawCircle(color, radius, center)

private fun DrawScope.disc(radius: Float, brush: Brush) = drawCircle(brush, radius, center)

private fun DrawScope.outline(radius: Float, color: Color, width: Float) =
    drawCircle(color, radius, center, style = Stroke(width))

private fun DrawScope.neonRing(radius: Float, glow: Color) {
    outline(radius, glow.copy(alpha = .25f), 9f)
    outline(radius, glow, 3f)
}

private fun DrawScope.door(turn: Float, glow: Color) {
    val metal = Brush.verticalGradient(listOf(Color(0xFF6A6F79), Color(0xFF33363D), Color(0xFF17191E)), 0f, 400f)
    fun rod(left: Float, width: Float) = Brush.horizontalGradient(
        listOf(Color(0xFF555961), Color(0xFFE8EAEE), Color(0xFF676B73)), left, left + width
    )

    ring(8) {
        drawRoundRect(Color(0xFF2B2E35), Offset(176f, 2f), Size(48f, 30f), CornerRadius(6f))
        drawCircle(Color(0xFF999999), 3f, Offset(187f, 12f))
        drawCircle(Color(0xFF999999), 3f, Offset(213f, 12f))
    }
    disc(184f, metal)
    outline(184f, Color(0xFF0E0F12), 3f)
    ring(20, 9f) { drawCircle(Color(0xFFA5A9B2), 3f, Offset(200f, 26f)) }
    disc(166f, Color(0xFF1B1D22))
    neonRing(161f, glow)
    disc(150f, metal)
    ring(6) {
        listOf(19f to glow.copy(alpha = .22f), 9f to glow).forEach { (width, color) ->
            drawArc(
                color, startAngle = -115.3f, sweepAngle = 50.6f, useCenter = false,
                topLeft = Offset(62f, 62f), size = Size(276f, 276f), style = Stroke(width, cap = StrokeCap.Round),
            )
        }
    }
    ring(8, 22.5f) { drawRoundRect(rod(192f, 16f), Offset(192f, 24f), Size(16f, 30f), CornerRadius(3f)) }

    // number dial turns against the handle
    rotate(-turn * 1.4f, center) {
        disc(127f, Color(0xFF23252B))
        outline(127f, Color(0xFF80858F), 2f)
        ring(60) { drawLine(Color(0xFF777C86), Offset(200f, 76f), Offset(200f, 82f), 1f) }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.White.toArgb()
            textSize = 14f
            textAlign = Paint.Align.CENTER
        }
        ring(10) { drawContext.canvas.nativeCanvas.drawText("$it", 200f, 99f, text) }
    }
    disc(96f, Color(0xFF3A3D44))
    outline(96f, Color(0xFF15161A), 4f)

    rotate(turn, center) {
        ring(6, 30f) {
            drawRect(rod(193f, 14f), Offset(193f, 128f), Size(14f, 50f))
            drawCircle(
                Brush.radialGradient(
                    listOf(Color.White, Color(0xFFA9ADB5), Color(0xFF3D4047)), center = Offset(196f, 123f), radius = 20f
                ),
                13f, Offset(200f, 127f),
            )
        }
        disc(44f, metal)
        outline(44f, Color(0xFF111111), 3f)
        ring(8) { drawCircle(Color(0xFFBBBBBB), 2.5f, Offset(200f, 163f)) }
    }
    disc(29f, Color(0xFF15171B))
    neonRing(29f, glow)
    drawRoundRect(glow, Offset(188f, 197f), Size(24f, 18f), CornerRadius(3f), style = Stroke(4f))
    val shackle = Path().apply {
        moveTo(192f, 197f)
        lineTo(192f, 190f)
        arcTo(androidx.compose.ui.geometry.Rect(192f, 182f, 208f, 198f), 180f, 180f, false)
        lineTo(208f, 197f)
    }
    drawPath(shackle, glow, style = Stroke(4f))
}

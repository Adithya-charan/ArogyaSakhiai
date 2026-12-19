package com.hc05.companion.ui.sakhi

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal enum class Mood { NEUTRAL, HAPPY, CONCERNED }

/** Sakhi, drawn in code: she blinks, talks, and looks happy or worried. Still when motion is reduced. */
@Composable
internal fun SakhiFace(mood: Mood, talking: Boolean, size: Dp = 150.dp) {
    val blink = rememberLoop(3600)
    val mouth = rememberLoop(260, reverse = true)
    val skin = Color(0xFFC68863)
    val hair = Color(0xFF2A1B17)
    val saree = Color(0xFF0F6E56)
    val amber = Color(0xFFE0A030)
    val red = Color(0xFFB42318)
    val ink = Color(0xFF2A1B17)

    Canvas(Modifier.size(size)) {
        val unit = this.size.width / 100f
        val u = unit
        fun at(x: Float, y: Float) = Offset(x * u, y * u)

        // Hair bun, then shoulders in a green saree with an amber border.
        drawCircle(hair, radius = 13f * u, center = at(75f, 22f))
        drawRoundRect(saree, topLeft = at(14f, 74f), size = Size(72f * u, 40f * u), cornerRadius = CornerRadius(24f * u))
        val border = Path().apply {
            moveTo(24f * u, 80f * u)
            lineTo(66f * u, 100f * u)
        }
        drawPath(border, amber, style = Stroke(width = 5f * u, cap = StrokeCap.Round))
        drawRoundRect(skin, topLeft = at(42f, 62f), size = Size(16f * u, 18f * u), cornerRadius = CornerRadius(6f * u))

        // Hair behind the face, face, then the hairline with a centre parting.
        drawCircle(hair, radius = 31f * u, center = at(50f, 40f))
        drawOval(skin, topLeft = at(25f, 18f), size = Size(50f * u, 54f * u))
        val fringe = Path().apply {
            moveTo(24f * u, 40f * u)
            quadraticTo(28f * u, 15f * u, 50f * u, 18f * u)
            quadraticTo(72f * u, 15f * u, 76f * u, 40f * u)
            quadraticTo(66f * u, 23f * u, 50f * u, 24f * u)
            quadraticTo(34f * u, 23f * u, 24f * u, 40f * u)
            close()
        }
        drawPath(fringe, hair)
        drawCircle(amber, radius = 2.6f * u, center = at(25f, 52f))
        drawCircle(amber, radius = 2.6f * u, center = at(75f, 52f))
        drawCircle(red, radius = 2.2f * u, center = at(50f, 31f))

        // Eyes (shut for a moment now and then) and eyebrows.
        val shut = blink.value > 0.95f
        listOf(39f, 61f).forEach { x ->
            if (shut) {
                drawLine(ink, at(x - 4f, 44f), at(x + 4f, 44f), strokeWidth = 1.8f * u, cap = StrokeCap.Round)
            } else {
                drawOval(ink, topLeft = at(x - 3f, 41f), size = Size(6f * u, 7f * u))
            }
        }
        val inner = if (mood == Mood.CONCERNED) -3f else 0f
        drawLine(ink, at(34f, 37f), at(44f, 36f + inner), strokeWidth = 1.6f * u, cap = StrokeCap.Round)
        drawLine(ink, at(56f, 36f + inner), at(66f, 37f), strokeWidth = 1.6f * u, cap = StrokeCap.Round)

        // Mouth
        if (talking && mouth.value > 0.35f) {
            drawOval(Color(0xFF6E2A20), topLeft = at(44f, 55f), size = Size(12f * u, (3f + 6f * mouth.value) * u))
        } else {
            val path = Path().apply {
                when (mood) {
                    Mood.HAPPY -> {
                        moveTo(39f * u, 55f * u)
                        quadraticTo(50f * u, 68f * u, 61f * u, 55f * u)
                    }
                    Mood.CONCERNED -> {
                        moveTo(43f * u, 62f * u)
                        quadraticTo(50f * u, 55f * u, 57f * u, 62f * u)
                    }
                    Mood.NEUTRAL -> {
                        moveTo(42f * u, 57f * u)
                        quadraticTo(50f * u, 63f * u, 58f * u, 57f * u)
                    }
                }
            }
            drawPath(path, Color(0xFF6E2A20), style = Stroke(width = 2.4f * u, cap = StrokeCap.Round))
        }
    }
}

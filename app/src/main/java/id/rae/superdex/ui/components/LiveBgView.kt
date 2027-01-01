package id.rae.superdex.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun LiveBgView(
    ecoMode: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (ecoMode) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF0A1628), Color(0xFF0F2547), Color(0xFF091322))
                    )
                )
        )
        return
    }

    val infiniteTransition = rememberInfiniteTransition(label = "win11_bloom")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 14000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )

    Canvas(modifier = modifier.fillMaxSize().background(Color(0xFF060E1F))) {
        val w = size.width
        val h = size.height

        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF07132B), Color(0xFF0C224A), Color(0xFF060D1E))
            )
        )

        val c1 = Offset(w * (0.5f + 0.14f * cos(phase)), h * (0.48f + 0.08f * sin(phase)))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF0078D4).copy(alpha = 0.55f), Color.Transparent),
                center = c1,
                radius = maxOf(w, h) * 0.55f
            ),
            radius = maxOf(w, h) * 0.55f,
            center = c1
        )

        val c2 = Offset(w * (0.42f + 0.16f * sin(phase + 1.4f)), h * (0.55f + 0.10f * cos(phase + 1.4f)))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF00E5FF).copy(alpha = 0.28f), Color.Transparent),
                center = c2,
                radius = maxOf(w, h) * 0.45f
            ),
            radius = maxOf(w, h) * 0.45f,
            center = c2
        )

        val c3 = Offset(w * (0.60f + 0.12f * cos(phase + 2.8f)), h * (0.42f + 0.09f * sin(phase + 2.8f)))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF5B21B6).copy(alpha = 0.30f), Color.Transparent),
                center = c3,
                radius = maxOf(w, h) * 0.48f
            ),
            radius = maxOf(w, h) * 0.48f,
            center = c3
        )
    }
}

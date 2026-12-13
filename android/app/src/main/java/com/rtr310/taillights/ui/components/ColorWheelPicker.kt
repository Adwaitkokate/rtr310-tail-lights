package com.rtr310.taillights.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rtr310.taillights.ui.theme.AppColors
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

@Composable
fun EffectPreviewStrip(
    pixels: List<Color>,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(Color(0xFF0A0B0D))
    ) {
        if (pixels.isEmpty()) return@Canvas
        val stepW = size.width / pixels.size
        pixels.forEachIndexed { idx, col ->
            drawRect(
                color = col,
                topLeft = Offset(idx * stepW, 0f),
                size = androidx.compose.ui.geometry.Size(stepW + 0.6f, size.height)
            )
        }
    }
}

@Composable
fun HsvColorWheel(
    currentColor: Int,
    onColorChanged: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var hue by remember { mutableFloatStateOf(0f) }
    var sat by remember { mutableFloatStateOf(1f) }
    var value by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(currentColor) {
        val hsvArr = FloatArray(3)
        android.graphics.Color.colorToHSV(currentColor, hsvArr)
        // Preserve hue when value=0 or sat=0 so reticle doesn't jump to 0
        if (hsvArr[1] > 0.02f && hsvArr[2] > 0.02f) hue = hsvArr[0]
        if (hsvArr[2] > 0.02f) sat = hsvArr[1]
        value = hsvArr[2]
    }

    val latestOnChange by rememberUpdatedState(onColorChanged)

    fun updateFromPoint(x: Float, y: Float, w: Float, h: Float) {
        val cx = w / 2f
        val cy = h / 2f
        val r = minOf(cx, cy)
        val dx = x - cx
        val dy = y - cy
        val dist = hypot(dx, dy).coerceAtMost(r)
        var deg = atan2(dy, dx) * 180f / PI.toFloat()
        if (deg < 0f) deg += 360f
        hue = deg
        sat = (dist / r).coerceIn(0f, 1f)
        val emitted = android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value.coerceAtLeast(0.15f)))
        latestOnChange(emitted)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(200.dp)
                .pointerInput(Unit) {
                    detectTapGestures { pos ->
                        updateFromPoint(pos.x, pos.y, size.width.toFloat(), size.height.toFloat())
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        updateFromPoint(change.position.x, change.position.y, size.width.toFloat(), size.height.toFloat())
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                val center = Offset(size.width / 2f, size.height / 2f)
                val sweep = Brush.sweepGradient(
                    colors = listOf(
                        Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red
                    ),
                    center = center
                )
                drawCircle(brush = sweep, radius = r, center = center)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White, Color.Transparent),
                        center = center,
                        radius = r
                    ),
                    radius = r,
                    center = center
                )
                if (value < 1f) {
                    drawCircle(
                        color = Color.Black.copy(alpha = (1f - value).coerceIn(0f, 0.9f)),
                        radius = r,
                        center = center
                    )
                }

                val rad = Math.toRadians(hue.toDouble())
                val px = center.x + cos(rad).toFloat() * sat * r
                val py = center.y + sin(rad).toFloat() * sat * r
                drawCircle(Color.Black.copy(alpha = 0.65f), radius = 12f, center = Offset(px, py))
                drawCircle(Color(currentColor), radius = 9f, center = Offset(px, py))
                drawCircle(Color.White, radius = 10.5f, center = Offset(px, py), style = Stroke(2.5f))
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Level", color = AppColors.TextSecondary, fontSize = 12.sp)
            Slider(
                value = value,
                onValueChange = { v ->
                    value = v
                    latestOnChange(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, v)))
                },
                colors = SliderDefaults.colors(
                    thumbColor = Color(currentColor),
                    activeTrackColor = Color(currentColor)
                ),
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(currentColor))
                    .border(1.dp, Color.White, CircleShape)
            )
        }
    }
}

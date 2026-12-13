package com.rtr310.taillights.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rtr310.taillights.R
import com.rtr310.taillights.engine.SimulatedTailFrame
import com.rtr310.taillights.model.LEDS_PER_SIDE
import com.rtr310.taillights.ui.theme.AppColors
import com.rtr310.taillights.ui.theme.AppFonts

@Composable
fun Rtr310TailVisualizer(
    frame: SimulatedTailFrame,
    masterPowerOn: Boolean,
    testOverrideMask: Int,
    onToggleTest: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val auraColor by animateColorAsState(
        targetValue = when {
            frame.brakeActive -> AppColors.RacingRed
            frame.hazardActive || frame.leftActive || frame.rightActive -> AppColors.MotoAmber
            masterPowerOn -> AppColors.PrimaryAccent
            else -> AppColors.CardBorder
        },
        animationSpec = tween(260),
        label = "tailBayAura"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Minimal status row above open hero tail stage
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (masterPowerOn) AppColors.Emerald else AppColors.TextSecondary)
                )
                Text(
                    text = if (masterPowerOn) "17L / 17R strips active" else "Strips standby (signals active)",
                    color = AppColors.TextSecondary,
                    fontFamily = AppFonts.UiSans,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (frame.rideSafeActive) StatusPill("Safe", AppColors.Emerald)
                if (frame.brakeActive) StatusPill("Brake", AppColors.RacingRed)
                if (frame.hazardActive) {
                    StatusPill("Hazard", AppColors.MotoAmber)
                } else {
                    if (frame.leftActive) StatusPill("Left", AppColors.MotoAmber)
                    if (frame.rightActive) StatusPill("Right", AppColors.MotoAmber)
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Open-canvas RTR 310 Tail Wireframe + Live Illumination (no outer card border box)
        Box(
            modifier = Modifier
                .widthIn(max = 296.dp)
                .fillMaxWidth()
                .aspectRatio(786f / 937f)
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.radialGradient(
                        listOf(
                            auraColor.copy(alpha = if (frame.brakeActive || masterPowerOn) 0.14f else 0.03f),
                            AppColors.BgObsidian
                        )
                    )
                )
        ) {
            Image(
                painter = painterResource(id = R.drawable.rtr310_tail_base),
                contentDescription = "TVS Apache RTR 310 TFT HUD Rear Tail View",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )

            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // 1. OEM Twin Split Tail Lamps (Faceted Ruby Prism + Inner Inverted-L Chevron Blade)
                drawOemTailLamps(
                    w = w,
                    h = h,
                    brakeActive = frame.brakeActive,
                    parkActive = masterPowerOn
                )

                // 2. Exact 17 LH + 17 RH Under-Cowl V-Channel SMD Strips
                val lhStart = Offset(w * 0.342f, h * 0.312f)
                val lhEnd   = Offset(w * 0.391f, h * 0.456f)
                val rhStart = Offset(w * 0.658f, h * 0.312f)
                val rhEnd   = Offset(w * 0.609f, h * 0.456f)

                val lhAngle = Math.toDegrees(
                    kotlin.math.atan2((lhEnd.y - lhStart.y).toDouble(), (lhEnd.x - lhStart.x).toDouble())
                ).toFloat()
                val rhAngle = Math.toDegrees(
                    kotlin.math.atan2((rhEnd.y - rhStart.y).toDouble(), (rhEnd.x - rhStart.x).toDouble())
                ).toFloat()

                for (i in 0 until LEDS_PER_SIDE) {
                    val t = i.toFloat() / (LEDS_PER_SIDE - 1)
                    val lc = Offset(lhStart.x + (lhEnd.x - lhStart.x) * t, lhStart.y + (lhEnd.y - lhStart.y) * t)
                    val rc = Offset(rhStart.x + (rhEnd.x - rhStart.x) * t, rhStart.y + (rhEnd.y - rhStart.y) * t)

                    drawUnderCowlSmdLed(lc, lhAngle, frame.lh.getOrElse(i) { Color.Black }, w, t)
                    drawUnderCowlSmdLed(rc, rhAngle, frame.rh.getOrElse(i) { Color.Black }, w, t)
                }

                // 3. OEM Horizontal 5-LED Faceted Rear Turn Indicator Stalks
                drawOemTurnIndicator(w, h, isLeft = true, active = frame.leftActive || frame.hazardActive)
                drawOemTurnIndicator(w, h, isLeft = false, active = frame.rightActive || frame.hazardActive)
            }
        }

        Spacer(Modifier.height(8.dp))

        // Quiet 5-slot bench test rail
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(13.dp))
                .background(AppColors.CardDark)
                .border(0.6.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(13.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TestTogglePill(
                label = "Brake",
                active = (testOverrideMask and 0x01) != 0,
                activeColor = AppColors.RacingRed,
                modifier = Modifier.weight(1.05f)
            ) { onToggleTest(0x01) }

            TestTogglePill(
                label = "Left",
                active = (testOverrideMask and 0x02) != 0,
                activeColor = AppColors.MotoAmber,
                modifier = Modifier.weight(1f)
            ) { onToggleTest(0x02) }

            TestTogglePill(
                label = "Right",
                active = (testOverrideMask and 0x04) != 0,
                activeColor = AppColors.MotoAmber,
                modifier = Modifier.weight(1f)
            ) { onToggleTest(0x04) }

            TestTogglePill(
                label = "Hazard",
                active = (testOverrideMask and 0x08) != 0,
                activeColor = AppColors.MotoAmber,
                modifier = Modifier.weight(1.05f)
            ) { onToggleTest(0x08) }

            TestTogglePill(
                label = "Clear",
                active = testOverrideMask != 0,
                activeColor = AppColors.NeonCyan,
                modifier = Modifier.width(52.dp)
            ) { if (testOverrideMask != 0) onToggleTest(0) }
        }
    }
}

private val LEFT_LAMP_VERTS = listOf(
    0.466f to 0.184f,
    0.466f to 0.210f,
    0.422f to 0.232f,
    0.422f to 0.278f,
    0.404f to 0.294f,
    0.382f to 0.280f,
    0.355f to 0.236f,
    0.357f to 0.202f,
    0.412f to 0.184f
)

private val LEFT_CHEVRON_SPINE = listOf(
    0.368f to 0.208f,
    0.450f to 0.197f,
    0.448f to 0.214f,
    0.408f to 0.234f,
    0.403f to 0.282f
)

private val LEFT_IND_WINDOW = listOf(
    0.210f to 0.500f,
    0.248f to 0.491f,
    0.312f to 0.496f,
    0.312f to 0.506f,
    0.248f to 0.511f
)

private fun buildPolyPath(pts: List<Pair<Float, Float>>, w: Float, h: Float, mirrorX: Boolean): Path = Path().apply {
    pts.forEachIndexed { idx, (nx, ny) ->
        val x = (if (mirrorX) 1f - nx else nx) * w
        val y = ny * h
        if (idx == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private fun buildSpinePath(pts: List<Pair<Float, Float>>, w: Float, h: Float, mirrorX: Boolean): Path = Path().apply {
    pts.forEachIndexed { idx, (nx, ny) ->
        val x = (if (mirrorX) 1f - nx else nx) * w
        val y = ny * h
        if (idx == 0) moveTo(x, y) else lineTo(x, y)
    }
}

private fun DrawScope.drawOemTailLamps(
    w: Float,
    h: Float,
    brakeActive: Boolean,
    parkActive: Boolean
) {
    if (!brakeActive && !parkActive) return

    for (mirror in booleanArrayOf(false, true)) {
        val lampPath = buildPolyPath(LEFT_LAMP_VERTS, w, h, mirror)
        val spinePath = buildSpinePath(LEFT_CHEVRON_SPINE, w, h, mirror)
        val cx = (if (mirror) 0.588f else 0.412f) * w
        val cy = 0.232f * h

        if (brakeActive) {
            // Wide soft screen-blended brake bloom
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFF1F29).copy(alpha = 0.72f),
                        Color(0xFFFF0000).copy(alpha = 0.26f),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = w * 0.145f
                ),
                radius = w * 0.145f,
                center = Offset(cx, cy),
                blendMode = BlendMode.Screen
            )
            // Clipped ruby-red prism reflector body + horizontal/vertical micro-facets
            clipPath(lampPath) {
                drawPath(lampPath, color = Color(0xFFE0101C).copy(alpha = 0.78f))
                val yMin = 0.184f * h
                val yMax = 0.296f * h
                var ry = yMin
                val stepY = h * 0.0055f
                while (ry <= yMax) {
                    drawLine(
                        color = Color(0xFFFF6858).copy(alpha = 0.30f),
                        start = Offset(w * 0.34f, ry),
                        end = Offset(w * 0.66f, ry),
                        strokeWidth = 1f
                    )
                    ry += stepY
                }
                val xMin = (if (mirror) 0.53f else 0.35f) * w
                val xMax = (if (mirror) 0.65f else 0.47f) * w
                var rx = xMin
                val stepX = w * 0.0085f
                while (rx <= xMax) {
                    drawLine(
                        color = Color(0xFFFF3838).copy(alpha = 0.20f),
                        start = Offset(rx, yMin),
                        end = Offset(rx, yMax),
                        strokeWidth = 1f
                    )
                    rx += stepX
                }
            }
            // Bright inner chevron LED blade
            drawPath(
                path = spinePath,
                color = Color(0xFFFF6040).copy(alpha = 0.92f),
                style = Stroke(width = w * 0.013f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                path = spinePath,
                color = Color(0xFFFFE5D0).copy(alpha = 0.95f),
                style = Stroke(width = w * 0.0052f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        } else {
            // Running DRL tail lamp look (translucent ruby lens + crisp red chevron blade)
            clipPath(lampPath) {
                drawPath(lampPath, color = Color(0xFF8C0A14).copy(alpha = 0.42f))
            }
            drawPath(
                path = spinePath,
                color = Color(0xFFEA1F28).copy(alpha = 0.85f),
                style = Stroke(width = w * 0.0072f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

private fun DrawScope.drawUnderCowlSmdLed(
    center: Offset,
    angleDeg: Float,
    color: Color,
    canvasW: Float,
    posFrac: Float
) {
    val luma = color.red * 0.3f + color.green * 0.59f + color.blue * 0.11f
    val capW = canvasW * (0.0125f - posFrac * 0.0025f)
    val capH = canvasW * (0.0170f - posFrac * 0.0032f)

    if (luma > 0.02f) {
        val haloR = canvasW * 0.038f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    color.copy(alpha = 0.72f),
                    color.copy(alpha = 0.24f),
                    Color.Transparent
                ),
                center = center,
                radius = haloR
            ),
            radius = haloR,
            center = center,
            blendMode = BlendMode.Screen
        )
        rotate(degrees = angleDeg - 90f, pivot = center) {
            drawRoundRect(
                color = color,
                topLeft = Offset(center.x - capH * 0.5f, center.y - capW * 0.5f),
                size = Size(capH, capW),
                cornerRadius = CornerRadius(capW * 0.35f, capW * 0.35f)
            )
            if (luma > 0.35f) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.68f),
                    radius = capW * 0.28f,
                    center = center
                )
            }
        }
    } else {
        rotate(degrees = angleDeg - 90f, pivot = center) {
            drawRoundRect(
                color = Color(0xFF1C2029),
                topLeft = Offset(center.x - capH * 0.4f, center.y - capW * 0.35f),
                size = Size(capH * 0.8f, capW * 0.7f),
                cornerRadius = CornerRadius(capW * 0.2f, capW * 0.2f)
            )
        }
    }
}

private fun DrawScope.drawOemTurnIndicator(
    w: Float,
    h: Float,
    isLeft: Boolean,
    active: Boolean
) {
    val mirror = !isLeft
    val windowPath = buildPolyPath(LEFT_IND_WINDOW, w, h, mirror)
    val centerX = (if (isLeft) 0.264f else 0.736f) * w
    val centerY = 0.501f * h

    if (active) {
        // Wide warm amber lens glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFF9800).copy(alpha = 0.72f),
                    Color(0xFFFF5500).copy(alpha = 0.26f),
                    Color.Transparent
                ),
                center = Offset(centerX, centerY),
                radius = w * 0.105f
            ),
            radius = w * 0.105f,
            center = Offset(centerX, centerY),
            blendMode = BlendMode.Screen
        )
        clipPath(windowPath) {
            drawPath(windowPath, color = Color(0xFFE66D00).copy(alpha = 0.76f))
        }
    }

    // 5 individual vertical LED chambers across clear stalk prism (OEM RTR 310 indicator detail)
    for (k in 0 until 5) {
        val nx = 0.224f + k * 0.0195f
        val x = (if (mirror) 1f - nx else nx) * w
        val taper = 0.64f + 0.36f * (k / 4f)
        val ledW = w * 0.0095f
        val ledH = h * 0.0135f * taper

        if (active) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFFFB020).copy(alpha = 0.65f), Color.Transparent),
                    center = Offset(x, centerY),
                    radius = w * 0.022f
                ),
                radius = w * 0.022f,
                center = Offset(x, centerY),
                blendMode = BlendMode.Screen
            )
            drawRoundRect(
                color = Color(0xFFFFAC1C),
                topLeft = Offset(x - ledW * 0.5f, centerY - ledH * 0.5f),
                size = Size(ledW, ledH),
                cornerRadius = CornerRadius(ledW * 0.25f, ledW * 0.25f)
            )
            drawRoundRect(
                color = Color(0xFFFFF4BE),
                topLeft = Offset(x - ledW * 0.28f, centerY - ledH * 0.34f),
                size = Size(ledW * 0.56f, ledH * 0.68f),
                cornerRadius = CornerRadius(ledW * 0.18f, ledW * 0.18f)
            )
        } else {
            drawRoundRect(
                color = Color(0xFF282B34),
                topLeft = Offset(x - ledW * 0.38f, centerY - ledH * 0.38f),
                size = Size(ledW * 0.76f, ledH * 0.76f),
                cornerRadius = CornerRadius(ledW * 0.18f, ledW * 0.18f)
            )
        }
    }
}

@Composable
private fun StatusPill(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(text, color = color, fontFamily = AppFonts.UiSans, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun TestTogglePill(
    label: String,
    active: Boolean,
    activeColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg by animateColorAsState(
        targetValue = if (active) activeColor.copy(alpha = 0.22f) else Color.Transparent,
        animationSpec = tween(180),
        label = "dockBg"
    )
    val brd by animateColorAsState(
        targetValue = if (active) activeColor.copy(alpha = 0.65f) else Color.Transparent,
        animationSpec = tween(180),
        label = "dockBrd"
    )
    val txt by animateColorAsState(
        targetValue = if (active) activeColor else AppColors.TextSecondary,
        animationSpec = tween(180),
        label = "dockTxt"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .border(0.8.dp, brd, RoundedCornerShape(9.dp))
            .springClickable(onClick = onClick)
            .padding(vertical = 8.dp)
    ) {
        Text(label, color = txt, fontFamily = AppFonts.UiSans, fontSize = 11.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
    }
}

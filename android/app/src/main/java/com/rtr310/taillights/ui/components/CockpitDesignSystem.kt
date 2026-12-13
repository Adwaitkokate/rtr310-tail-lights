package com.rtr310.taillights.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rtr310.taillights.ui.theme.AppColors
import com.rtr310.taillights.ui.theme.AppFonts

/**
 * Quiet, restrained inset surface container matching flagship OLED instrument UIs.
 * Separates controls via subtle elevation and ultra-thin hairlines rather than heavy glowing boxes.
 */
@Composable
fun MachinedCard(
    modifier: Modifier = Modifier,
    accentGlow: Color? = null,
    cornerRadius: Dp = 18.dp,
    contentPadding: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val borderColor by animateColorAsState(
        targetValue = if (accentGlow != null) accentGlow.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.06f),
        animationSpec = tween(220),
        label = "surfaceBorder"
    )
    val shape = RoundedCornerShape(cornerRadius)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AppColors.CardDark)
            .border(0.75.dp, borderColor, shape)
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}

/**
 * Clean 0.6.dp internal separator for inset grouped settings rows.
 */
@Composable
fun HairlineDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(0.6.dp)
            .background(Color.White.copy(alpha = 0.06f))
    )
}

/**
 * Tactile spring-scale press feedback for cards, tiles, and buttons.
 */
fun Modifier.springClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.97f,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "pressScale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = onClick
        )
}

/**
 * Clean, plain-language section header positioned above or inside grouped controls.
 * Avoids all-caps eyebrow clutter and repetitive boxed icon frames.
 */
@Composable
fun CockpitSectionHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                color = Color.White,
                fontFamily = AppFonts.UiSans,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    color = AppColors.TextSecondary,
                    fontFamily = AppFonts.UiSans,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            trailing()
        }
    }
}

@Composable
fun CockpitValueBadge(
    text: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val bgCol by animateColorAsState(accent.copy(alpha = 0.14f), tween(200), label = "badgeBg")
    Text(
        text = text,
        color = accent,
        fontFamily = AppFonts.UiSans,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bgCol)
            .padding(horizontal = 9.dp, vertical = 4.dp)
    )
}

/**
 * Calm iOS/automotive-grade capsule switch with smooth spring travel.
 */
@Composable
fun FluidPillSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    activeColor: Color = AppColors.PrimaryAccent,
    modifier: Modifier = Modifier
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) activeColor else Color(0xFF262A34),
        animationSpec = tween(200),
        label = "swTrack"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) AppColors.OnPrimaryAccent else Color(0xFFD0D5E0),
        animationSpec = tween(200),
        label = "swThumb"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 3.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "swOffset"
    )

    // For fixed green/amber semantic switches where OnPrimaryAccent may be dark/white mismatch, keep crisp white thumb on dark colors
    val finalThumb = if (!checked) Color(0xFFD0D5E0) else Color.White

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .width(46.dp)
            .height(26.dp)
            .clip(CircleShape)
            .background(trackColor)
            .springClickable(pressedScale = 0.94f) { onCheckedChange(!checked) }
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(20.dp)
                .clip(CircleShape)
                .background(if (activeColor == AppColors.VoltLime && checked) AppColors.OnPrimaryAccent else finalThumb)
        )
    }
}

/**
 * Precision slim track slider with smooth thumb expansion and clean tabular readout.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FluidTrackSlider(
    label: String,
    value: Int,
    minVal: Int,
    maxVal: Int,
    accent: Color,
    unitSuffix: String,
    modifier: Modifier = Modifier,
    labelWidth: Dp = 92.dp,
    onChanged: (Int) -> Unit
) {
    val displayVal = if (unitSuffix == "%") ((value * 100) / maxVal.coerceAtLeast(1)).coerceIn(0, 100) else value
    val interactionSource = remember { MutableInteractionSource() }
    val dragged by interactionSource.collectIsDraggedAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val thumbSize by animateDpAsState(
        targetValue = if (dragged || pressed) 19.dp else 15.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "thumbSize"
    )

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = label,
            color = AppColors.TextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(labelWidth)
        )
        Slider(
            value = value.toFloat().coerceIn(minVal.toFloat(), maxVal.toFloat()),
            onValueChange = { onChanged(it.toInt()) },
            valueRange = minVal.toFloat()..maxVal.toFloat(),
            interactionSource = interactionSource,
            modifier = Modifier
                .weight(1f)
                .height(28.dp),
            thumb = {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(22.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(thumbSize)
                            .clip(CircleShape)
                            .background(Color.White)
                            .border(2.dp, accent, CircleShape)
                    )
                }
            },
            track = { _ ->
                val span = (maxVal - minVal).coerceAtLeast(1)
                val fraction = ((value - minVal).toFloat() / span.toFloat()).coerceIn(0f, 1f)
                BoxWithConstraints(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(AppColors.CardElevated)
                ) {
                    if (fraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fraction)
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                    }
                }
            }
        )
        Text(
            text = "$displayVal$unitSuffix",
            color = if (dragged) accent else AppColors.TextPrimary,
            fontFamily = AppFonts.UiSans,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.width(42.dp)
        )
    }
}

/**
 * Quiet tonal tile for selecting signal modes without noisy border boxes.
 */
@Composable
fun FluidModeTile(
    title: String,
    subtitle: String,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.16f) else AppColors.CardElevated,
        animationSpec = tween(180),
        label = "tileBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.55f) else Color.Transparent,
        animationSpec = tween(180),
        label = "tileBrd"
    )
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .springClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                color = if (selected) Color.White else AppColors.TextPrimary,
                fontFamily = AppFonts.UiSans,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = if (selected) accent else AppColors.TextSecondary,
                fontFamily = AppFonts.UiSans,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
        }
    }
}

/**
 * Segmented control option pill living cleanly inside a calm recessed track.
 */
@Composable
fun SlidingChoicePill(
    label: String,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg by animateColorAsState(
        targetValue = if (selected) AppColors.CardElevated else Color.Transparent,
        animationSpec = tween(180),
        label = "pillBg"
    )
    val txt by animateColorAsState(
        targetValue = if (selected) accent else AppColors.TextSecondary,
        animationSpec = tween(180),
        label = "pillTxt"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .border(
                width = 0.75.dp,
                color = if (selected) accent.copy(alpha = 0.35f) else Color.Transparent,
                shape = RoundedCornerShape(9.dp)
            )
            .springClickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            fontFamily = AppFonts.UiSans,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = txt,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

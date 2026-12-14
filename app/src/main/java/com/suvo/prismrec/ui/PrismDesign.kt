package com.suvo.prismrec.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suvo.prismrec.R

object PrismFonts {
    val Display = FontFamily(
        Font(R.font.space_grotesk_regular, FontWeight.Normal),
        Font(R.font.space_grotesk_bold, FontWeight.Bold),
        Font(R.font.space_grotesk_bold, FontWeight.SemiBold)
    )
    val Body = FontFamily(
        Font(R.font.dm_sans_regular, FontWeight.Normal),
        Font(R.font.dm_sans_bold, FontWeight.Bold),
        Font(R.font.dm_sans_bold, FontWeight.SemiBold),
        Font(R.font.dm_sans_regular, FontWeight.Medium)
    )
    val Mono = FontFamily(
        Font(R.font.roboto_mono_regular, FontWeight.Normal),
        Font(R.font.roboto_mono_bold, FontWeight.Bold),
        Font(R.font.roboto_mono_bold, FontWeight.SemiBold)
    )
}

object PrismTokens {
    val Bg = Color(0xFF111110)
    val Surface = Color(0xFF191917)
    val SurfaceRaised = Color(0xFF242421)
    val Hairline = Color(0xFF2E2E2A)
    val Accent = Color(0xFFFF521B)
    val Amber = Color(0xFFE5A00D)
    val Success = Color(0xFF34C77B)
    val TextPrimary = Color(0xFFF4F2EC)
    val TextSecondary = Color(0xFF96938A)

    val PanelRadius = 18.dp
    val ChipRadius = 11.dp
    val ScreenPad = 18.dp
    val SectionGap = 16.dp
}

private val PrismColorScheme = darkColorScheme(
    primary = PrismTokens.Accent,
    secondary = PrismTokens.Amber,
    background = PrismTokens.Bg,
    surface = PrismTokens.Surface,
    surfaceVariant = PrismTokens.SurfaceRaised,
    onPrimary = Color(0xFFFFFFFF),
    onBackground = PrismTokens.TextPrimary,
    onSurface = PrismTokens.TextPrimary,
    outline = PrismTokens.Hairline
)

private val PrismTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = PrismFonts.Display,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        letterSpacing = (-0.4).sp
    ),
    titleMedium = TextStyle(
        fontFamily = PrismFonts.Display,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        letterSpacing = (-0.1).sp
    ),
    bodyMedium = TextStyle(
        fontFamily = PrismFonts.Body,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp
    ),
    labelMedium = TextStyle(
        fontFamily = PrismFonts.Body,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp
    )
)

@Composable
fun PrismTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PrismColorScheme,
        typography = PrismTypography,
        content = content
    )
}

fun Modifier.bounceClick(scaleDown: Float = 0.96f, enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) scaleDown else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "bounceScale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .pointerInput(Unit) {
            while (true) {
                awaitPointerEventScope {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    waitForUpOrCancellation()
                    pressed = false
                }
            }
        }
        .clickable(
            enabled = enabled,
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick
        )
}

@Composable
fun PrismPanel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(PrismTokens.PanelRadius),
        color = PrismTokens.Surface,
        border = BorderStroke(1.dp, PrismTokens.Hairline)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
fun PrismSectionTitle(title: String, subtitle: String? = null) {
    Column(modifier = Modifier.padding(bottom = 12.dp)) {
        Text(
            text = title,
            color = PrismTokens.TextPrimary,
            fontFamily = PrismFonts.Display,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.2).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = subtitle,
                color = PrismTokens.TextSecondary,
                fontFamily = PrismFonts.Body,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )
        }
    }
}

@Composable
fun PrismDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 8.dp),
        thickness = 1.dp,
        color = PrismTokens.Hairline.copy(alpha = 0.7f)
    )
}

@Composable
fun PrismToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                color = PrismTokens.TextPrimary,
                fontFamily = PrismFonts.Body,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = PrismTokens.TextSecondary,
                fontFamily = PrismFonts.Body,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = PrismTokens.Accent,
                uncheckedThumbColor = PrismTokens.TextSecondary,
                uncheckedTrackColor = PrismTokens.SurfaceRaised,
                uncheckedBorderColor = PrismTokens.Hairline
            )
        )
    }
}

@Composable
fun PrismSliderRow(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = PrismTokens.TextPrimary,
                fontFamily = PrismFonts.Body,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            Text(
                text = valueLabel,
                color = PrismTokens.Accent,
                fontFamily = PrismFonts.Mono,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = PrismTokens.TextPrimary,
                activeTrackColor = PrismTokens.Accent,
                inactiveTrackColor = PrismTokens.SurfaceRaised
            )
        )
    }
}

@Composable
fun PrismOptionChip(
    label: String,
    selected: Boolean,
    accent: Color = PrismTokens.Accent,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.16f) else PrismTokens.SurfaceRaised,
        animationSpec = tween(180),
        label = "chipBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) accent else PrismTokens.Hairline,
        animationSpec = tween(180),
        label = "chipBorder"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) PrismTokens.TextPrimary else PrismTokens.TextSecondary,
        animationSpec = tween(180),
        label = "chipText"
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(PrismTokens.ChipRadius))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(PrismTokens.ChipRadius))
            .bounceClick(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = textColor,
            fontFamily = PrismFonts.Body,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun PrismColorRow(
    title: String,
    colors: List<Int>,
    selectedArgb: Int,
    onSelect: (Int) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(
            text = title,
            color = PrismTokens.TextPrimary,
            fontFamily = PrismFonts.Body,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            colors.forEach { argb ->
                val isSelected = argb == selectedArgb
                val ringScale by animateFloatAsState(
                    targetValue = if (isSelected) 1.12f else 1.0f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                    label = "swatchScale"
                )
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .graphicsLayer {
                            scaleX = ringScale
                            scaleY = ringScale
                        }
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) PrismTokens.TextPrimary else PrismTokens.Hairline,
                            shape = CircleShape
                        )
                        .bounceClick(onClick = { onSelect(argb) })
                )
            }
        }
    }
}

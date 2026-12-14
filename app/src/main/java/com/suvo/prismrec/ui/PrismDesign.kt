package com.suvo.prismrec.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object PrismTokens {
    val Bg = Color(0xFF0B0D12)
    val Surface = Color(0xFF131722)
    val SurfaceElevated = Color(0xFF1A202E)
    val Border = Color(0xFF252C3D)
    val Accent = Color(0xFF00D1FF)
    val RecordRed = Color(0xFFFF3B5C)
    val Success = Color(0xFF10B981)
    val Warning = Color(0xFFF59E0B)
    val TextPrimary = Color(0xFFF4F7FB)
    val TextSecondary = Color(0xFF8E9AB0)

    val CardRadius = 16.dp
    val ChipRadius = 10.dp
    val ScreenPad = 16.dp
    val SectionGap = 14.dp
}

private val PrismColorScheme = darkColorScheme(
    primary = PrismTokens.Accent,
    secondary = PrismTokens.RecordRed,
    background = PrismTokens.Bg,
    surface = PrismTokens.Surface,
    surfaceVariant = PrismTokens.SurfaceElevated,
    onPrimary = Color(0xFF06131A),
    onBackground = PrismTokens.TextPrimary,
    onSurface = PrismTokens.TextPrimary,
    outline = PrismTokens.Border
)

@Composable
fun PrismTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PrismColorScheme,
        content = content
    )
}

@Composable
fun PrismPanel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(PrismTokens.CardRadius),
        color = PrismTokens.Surface,
        border = BorderStroke(1.dp, PrismTokens.Border)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
fun PrismSectionTitle(title: String, subtitle: String? = null) {
    Column(modifier = Modifier.padding(bottom = 10.dp)) {
        Text(
            text = title,
            color = PrismTokens.TextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.2.sp
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = PrismTokens.TextSecondary,
                fontSize = 12.sp
            )
        }
    }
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
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                color = PrismTokens.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                color = PrismTokens.TextSecondary,
                fontSize = 12.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF06131A),
                checkedTrackColor = PrismTokens.Accent,
                uncheckedThumbColor = PrismTokens.TextSecondary,
                uncheckedTrackColor = PrismTokens.SurfaceElevated,
                uncheckedBorderColor = PrismTokens.Border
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
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = PrismTokens.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = valueLabel,
                color = PrismTokens.Accent,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = PrismTokens.Accent,
                activeTrackColor = PrismTokens.Accent,
                inactiveTrackColor = PrismTokens.SurfaceElevated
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
    val bg = if (selected) accent.copy(alpha = 0.16f) else PrismTokens.SurfaceElevated
    val borderColor = if (selected) accent else PrismTokens.Border
    val textColor = if (selected) accent else PrismTokens.TextSecondary

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(PrismTokens.ChipRadius))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(PrismTokens.ChipRadius))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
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
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            colors.forEach { argb ->
                val isSelected = argb == selectedArgb
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) Color.White else PrismTokens.Border,
                            shape = CircleShape
                        )
                        .clickable { onSelect(argb) }
                )
            }
        }
    }
}

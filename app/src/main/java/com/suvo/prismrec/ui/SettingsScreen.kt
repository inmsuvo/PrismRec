package com.suvo.prismrec.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suvo.prismrec.core.RecorderConfig
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    config: RecorderConfig,
    onConfigChange: (RecorderConfig) -> Unit,
    onPickCustomPillLogo: () -> Unit
) {
    val tabs = listOf("Video & Audio", "Pill Studio", "Cursor Studio", "Auto-Zoom", "Draw & Privacy", "Studio Canvas")
    var selectedTab by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PrismTokens.Bg)
    ) {
        Text(
            text = "Controls",
            color = PrismTokens.TextPrimary,
            fontFamily = PrismFonts.Display,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp,
            modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 10.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabs.forEachIndexed { index, title ->
                PrismOptionChip(
                    label = title,
                    selected = selectedTab == index,
                    onClick = { selectedTab = index }
                )
            }
        }

        AnimatedContent(
            targetState = selectedTab,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(220)) { dir * it / 4 } + fadeIn(tween(220))) togetherWith
                    (slideOutHorizontally(tween(180)) { -dir * it / 4 } + fadeOut(tween(180)))
            },
            label = "settingsTab"
        ) { tab ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(PrismTokens.ScreenPad),
                verticalArrangement = Arrangement.spacedBy(PrismTokens.SectionGap)
            ) {
                when (tab) {
                    0 -> {
                        item {
                            PrismPanel {
                                PrismSectionTitle("Video Encoder", "Hardware MediaCodec H.264 / HEVC")
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PrismOptionChip(
                                        label = "720p",
                                        selected = config.resolutionPreset == RecorderConfig.RESOLUTION_720P,
                                        onClick = { onConfigChange(config.copy().apply { resolutionPreset = RecorderConfig.RESOLUTION_720P }) },
                                        modifier = Modifier.weight(1f)
                                    )
                                    PrismOptionChip(
                                        label = "1080p",
                                        selected = config.resolutionPreset == RecorderConfig.RESOLUTION_1080P,
                                        onClick = { onConfigChange(config.copy().apply { resolutionPreset = RecorderConfig.RESOLUTION_1080P }) },
                                        modifier = Modifier.weight(1f)
                                    )
                                    PrismOptionChip(
                                        label = "Native",
                                        selected = config.resolutionPreset == RecorderConfig.RESOLUTION_NATIVE,
                                        onClick = { onConfigChange(config.copy().apply { resolutionPreset = RecorderConfig.RESOLUTION_NATIVE }) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PrismOptionChip(
                                        label = "30 FPS",
                                        selected = config.fps == 30,
                                        onClick = { onConfigChange(config.copy().apply { fps = 30 }) },
                                        modifier = Modifier.weight(1f)
                                    )
                                    PrismOptionChip(
                                        label = "60 FPS",
                                        selected = config.fps == 60,
                                        onClick = { onConfigChange(config.copy().apply { fps = 60 }) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PrismOptionChip(
                                        label = "H.264 (AVC)",
                                        selected = config.codec == RecorderConfig.CODEC_H264,
                                        onClick = { onConfigChange(config.copy().apply { codec = RecorderConfig.CODEC_H264 }) },
                                        modifier = Modifier.weight(1f)
                                    )
                                    PrismOptionChip(
                                        label = "H.265 (HEVC)",
                                        selected = config.codec == RecorderConfig.CODEC_HEVC,
                                        onClick = { onConfigChange(config.copy().apply { codec = RecorderConfig.CODEC_HEVC }) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                PrismDivider()
                                PrismSliderRow(
                                    title = "Video Bitrate",
                                    valueLabel = "${config.bitrateMbps} Mbps",
                                    value = config.bitrateMbps.toFloat(),
                                    range = 6f..30f,
                                    onValueChange = { onConfigChange(config.copy().apply { bitrateMbps = it.roundToInt() }) }
                                )
                            }
                        }
                        item {
                            PrismPanel {
                                PrismSectionTitle("Motion Blur", "Optical-flow directional shutter blur applied after recording stops")
                                PrismToggleRow(
                                    title = "Post-Recording Motion Blur",
                                    subtitle = "Smooths fast scrolls, swipes & zoom while keeping static text crisp",
                                    checked = config.postMotionBlurEnabled,
                                    onCheckedChange = { onConfigChange(config.copy().apply { postMotionBlurEnabled = it }) }
                                )
                                AnimatedVisibility(
                                    visible = config.postMotionBlurEnabled,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut()
                                ) {
                                    Column {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            listOf(
                                                "Subtle" to 0.35f,
                                                "Smooth" to 0.65f,
                                                "Pro" to 0.90f
                                            ).forEach { (label, valF) ->
                                                PrismOptionChip(
                                                    label = label,
                                                    selected = kotlin.math.abs(config.postMotionBlurStrength - valF) < 0.06f,
                                                    onClick = { onConfigChange(config.copy().apply { postMotionBlurStrength = valF }) },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(10.dp))
                                        PrismSliderRow(
                                            title = "Shutter Strength",
                                            valueLabel = "${(config.postMotionBlurStrength * 100).roundToInt()}%",
                                            value = config.postMotionBlurStrength,
                                            range = 0.20f..1.00f,
                                            onValueChange = { onConfigChange(config.copy().apply { postMotionBlurStrength = it }) }
                                        )
                                    }
                                }
                            }
                        }
                        item {
                            PrismPanel {
                                PrismSectionTitle("Audio Mixer", "Dual-channel capture + separate WAV stems for editor")
                                PrismToggleRow(
                                    title = "Internal System Audio",
                                    subtitle = "Capture app & game sound (Android 10+)",
                                    checked = config.recordInternalAudio,
                                    onCheckedChange = { onConfigChange(config.copy().apply { recordInternalAudio = it }) }
                                )
                                AnimatedVisibility(
                                    visible = config.recordInternalAudio,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut()
                                ) {
                                    PrismSliderRow(
                                        title = "Internal Gain",
                                        valueLabel = "${(config.internalAudioGain * 100).roundToInt()}%",
                                        value = config.internalAudioGain,
                                        range = 0.2f..1.8f,
                                        onValueChange = { onConfigChange(config.copy().apply { internalAudioGain = it }) }
                                    )
                                }
                                PrismDivider()
                                PrismToggleRow(
                                    title = "Microphone Audio",
                                    subtitle = "Saved as independent layer + mixed into MP4",
                                    checked = config.recordMicAudio,
                                    onCheckedChange = { onConfigChange(config.copy().apply { recordMicAudio = it }) }
                                )
                                AnimatedVisibility(
                                    visible = config.recordMicAudio,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut()
                                ) {
                                    PrismSliderRow(
                                        title = "Microphone Gain",
                                        valueLabel = "${(config.micAudioGain * 100).roundToInt()}%",
                                        value = config.micAudioGain,
                                        range = 0.2f..1.8f,
                                        onValueChange = { onConfigChange(config.copy().apply { micAudioGain = it }) }
                                    )
                                }
                            }
                        }
                    }

                    1 -> {
                        item {
                            PrismPanel {
                                PrismSectionTitle("Floating Pill Visibility", "Control how the edge bubble behaves during capture")
                                PrismToggleRow(
                                    title = "Show Floating Pill",
                                    subtitle = "Edge-anchored bubble with spring physics",
                                    checked = config.showFloatingControls,
                                    onCheckedChange = { onConfigChange(config.copy().apply { showFloatingControls = it }) }
                                )
                                AnimatedVisibility(
                                    visible = config.showFloatingControls,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut()
                                ) {
                                    Column {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            PrismOptionChip(
                                                label = "Standard Pill",
                                                selected = config.pillVisibilityMode != RecorderConfig.PILL_MODE_STEALTH,
                                                onClick = { onConfigChange(config.copy().apply { pillVisibilityMode = RecorderConfig.PILL_MODE_STANDARD }) },
                                                modifier = Modifier.weight(1f)
                                            )
                                            PrismOptionChip(
                                                label = "Stealth (Clean Video)",
                                                selected = config.pillVisibilityMode == RecorderConfig.PILL_MODE_STEALTH,
                                                onClick = { onConfigChange(config.copy().apply { pillVisibilityMode = RecorderConfig.PILL_MODE_STEALTH }) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        val modeHint = when (config.pillVisibilityMode) {
                                            RecorderConfig.PILL_MODE_STEALTH ->
                                                "100% clean recording—no floating bubble on screen or in video. Control Pause, Draw & Stop from the Notification bar. (Android blocks non-root apps from hiding visible overlays from MediaProjection.)"
                                            else ->
                                                "Translucent floating bubble anchored to your chosen edge. Note: visible on screen and in recording on unrooted Android."
                                        }
                                        Text(
                                            text = modeHint,
                                            color = PrismTokens.TextSecondary,
                                            fontFamily = PrismFonts.Body,
                                            fontSize = 12.sp,
                                            lineHeight = 16.sp
                                        )
                                    }
                                }
                            }
                        }

                        if (config.showFloatingControls && config.pillVisibilityMode != RecorderConfig.PILL_MODE_STEALTH) {
                            item {
                                PrismPanel {
                                    PrismSectionTitle("Bubble Icon & Appearance", "Pick a built-in look or upload your own logo")
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        PrismOptionChip(
                                            label = "Rec Dot",
                                            selected = config.pillIconStyle == RecorderConfig.PILL_ICON_DOT,
                                            onClick = { onConfigChange(config.copy().apply { pillIconStyle = RecorderConfig.PILL_ICON_DOT }) },
                                            modifier = Modifier.weight(1f)
                                        )
                                        PrismOptionChip(
                                            label = "App Logo",
                                            selected = config.pillIconStyle == RecorderConfig.PILL_ICON_APP_LOGO,
                                            onClick = { onConfigChange(config.copy().apply { pillIconStyle = RecorderConfig.PILL_ICON_APP_LOGO }) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        PrismOptionChip(
                                            label = "Pulse Ring",
                                            selected = config.pillIconStyle == RecorderConfig.PILL_ICON_RING,
                                            onClick = { onConfigChange(config.copy().apply { pillIconStyle = RecorderConfig.PILL_ICON_RING }) },
                                            modifier = Modifier.weight(1f)
                                        )
                                        PrismOptionChip(
                                            label = "Custom Logo",
                                            selected = config.pillIconStyle == RecorderConfig.PILL_ICON_CUSTOM,
                                            onClick = {
                                                if (config.customPillIconPath.isNotEmpty() && File(config.customPillIconPath).exists()) {
                                                    onConfigChange(config.copy().apply { pillIconStyle = RecorderConfig.PILL_ICON_CUSTOM })
                                                } else {
                                                    onPickCustomPillLogo()
                                                }
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    val hasCustom = config.customPillIconPath.isNotEmpty() && File(config.customPillIconPath).exists()
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(PrismTokens.SurfaceRaised)
                                            .border(1.dp, PrismTokens.Hairline, RoundedCornerShape(10.dp))
                                            .clickable { onPickCustomPillLogo() }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Image,
                                            contentDescription = "Pick custom logo",
                                            tint = PrismTokens.Amber,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (hasCustom) "Change Custom Logo" else "Pick Custom Logo from Gallery",
                                                color = PrismTokens.TextPrimary,
                                                fontFamily = PrismFonts.Body,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Text(
                                                text = if (hasCustom) "Custom PNG loaded (cropped to circle)" else "PNG / JPG — cropped cleanly inside bubble",
                                                color = PrismTokens.TextSecondary,
                                                fontFamily = PrismFonts.Body,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }

                                    PrismDivider()
                                    PrismSliderRow(
                                        title = "Bubble Size",
                                        valueLabel = "${config.pillSizeDp} dp",
                                        value = config.pillSizeDp.toFloat(),
                                        range = 40f..60f,
                                        onValueChange = { onConfigChange(config.copy().apply { pillSizeDp = it.roundToInt() }) }
                                    )
                                    if (config.pillVisibilityMode == RecorderConfig.PILL_MODE_STANDARD) {
                                        PrismSliderRow(
                                            title = "Idle Bubble Opacity",
                                            valueLabel = "${(config.floatingPillOpacity * 100).roundToInt()}%",
                                            value = config.floatingPillOpacity,
                                            range = 0.25f..0.95f,
                                            onValueChange = { onConfigChange(config.copy().apply { floatingPillOpacity = it }) }
                                        )
                                    }
                                }
                            }

                            item {
                                PrismPanel {
                                    PrismSectionTitle(
                                        "Pill Action Items",
                                        "Choose buttons shown when expanded (Stop is always kept)"
                                    )
                                    PrismToggleRow(
                                        title = "Live Draw & Blur",
                                        subtitle = "Opens compact 2-row annotation & privacy blur dock",
                                        checked = config.pillShowDraw,
                                        onCheckedChange = { onConfigChange(config.copy().apply { pillShowDraw = it }) }
                                    )
                                    PrismToggleRow(
                                        title = "Microphone Mute",
                                        subtitle = "Mute or unmute mic live during recording",
                                        checked = config.pillShowMicMute,
                                        onCheckedChange = { onConfigChange(config.copy().apply { pillShowMicMute = it }) }
                                    )
                                    PrismToggleRow(
                                        title = "System Audio Mute",
                                        subtitle = "Mute or unmute device/app audio live",
                                        checked = config.pillShowSysMute,
                                        onCheckedChange = { onConfigChange(config.copy().apply { pillShowSysMute = it }) }
                                    )
                                    PrismToggleRow(
                                        title = "Manual Focus Zoom",
                                        subtitle = "Zoom in/out on current cursor position",
                                        checked = config.pillShowZoom,
                                        onCheckedChange = { onConfigChange(config.copy().apply { pillShowZoom = it }) }
                                    )
                                    PrismToggleRow(
                                        title = "Chapter Bookmark",
                                        subtitle = "Drop a timestamp marker for the editor",
                                        checked = config.pillShowBookmark,
                                        onCheckedChange = { onConfigChange(config.copy().apply { pillShowBookmark = it }) }
                                    )
                                    PrismToggleRow(
                                        title = "Pause / Resume",
                                        subtitle = "Pause capture without ending the clip",
                                        checked = config.pillShowPause,
                                        onCheckedChange = { onConfigChange(config.copy().apply { pillShowPause = it }) }
                                    )
                                }
                            }
                        }
                    }

                    2 -> {
                        item {
                            PrismPanel {
                                PrismSectionTitle(
                                    "Persistent Smooth Cursor",
                                    "Stays at last release spot and glides smoothly to your next tap"
                                )
                                PrismToggleRow(
                                    title = "Enable Mouse Cursor",
                                    subtitle = "Render C++ spring-physics cursor in OpenGL ES",
                                    checked = config.cursorEnabled,
                                    onCheckedChange = { onConfigChange(config.copy().apply { cursorEnabled = it }) }
                                )
                                AnimatedVisibility(
                                    visible = config.cursorEnabled,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut()
                                ) {
                                    Column {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            PrismOptionChip(
                                                label = "iOS Gloss",
                                                selected = config.cursorStyle == RecorderConfig.CURSOR_MAC_ARROW,
                                                onClick = { onConfigChange(config.copy().apply { cursorStyle = RecorderConfig.CURSOR_MAC_ARROW }) },
                                                modifier = Modifier.weight(1f)
                                            )
                                            PrismOptionChip(
                                                label = "Studio Pointer",
                                                selected = config.cursorStyle == RecorderConfig.CURSOR_STUDIO_POINTER,
                                                onClick = { onConfigChange(config.copy().apply { cursorStyle = RecorderConfig.CURSOR_STUDIO_POINTER }) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            PrismOptionChip(
                                                label = "Focus Ring",
                                                selected = config.cursorStyle == RecorderConfig.CURSOR_FOCUS_RING,
                                                onClick = { onConfigChange(config.copy().apply { cursorStyle = RecorderConfig.CURSOR_FOCUS_RING }) },
                                                modifier = Modifier.weight(1f)
                                            )
                                            PrismOptionChip(
                                                label = "Minimal Dot",
                                                selected = config.cursorStyle == RecorderConfig.CURSOR_MINIMAL_DOT,
                                                onClick = { onConfigChange(config.copy().apply { cursorStyle = RecorderConfig.CURSOR_MINIMAL_DOT }) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        PrismDivider()
                                        PrismSliderRow(
                                            title = "Cursor Size",
                                            valueLabel = "${config.cursorSizePx.roundToInt()} px",
                                            value = config.cursorSizePx,
                                            range = 18f..56f,
                                            onValueChange = { onConfigChange(config.copy().apply { cursorSizePx = it }) }
                                        )
                                        PrismSliderRow(
                                            title = "Spring Glide Speed",
                                            valueLabel = String.format(Locale.US, "%.1f", config.cursorSpringSpeed),
                                            value = config.cursorSpringSpeed,
                                            range = 8f..32f,
                                            onValueChange = { onConfigChange(config.copy().apply { cursorSpringSpeed = it }) }
                                        )
                                        PrismToggleRow(
                                            title = "Click Ripple Ring",
                                            subtitle = "Animated accent ring on tap",
                                            checked = config.cursorClickRipple,
                                            onCheckedChange = { onConfigChange(config.copy().apply { cursorClickRipple = it }) }
                                        )
                                        PrismToggleRow(
                                            title = "Swipe Motion Trail",
                                            subtitle = "Smooth tapering trail during fast swipes",
                                            checked = config.cursorSwipeTrail,
                                            onCheckedChange = { onConfigChange(config.copy().apply { cursorSwipeTrail = it }) }
                                        )
                                        PrismToggleRow(
                                            title = "Drop Shadow",
                                            subtitle = "Soft elevation shadow under cursor",
                                            checked = config.cursorShadow,
                                            onCheckedChange = { onConfigChange(config.copy().apply { cursorShadow = it }) }
                                        )
                                        PrismToggleRow(
                                            title = "Smart Typing & Text Cursor",
                                            subtitle = "Morph cursor to I-Beam on text & Hand on buttons; hide only on keyboard keys",
                                            checked = config.autoHideCursorTyping,
                                            onCheckedChange = { onConfigChange(config.copy().apply { autoHideCursorTyping = it }) }
                                        )
                                        PrismToggleRow(
                                            title = "Hide on 2-Finger Pinch",
                                            subtitle = "Smoothly hide cursor during multi-touch pinch-to-zoom",
                                            checked = config.autoHideCursorMultiTouch,
                                            onCheckedChange = { onConfigChange(config.copy().apply { autoHideCursorMultiTouch = it }) }
                                        )
                                        PrismToggleRow(
                                            title = "Hide Fake Cursor on Real Mouse",
                                            subtitle = "Hide rendered cursor when USB/Bluetooth mouse is connected, keeping auto-zoom & follow active",
                                            checked = config.autoHideCursorHardwareMouse,
                                            onCheckedChange = { onConfigChange(config.copy().apply { autoHideCursorHardwareMouse = it }) }
                                        )
                                        PrismColorRow(
                                            title = "Cursor Accent",
                                            colors = listOf(0xFFFF521B.toInt(), 0xFFE5A00D.toInt(), 0xFF34C77B.toInt(), 0xFF38BDF8.toInt(), 0xFFF4F2EC.toInt()),
                                            selectedArgb = config.cursorAccentArgb,
                                            onSelect = { onConfigChange(config.copy().apply { cursorAccentArgb = it }) }
                                        )
                                    }
                                }
                            }
                        }
                        item {
                            PrismPanel {
                                PrismSectionTitle("Touch Input Source", "How touch coordinates reach the cursor engine")
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PrismOptionChip(
                                        label = "Auto",
                                        selected = config.touchCaptureMode == RecorderConfig.TOUCH_MODE_AUTO,
                                        onClick = { onConfigChange(config.copy().apply { touchCaptureMode = RecorderConfig.TOUCH_MODE_AUTO }) },
                                        modifier = Modifier.weight(1f)
                                    )
                                    PrismOptionChip(
                                        label = "Shizuku",
                                        selected = config.touchCaptureMode == RecorderConfig.TOUCH_MODE_SHIZUKU,
                                        onClick = { onConfigChange(config.copy().apply { touchCaptureMode = RecorderConfig.TOUCH_MODE_SHIZUKU }) },
                                        modifier = Modifier.weight(1f)
                                    )
                                    PrismOptionChip(
                                        label = "Access",
                                        selected = config.touchCaptureMode == RecorderConfig.TOUCH_MODE_ACCESSIBILITY,
                                        onClick = { onConfigChange(config.copy().apply { touchCaptureMode = RecorderConfig.TOUCH_MODE_ACCESSIBILITY }) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }

                    3 -> {
                        item {
                            PrismPanel {
                                PrismSectionTitle("Smart Auto-Focus Zoom", "Zooms on taps, auto-resets on scroll or idle")
                                PrismToggleRow(
                                    title = "Enable Auto-Zoom",
                                    subtitle = "Only zooms on clean taps (ignores scrolling & swipes)",
                                    checked = config.autoZoomEnabled,
                                    onCheckedChange = { onConfigChange(config.copy().apply { autoZoomEnabled = it }) }
                                )
                                AnimatedVisibility(
                                    visible = config.autoZoomEnabled,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut()
                                ) {
                                    Column {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            listOf(1.35f to "1.35x", 1.65f to "1.65x", 2.0f to "2.0x", 2.5f to "2.5x").forEach { (scale, lbl) ->
                                                PrismOptionChip(
                                                    label = lbl,
                                                    selected = kotlin.math.abs(config.autoZoomScale - scale) < 0.08f,
                                                    onClick = { onConfigChange(config.copy().apply { autoZoomScale = scale }) },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                        PrismDivider()
                                        PrismSliderRow(
                                            title = "Zoom Magnification",
                                            valueLabel = String.format(Locale.US, "%.2fx", config.autoZoomScale),
                                            value = config.autoZoomScale,
                                            range = 1.25f..3.0f,
                                            onValueChange = { onConfigChange(config.copy().apply { autoZoomScale = it }) }
                                        )
                                        PrismSliderRow(
                                            title = "Camera Easing Speed",
                                            valueLabel = String.format(Locale.US, "%.1f", config.autoZoomSpeed),
                                            value = config.autoZoomSpeed,
                                            range = 2.5f..14.0f,
                                            onValueChange = { onConfigChange(config.copy().apply { autoZoomSpeed = it }) }
                                        )
                                        PrismSliderRow(
                                            title = "Idle Zoom-Out Delay",
                                            valueLabel = String.format(Locale.US, "%.1f s", config.autoZoomIdleResetSec),
                                            value = config.autoZoomIdleResetSec,
                                            range = 1.0f..8.0f,
                                            onValueChange = { onConfigChange(config.copy().apply { autoZoomIdleResetSec = it }) }
                                        )
                                        PrismToggleRow(
                                            title = "Follow Cursor While Zoomed",
                                            subtitle = "Smoothly pan viewport as cursor moves",
                                            checked = config.autoZoomFollowCursor,
                                            onCheckedChange = { onConfigChange(config.copy().apply { autoZoomFollowCursor = it }) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    4 -> {
                        item {
                            PrismPanel {
                                PrismSectionTitle("Live Draw & Annotations", "Real-time strokes + privacy blur from compact 2-row dock")
                                PrismToggleRow(
                                    title = "Enable Live Draw Tools",
                                    subtitle = "Draw pen, highlighter, arrow, rect, laser & blur boxes",
                                    checked = config.liveDrawEnabled,
                                    onCheckedChange = { onConfigChange(config.copy().apply { liveDrawEnabled = it }) }
                                )
                                AnimatedVisibility(
                                    visible = config.liveDrawEnabled,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut()
                                ) {
                                    Column {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            PrismOptionChip(
                                                label = "Pen",
                                                selected = config.defaultDrawTool == RecorderConfig.TOOL_PEN,
                                                onClick = { onConfigChange(config.copy().apply { defaultDrawTool = RecorderConfig.TOOL_PEN }) },
                                                modifier = Modifier.weight(1f)
                                            )
                                            PrismOptionChip(
                                                label = "Arrow",
                                                selected = config.defaultDrawTool == RecorderConfig.TOOL_ARROW,
                                                onClick = { onConfigChange(config.copy().apply { defaultDrawTool = RecorderConfig.TOOL_ARROW }) },
                                                modifier = Modifier.weight(1f)
                                            )
                                            PrismOptionChip(
                                                label = "Laser",
                                                selected = config.defaultDrawTool == RecorderConfig.TOOL_LASER,
                                                onClick = { onConfigChange(config.copy().apply { defaultDrawTool = RecorderConfig.TOOL_LASER }) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        PrismDivider()
                                        PrismSliderRow(
                                            title = "Stroke Width",
                                            valueLabel = "${config.drawStrokeWidthPx.roundToInt()} px",
                                            value = config.drawStrokeWidthPx,
                                            range = 4f..22f,
                                            onValueChange = { onConfigChange(config.copy().apply { drawStrokeWidthPx = it }) }
                                        )
                                        PrismSliderRow(
                                            title = "Laser Fade Duration",
                                            valueLabel = String.format(Locale.US, "%.1f s", config.laserFadeSec),
                                            value = config.laserFadeSec,
                                            range = 0.8f..5.0f,
                                            onValueChange = { onConfigChange(config.copy().apply { laserFadeSec = it }) }
                                        )
                                        PrismColorRow(
                                            title = "Ink Color",
                                            colors = listOf(0xFFFF521B.toInt(), 0xFFE5A00D.toInt(), 0xFF34C77B.toInt(), 0xFF38BDF8.toInt(), 0xFFFFFFFF.toInt()),
                                            selectedArgb = config.drawColorArgb,
                                            onSelect = { onConfigChange(config.copy().apply { drawColorArgb = it }) }
                                        )
                                    }
                                }
                            }
                        }
                        item {
                            PrismPanel {
                                PrismSectionTitle("Privacy & Telemetry", "Password shield & chapter markers")
                                PrismToggleRow(
                                    title = "Auto-Blur Password Fields",
                                    subtitle = "Pixelate password inputs via Accessibility",
                                    checked = config.autoBlurPasswords,
                                    onCheckedChange = { onConfigChange(config.copy().apply { autoBlurPasswords = it }) }
                                )
                                PrismToggleRow(
                                    title = "Save Telemetry Sidecar JSON",
                                    subtitle = "Store touch, zoom & bookmark timestamps for editor",
                                    checked = config.saveTelemetrySidecar,
                                    onCheckedChange = { onConfigChange(config.copy().apply { saveTelemetrySidecar = it }) }
                                )
                            }
                        }
                    }

                    5 -> {
                        item {
                            PrismPanel {
                                PrismSectionTitle("Studio Canvas Frame", "Optional rounded frame over gradient backdrop (OFF by default)")
                                PrismToggleRow(
                                    title = "Enable Studio Canvas",
                                    subtitle = "Adds padding, rounded corners & drop shadow around screen",
                                    checked = config.studioCanvasEnabled,
                                    onCheckedChange = { onConfigChange(config.copy().apply { studioCanvasEnabled = it }) }
                                )
                                AnimatedVisibility(
                                    visible = config.studioCanvasEnabled,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut()
                                ) {
                                    Column {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            PrismOptionChip(
                                                label = "Carbon",
                                                selected = config.studioCanvasTheme == 0,
                                                onClick = { onConfigChange(config.copy().apply { studioCanvasTheme = 0 }) },
                                                modifier = Modifier.weight(1f)
                                            )
                                            PrismOptionChip(
                                                label = "Deep Teal",
                                                selected = config.studioCanvasTheme == 1,
                                                onClick = { onConfigChange(config.copy().apply { studioCanvasTheme = 1 }) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            PrismOptionChip(
                                                label = "Terracotta",
                                                selected = config.studioCanvasTheme == 2,
                                                onClick = { onConfigChange(config.copy().apply { studioCanvasTheme = 2 }) },
                                                modifier = Modifier.weight(1f)
                                            )
                                            PrismOptionChip(
                                                label = "Warm Slate",
                                                selected = config.studioCanvasTheme == 3,
                                                onClick = { onConfigChange(config.copy().apply { studioCanvasTheme = 3 }) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        PrismDivider()
                                        PrismSliderRow(
                                            title = "Frame Padding",
                                            valueLabel = "${(config.studioCanvasPadding * 100).roundToInt()}%",
                                            value = config.studioCanvasPadding,
                                            range = 0.02f..0.14f,
                                            onValueChange = { onConfigChange(config.copy().apply { studioCanvasPadding = it }) }
                                        )
                                        PrismSliderRow(
                                            title = "Corner Radius",
                                            valueLabel = "${(config.studioCornerRadius * 1000).roundToInt()}",
                                            value = config.studioCornerRadius,
                                            range = 0.0f..0.06f,
                                            onValueChange = { onConfigChange(config.copy().apply { studioCornerRadius = it }) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

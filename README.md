# PrismRec Studio

Personal 1080p @ 60fps Android screen recorder built with **Java + C++ (NDK / OpenGL ES 3.0)** core engine and **Kotlin + Jetpack Compose** UI.

## Features (All Toggleable in Settings)
- **Persistent Smooth Mouse Cursor (C++ Spring Physics)**: Stays at your last touch position on release and smoothly glides like a desktop mouse to your next tap, with 4 SDF styles (macOS Arrow, Pointer, Focus Ring, Minimal Dot), click squish, ripple ring, and swipe motion trail.
- **Dual Touch Input Engine**: Zero-latency Shizuku `/dev/input` reader (`getevent -lt`) with automatic AccessibilityService fallback.
- **Smart Auto-Focus Zoom**: Smoothly zooms (1.25x–3.0x) and pans into active tap areas, follows the cursor, and auto-resets after idle timeout — plus manual live zoom toggle.
- **Live Draw & Privacy Blur**: Draggable floating pill with Pen, Highlighter, Arrow, Rectangle, Fade-out Laser Pointer, manual Privacy Blur box, and automatic password-field blur.
- **Studio Canvas Mode**: Optional rounded screen frame, padding, drop shadow, and gradient backdrop rendered directly in GPU shader.
- **1080p Hardware Encoding & Audio Mix**: `MediaCodec` H.264/HEVC up to 30 Mbps + dual-channel Internal Audio (`AudioPlaybackCapture`) & Mic mixer + `.prismrec.json` telemetry sidecar.

## Build on GitHub Actions
Push this repository to GitHub (`main` or `master`) or run **Actions → Build PrismRec APK → Run workflow**. Both `PrismRec-debug-apk` and `PrismRec-release-apk` will be uploaded as workflow artifacts.
# PrismRec

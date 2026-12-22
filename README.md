# SkyPilot — Skydive-Style Android AI Copilot

**SkyPilot** is a native Kotlin + Jetpack Compose Android app inspired by OpenAI's **ChatGPT Skydive** (Dec 2026). It lets an AI see your screen live, listen to your voice, draw glowing hints/arrows/notes on top of any app, and tap/swipe/type across Android — with instant Stop and Safety Review pauses.

## Features
- **Live Voice + Screen Mode (`Gemini Live`)**: Bidirectional WebSocket (`BidiGenerateContent`) streaming 16 kHz PCM microphone audio + ~1 FPS live JPEG screen frames with native 24 kHz audio replies and instant barge-in interruption.
- **Fast Vision Loop (`Gemini Vision`, `OpenAI Vision`, or Custom OpenAI-compatible Endpoint)**: Captures screenshot + compact normalized UI tree (`0..1000`), plans structured actions, executes with an animated **Ghost Cursor**, and speaks replies via TTS (supports Bengali `bn-BD` and English).
- **Act Mode vs Guide Mode**:
  - **Act Mode**: Taps, long-presses, swipes, types, launches apps, and navigates.
  - **Guide Mode**: Never touches the screen — only draws glowing circles, arrows, dashed highlight boxes, and text notes!
- **Floating Skydive Pill (`SkyPilotOverlayService`)**: Draggable dark-glass control bar with status dot, `ACT/GUIDE` toggle, `MIC` toggle, inline `TYPE` prompt bar, and one-tap red **`STOP`** button.
- **Human-in-the-Loop Safety Guard**: Pauses with an Approve/Cancel review card before sending messages, deleting data, payments, or uninstalling (English & Bengali keywords).
- **Privacy First**: Screenshots and microphone audio stream only in memory (never written to disk). API keys are encrypted locally using **Android Keystore AES-256-GCM**.
- **Built-in Demo Mode**: Test the overlay, ghost cursor, annotations, and safety review immediately without any API key!

## Download APK
- **[Download `SkyPilot-v1.0.0-debug.apk`](https://github.com/dinusamanta-debug/SkyPilot/raw/apk/SkyPilot-v1.0.0-debug.apk)** (`17 MB`, SHA-256: `77accd449015d7b19b2d1f6a8b2f33b6d9742219c148055a055d028cfcd9802c`)

## Setup on Android Phone
1. Download and install `SkyPilot-v1.0.0-debug.apk` on Android 8.0+ (Android 11+ recommended for live screenshot capture).
2. Open **SkyPilot** and grant:
   - **Accessibility Control** (*SkyPilot Screen Agent*)
   - **Screen Overlay** (*Display over other apps*)
   - **Microphone** & **Notifications**
3. Tap **Demo** to preview the overlay experience instantly.
4. Go to **Settings**, select your AI Engine (`Gemini Live`, `Gemini Vision`, `OpenAI Vision`, or `Custom Endpoint`), paste your API key (encrypted on-device), and tap **Start Live Overlay**!

## Build From Source
```bash
cd SkyPilot
gradle testDebugUnitTest assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`

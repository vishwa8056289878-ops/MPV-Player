<div align="center">

# 🌌 NeonGlass MPV

### Advanced 4K 10-Bit HEVC / HDR Video Player & Offline Audio-to-Tamil AI Translator

![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B%20(arm64--v8a)-00F5FF?style=for-the-badge&logo=android&logoColor=black)
![Engine](https://img.shields.io/badge/Engine-libmpv%20%2B%20FFmpeg-FF00E5?style=for-the-badge&logo=mpv&logoColor=white)
![UI](https://img.shields.io/badge/UI-Jetpack%20Compose%20Glass--Neon-101828?style=for-the-badge&logo=jetpackcompose&logoColor=00F5FF)
![AI](https://img.shields.io/badge/Offline%20AI-Whisper%20INT8%20%E2%86%92%20Tamil-7B2CBF?style=for-the-badge&logo=onnx&logoColor=white)
![Build](https://img.shields.io/badge/Build-100%25%20GitHub%20Actions-00C853?style=for-the-badge&logo=githubactions&logoColor=white)

**Built for smooth 4K HEVC 10-bit / HDR playback on Redmi Note 13 5G (MediaTek Dimensity 6080) with zero local Android Studio setup.**

</div>

---

> [!NOTE]
> **100% Cloud-Built Repository:** You do not need Android Studio, Gradle, or heavy AI models on your PC. GitHub Actions automatically fetches `libmpv`, `sherpa-onnx`, and the quantized **Whisper Tiny INT8 (~75 MB)** model in the cloud and bundles everything into a ready-to-install `arm64-v8a` APK.

---

## 🎨 Glass-Neon UI Colour Palette (Colour Boxes)

All translucent glass panels, glowing borders, and Tamil subtitle overlays use the following colour system defined in `GlassNeonTheme.kt`:

| Colour Box | Role | Hex Code | Usage in App |
| :--- | :--- | :--- | :--- |
| ![Neon Cyan](https://img.shields.io/badge/%20%20%20%20%20%20%20%20%20%20%20%20-00F5FF?style=for-the-badge) | **Neon Cyan** | `#00F5FF` | Primary glow borders, Play/Pause icon, live Tamil subtitle text, speed slider |
| ![Neon Magenta](https://img.shields.io/badge/%20%20%20%20%20%20%20%20%20%20%20%20-FF00E5?style=for-the-badge) | **Neon Magenta** | `#FF00E5` | Gradient border accent, Advanced Settings icon, Offline Tamil AI trigger |
| ![Glass Dark](https://img.shields.io/badge/%20%20%20%20%20%20%20%20%20%20%20%20-0D111C?style=for-the-badge) | **Glass Dark Base** | `#0D111C` | Translucent frosted overlay backdrop (`60%` alpha `#990D111C`) |
| ![Deep Slate](https://img.shields.io/badge/%20%20%20%20%20%20%20%20%20%20%20%20-101828?style=for-the-badge) | **Glass Gradient Start** | `#101828` | Top-left frosted card tint (`70%` alpha `#B3101828`) |
| ![Deep Violet](https://img.shields.io/badge/%20%20%20%20%20%20%20%20%20%20%20%20-1A1033?style=for-the-badge) | **Glass Gradient End** | `#1A1033` | Bottom-right frosted card tint (`53%` alpha `#881A1033`) |
| ![AMOLED Black](https://img.shields.io/badge/%20%20%20%20%20%20%20%20%20%20%20%20-000000?style=for-the-badge) | **AMOLED Pure Black** | `#000000` | Fullscreen letterbox canvas for 10-bit AMOLED displays |

---

## ✨ Features

### 🎬 Playback & Video Engine (`libmpv`)
- **Full Format Support:** Plays MKV, MP4, WebM, AVI, TS, 4K H.265/HEVC (8-bit & 10-bit), H.264, VP9, and AV1.
- **HDR & Tone-Mapping:** Configured with `bt.2446a` tone-mapping and `hdr-compute-peak=no` for clean HDR10 / Dolby Vision P8.1 colour reproduction without crushed shadows.
- **Hardware + Software Decoding:** Instant toggle between **MediaCodec (`hwdec=mediacodec`)** and **Software (`hwdec=no`)** decoding inside the player.
- **Multi-Track Control:** One-tap cycling for embedded audio tracks and styled ASS/SRT/PGS subtitles (`libass`).
- **Variable Playback Speed:** Smooth `0.50x` to `2.50x` speed slider with pitch-corrected audio (`audiotrack`).
- **Live `mpv.conf` Editor:** Paste or tweak custom `mpv.conf` parameters directly inside the Glass-Neon settings drawer.

### 🗣️ Offline Audio-to-Tamil AI Pipeline
- **100% On-Device Speech Recognition:** Extracts 16 kHz mono PCM audio from the video via Android `MediaExtractor` + `MediaCodec` and transcribes it offline using **Whisper Tiny INT8** (`sherpa-onnx`).
- **Offline Tamil Translation:** Converts recognised dialogue into Tamil (`தமிழ்`) subtitles rendered on a floating Neon Cyan glass pill.
- **Optional Tamil Voice Dubbing:** Toggleable **Android Offline Tamil TTS (`ta-IN`)** to speak translated lines aloud.

> [!TIP]
> **Best 4K Performance:** On the Redmi Note 13 5G (MediaTek Dimensity 6080), keep **HW Decode (MediaCodec)** enabled for 4K HEVC playback. If a high-bitrate 4K 10-bit file stutters while running the offline AI translator simultaneously, switch `hwdec` to `no` or translate scenes in short chunks to avoid thermal throttling.

---

## 🏗️ Architecture & Tech Stack

| Layer | Component | Purpose |
| :--- | :--- | :--- |
| **Video Core** | `io.github.midasvo:libmpv:1.5.1` | Native `mpv`, `FFmpeg`, `libplacebo`, and `libass` Android AAR |
| **UI Framework** | Jetpack Compose + Material 3 | Hardware-accelerated Glass-Neon overlays and settings drawer |
| **Speech-to-Text (ASR)** | `sherpa-onnx` + Whisper Tiny INT8 | Bundled offline speech recognition in `app/src/main/assets/models/` |
| **Translator** | Google ML Kit Translate (`en` → `ta`) | Fast on-device English-to-Tamil translation |
| **Voice Dubbing** | Android `TextToSpeech` (`ta-IN`) | System offline Tamil voice synthesis |
| **CI/CD Cloud Build** | GitHub Actions (`ubuntu-latest`) | Downloads AAR + ONNX weights and builds `arm64-v8a` APK |

---

## ⚙️ Default `mpv.conf` Tuning (Redmi Note 13 5G)

Pre-loaded inside `MpvEngine.kt` for smooth A/V sync on 6.67" 10-bit FHD+ AMOLED screens:

```ini
vo=gpu
gpu-context=android
opengl-es=yes
hwdec=mediacodec
# hwdec=mediacodec-copy
hwdec-codecs=h264,hevc,vp8,vp9,av1
ao=audiotrack
video-sync=audio
framedrop=decoder+vo
tone-mapping=bt.2446a
hdr-compute-peak=no
target-trc=auto
cache=yes
demuxer-max-bytes=150MiB
demuxer-max-back-bytes=55MiB
```

---

## 📂 Repository Structure

```text
NeonGlassMPV/
├── .github/
│   └── workflows/
│       └── build-apk.yml              # Cloud build + auto-downloads Sherpa-ONNX & Whisper INT8
├── app/
│   ├── build.gradle.kts               # Dependencies, arm64-v8a ABI filter, noCompress for ONNX
│   └── src/main/
│       ├── AndroidManifest.xml        # Storage/video permissions + File Manager VIEW intent
│       └── java/com/neonglass/player/
│           ├── MainActivity.kt        # Jetpack Compose Glass-Neon UI & controls
│           ├── MpvEngine.kt           # libmpv wrapper + 4K HEVC/HDR config
│           ├── OfflineTamilPipeline.kt# MediaCodec PCM extractor + Whisper + Tamil Translator/TTS
│           └── GlassNeonTheme.kt      # Neon Cyan / Magenta glassmorphic modifiers
├── build.gradle.kts                   # Root Gradle plugins
├── gradle.properties                  # JVM memory & AndroidX flags
├── settings.gradle.kts                # Maven repositories
└── README.md                          # Project documentation
```

---

## 🚀 How to Build the APK (100% on GitHub)

> [!IMPORTANT]
> **Do not upload `.onnx` or `.aar` files manually.** GitHub blocks files larger than 100 MB on normal pushes. The workflow file `.github/workflows/build-apk.yml` automatically downloads the AI models directly onto GitHub's cloud runner during the build.

1. **Create a Repository:** Open GitHub and create a new repository named `NeonGlassMPV`.
2. **Add Project Files:** Use **Add file → Create new file** to add all source and Gradle files using their exact folder paths shown in [Repository Structure](#-repository-structure).
3. **Run Cloud Build:**
   - Open the **Actions** tab in your repository.
   - Select **Build NeonGlassMPV APK (Cloud + Bundled AI Model)**.
   - Click **Run workflow** (or push any commit to `main`).
4. **Download & Install APK:**
   - Wait ~4–6 minutes for the workflow to turn green.
   - Scroll to the **Artifacts** section at the bottom of the run.
   - Download `NeonGlassMPV-arm64-v8a.zip`, extract the `.apk` on your Redmi Note 13 5G, and install it.

---

## ⚠️ Permissions & First-Time Setup

> [!WARNING]
> **First-Launch Tamil Pack Cache:** Whisper Tiny INT8 is 100% bundled inside the APK and works offline immediately. However, ML Kit's **~30 MB Tamil translation dictionary** downloads once on first launch when connected to Wi-Fi/mobile data, after which translation runs **100% offline forever**.

> [!CAUTION]
> **Install from Unknown Sources:** Because this APK is built directly from your own GitHub Actions workflow (debug-signed), MIUI / HyperOS will prompt you to allow **"Install unknown apps"** for your browser or File Manager before installation completes.

### Enabling Offline Tamil Voice Dubbing (Optional)
1. On your Redmi Note 13 5G, go to **Settings → Additional Settings → Languages & Input → Text-to-speech output**.
2. Tap the gear icon next to **Speech Recognition and Synthesis from Google** → **Install voice data**.
3. Select **Tamil (India)** and download the offline voice pack.

---

## 🛠️ Troubleshooting

| Issue | Fix |
| :--- | :--- |
| **4K HEVC stutters or audio drifts** | Open the Neon Settings drawer (⚙️) and toggle **HW Decode (MediaCodec)** off (`hwdec=no`) or keep `framedrop=decoder+vo` active. |
| **APK won't install ("App not installed")** | Uninstall any older version signed with a different debug key first, and ensure at least `500 MB` free storage. |
| **Tamil subtitles say "Enable Wi-Fi once"** | Connect to the internet for 15 seconds while the app is open so the 30 MB ML Kit Tamil language pack finishes caching locally. |
| **GitHub Actions build fails on AAR download** | Re-run the workflow—GitHub API rate limits on unauthenticated `curl` calls occasionally reset after a few minutes. |

---

## 📜 Credits & Open-Source Libraries

- **[mpv](https://mpv.io/) & [libmpv Android](https://github.com/midasvo/libmpv-android)** — Core media playback engine
- **[k2-fsa/sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx)** — On-device ONNX Runtime speech recognition
- **[OpenAI Whisper](https://github.com/openai/whisper)** — Multilingual speech-to-text model (Tiny INT8)
- **[Google ML Kit Translate](https://developers.google.com/ml-kit/language/translation)** — On-device Tamil translation

---

<div align="center">
Made with ⚡ for smooth 4K HEVC & Offline Tamil AI playback on Android
</div>

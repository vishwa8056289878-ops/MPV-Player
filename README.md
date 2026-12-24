<div align="center">

# NeonGlass MPV

**An advanced, Glassmorphism + Neon UI Android video player powered by `libmpv` with 100% offline Audio-to-Tamil subtitle translation.**

![Platform](https://img.shields.io/badge/Platform-Android%20(arm64--v8a)-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![Min SDK](https://img.shields.io/badge/Min%20SDK-26%20(Android%208.0+)-00F0FF?style=for-the-badge)
![Engine](https://img.shields.io/badge/Engine-libmpv%20%2B%20FFmpeg-6A0DAD?style=for-the-badge)
![Offline AI](https://img.shields.io/badge/Offline%20AI-Whisper.cpp%20%2B%20ML%20Kit-FF00E5?style=for-the-badge)
![Build](https://img.shields.io/badge/Build-GitHub%20Actions-2088FF?style=for-the-badge&logo=githubactions&logoColor=white)

</div>

---

## Description

**NeonGlass MPV** is a native Android video player designed for high-bitrate **4K HEVC 10-bit and HDR** playback wrapped in a sleek, translucent **Glassmorphism Neon HUD**. 

Built on the same `libmpv` core as *mpv-android*, it is pre-tuned for smooth playback and tight A/V synchronization on mid-range 5G devices (such as the **Redmi Note 13 5G / Dimensity 6080**), featuring automatic hardware-to-software decoding fallback, HDR tone-mapping, and an **offline AI pipeline** that transcribes movie audio and translates it into synced **Tamil (`.srt`) subtitles** without needing an internet connection.

---

## Languages & Tech Stack

### Languages Used
![Kotlin](https://img.shields.io/badge/Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![XML](https://img.shields.io/badge/XML-FF6600?style=for-the-badge&logo=xml&logoColor=white)
![Gradle Kotlin DSL](https://img.shields.io/badge/Gradle%20(KTS)-02303A?style=for-the-badge&logo=gradle&logoColor=white)
![YAML](https://img.shields.io/badge/YAML%20(CI/CD)-CB171E?style=for-the-badge&logo=yaml&logoColor=white)
![C++](https://img.shields.io/badge/C%2B%2B%20(Native%20JNI)-00599C?style=for-the-badge&logo=cplusplus&logoColor=white)

### Core Libraries & Frameworks
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)
![Material 3](https://img.shields.io/badge/Material%203-757575?style=for-the-badge&logo=materialdesign&logoColor=white)
![libmpv](https://img.shields.io/badge/libmpv-4B0082?style=for-the-badge)
![Whisper.cpp](https://img.shields.io/badge/whisper.cpp-10A37F?style=for-the-badge)
![Google ML Kit](https://img.shields.io/badge/Google%20ML%20Kit-4285F4?style=for-the-badge&logo=google&logoColor=white)

---

## Key Features

* **Glassmorphism Neon UI:** Frosted dark glass control panels with cyan (`#00F0FF`) and magenta (`#FF00E5`) neon borders that auto-hide on tap.
* **4K HEVC 10-Bit & HDR Ready:** Pre-configured `libmpv` engine with `gpu` + `opengl-es`, `hable` tone-mapping, `hdr-compute-peak=no`, and `mediacodec` fallback to prevent stuttering.
* **Smart Caching & A/V Sync:** 150 MiB forward cache, 55 MiB back cache, `video-sync=audio`, and `framedrop=decoder+vo` for heavy 4K MKV files.
* **100% Offline Tamil Audio Translator:** Uses on-device `whisper.cpp` to analyze and transcribe spoken audio (any language) and **Google ML Kit** to translate it offline into a synced Tamil `.srt` subtitle track.
* **Advanced Player Controls:**
  * Live Hardware/Software decoder toggle (`mediacodec` / `no`)
  * Variable playback speed (`1.0x` to `2.0x`)
  * Aspect ratio override (`16:9`, `Original`)
  * Multi-audio & subtitle track cycling
  * Picture-in-Picture (PiP) support
* **Zero-Setup Cloud Builds:** Push your code to GitHub and automatically compile an `arm64-v8a` APK via GitHub Actions.

---

## Project Structure

```text
NeonGlassMPV/
├── .github/
│   └── workflows/
│       └── build-apk.yml              # GitHub Actions workflow to build APK
├── app/
│   ├── build.gradle.kts               # App dependencies (libmpv, whisper, ML Kit)
│   └── src/main/
│       ├── AndroidManifest.xml        # Permissions & PiP configuration
│       └── java/com/neonglass/player/
│           ├── MainActivity.kt        # Compose UI, HUD, & player controls
│           ├── MpvEngine.kt           # libmpv 4K HEVC/HDR configuration
│           ├── OfflineTamilTranslator.kt # Whisper + ML Kit offline pipeline
│           └── NeonGlassTheme.kt      # Glassmorphism & neon styling modifiers
├── build.gradle.kts
├── gradle.properties
└── settings.gradle.kts

<div align="center">

# NeonGlass MPV (Pure Video Player Edition)

### Full-Featured 4K 10-Bit HEVC / HDR Video Player with Glass-Neon UI

![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B%20(arm64--v8a)-00F5FF?style=for-the-badge)
![Engine](https://img.shields.io/badge/Engine-libmpv%20%2B%20FFmpeg%20%2B%20libass-FF00E5?style=for-the-badge)
![Build](https://img.shields.io/badge/Build-GitHub%20Actions-00C853?style=for-the-badge)

</div>

> [!IMPORTANT]
> **Upgrading from the older AI/Dubbing build?** Delete `app/src/main/java/com/neonglass/player/OfflineTamilPipeline.kt` from your GitHub repo so Gradle compiles cleanly without `sherpa-onnx` or ML Kit.

## Glass-Neon Colour Palette

| Colour Box | Role | Hex Code | Usage |
| :--- | :--- | :--- | :--- |
| ![Neon Cyan](https://img.shields.io/badge/%20%20%20%20%20%20%20%20%20%20-00F5FF?style=for-the-badge) | Neon Cyan | `#00F5FF` | Primary borders, seekbar, active track highlights |
| ![Neon Magenta](https://img.shields.io/badge/%20%20%20%20%20%20%20%20%20%20-FF00E5?style=for-the-badge) | Neon Magenta | `#FF00E5` | Gradient borders, 4K badges, Settings/Subtitles controls |
| ![Glass Dark](https://img.shields.io/badge/%20%20%20%20%20%20%20%20%20%20-0D111C?style=for-the-badge) | Glass Dark | `#0D111C` | Translucent frosted overlay panels |
| ![AMOLED Black](https://img.shields.io/badge/%20%20%20%20%20%20%20%20%20%20-000000?style=for-the-badge) | Pure Black | `#000000` | AMOLED fullscreen canvas |

## Key Features
- **Zero AI bloat:** No Whisper, Sherpa-ONNX, TTS, or ML Kit downloads—builds fast in GitHub Actions (~2 min).
- **Fixed thin & joined subtitles:** `sub-bold=yes`, `sub-spacing=1.5`, `sub-border-size=3.2`, `sub-shadow-offset=1.5`, `sub-ass-override=force`, `embeddedfonts=no`, and live font/colour/spacing/margin controls plus external `.srt`/`.ass`/`.vtt` loading.
- **Media Library:** Folder & All Videos tabs, real thumbnails, search, sort (Date/Name/Size/Duration), list/grid toggle, hide/show folders, resume progress bars, Last Played marker, Floating Play Button, and HTTP/HLS Network Stream URL player.
- **4K HEVC / HDR Engine:** Presets (`Balanced 4K HDR`, `Ultra Cache 4K`, `CPU Fallback`), `hwdec` / `vo` / tone-mapping / cache / frame-drop controls, Stereo Downmix, Audio/Sub delay, Software Volume Boost up to 200%, Video Equalizer, A-B Loop, Chapters, Aspect Ratio, Rotation, PiP mini-player, Live Stats overlay, and persistent `mpv.conf` editor.
- **Touch Gestures:** Left vertical swipe = Brightness, Right vertical swipe = Volume, Horizontal swipe = Seek, Double-tap Left/Right = ±10s Seek, Double-tap Center = Play/Pause, Screen Lock.

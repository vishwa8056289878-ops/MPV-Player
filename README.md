<div align="center">

# NeonGlass MPV

### 4K 10-Bit HEVC / HDR Video Player for Android with Glass-Neon UI

![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B%20(arm64--v8a)-00F5FF?style=for-the-badge)
![Engine](https://img.shields.io/badge/Engine-libmpv%20%2B%20FFmpeg%20%2B%20libass-FF00E5?style=for-the-badge)
![Build](https://img.shields.io/badge/Build-GitHub%20Actions-00C853?style=for-the-badge)

</div>

---

## Application Overview

**NeonGlass MPV** is a dedicated Android video player designed for local media playback and direct network streaming. Powered by **libmpv**, **FFmpeg**, and **libass**, it pairs granular 4K 10-bit HEVC/HDR playback controls with an AMOLED-first interface built from translucent frosted overlays and neon accents.

The application focuses exclusively on playback performance, accurate subtitle rendering, local media organisation, and user-configurable engine tuning, with lightweight automated builds via GitHub Actions (typically around **2 minutes**).

## Design System & Colour Palette

The interface uses high-contrast neon controls layered over deep dark surfaces to maintain clarity in dimly lit viewing environments and conserve power on AMOLED displays.

| Colour Swatch | Name | Hex Code | Interface Usage |
| :--- | :--- | :--- | :--- |
| ![Neon Cyan](https://img.shields.io/badge/%20%20%20%20%20%20%20%20%20%20-00F5FF?style=for-the-badge) | **Neon Cyan** | `#00F5FF` | Primary borders, seekbar, active track highlights |
| ![Neon Magenta](https://img.shields.io/badge/%20%20%20%20%20%20%20%20%20%20-FF00E5?style=for-the-badge) | **Neon Magenta** | `#FF00E5` | Gradient borders, 4K badges, Settings and Subtitles controls |
| ![Glass Dark](https://img.shields.io/badge/%20%20%20%20%20%20%20%20%20%20-0D111C?style=for-the-badge) | **Glass Dark** | `#0D111C` | Translucent frosted overlay panels |
| ![AMOLED Black](https://img.shields.io/badge/%20%20%20%20%20%20%20%20%20%20-000000?style=for-the-badge) | **Pure Black** | `#000000` | AMOLED fullscreen playback canvas |

## Technical Architecture

| Component | Details |
| :--- | :--- |
| **Target Platform** | Android 8.0 (API 26) or newer |
| **CPU Architecture** | `arm64-v8a` |
| **Media Core** | `libmpv` playback engine |
| **Decoding & Demuxing** | `FFmpeg` (hardware and software decoding paths) |
| **Subtitle Renderer** | `libass` with full style override controls |
| **Continuous Integration** | GitHub Actions (~2-minute typical build time) |

## Core Features

### 1. 4K 10-Bit HEVC / HDR Playback Engine
NeonGlass MPV provides three ready-made playback profiles alongside direct access to underlying `mpv` parameters:

| Preset | Purpose |
| :--- | :--- |
| **Balanced 4K HDR** | Standard configuration balancing visual fidelity and smooth playback for local 4K HDR files |
| **Ultra Cache 4K** | Expanded buffering profile suited for high-bitrate video files and remote streams |
| **CPU Fallback** | Software decoding fallback for streams or encodes incompatible with device hardware decoders |

- **Configurable Pipeline Options:** Direct controls for hardware decoding (`hwdec`), video output (`vo`), HDR tone-mapping, cache size, and frame-drop behaviour.
- **Persistent `mpv.conf` Editor:** In-app configuration editor allowing custom `mpv` parameters to be edited, saved, and retained across sessions.
- **Playback Utilities:** A-B Loop, chapter navigation, aspect ratio switching, manual screen rotation, Picture-in-Picture (PiP) mini-player, and a **Live Stats** overlay displaying real-time decoding and rendering telemetry.

### 2. Audio & Video Controls
- **Software Volume Boost:** Amplification up to **200%** for low-volume recordings.
- **Stereo Downmix:** Converts multi-channel audio tracks to balanced stereo output for mobile speakers and earphones.
- **Synchronisation Controls:** Independent adjustments for **Audio Delay** and **Subtitle Delay**.
- **Video Equaliser:** Real-time picture parameter tuning during playback.

### 3. Subtitle Engine & Customisation
To ensure subtitles remain legible across varied video backgrounds and prevent thin or cramped character spacing, the application applies enhanced `libass` defaults out of the box:

```ini
sub-bold=yes
sub-spacing=1.5
sub-border-size=3.2
sub-shadow-offset=1.5
sub-ass-override=force
embeddedfonts=no
```

| Configuration Flag | Effect |
| :--- | :--- |
| `sub-bold=yes` | Increases font weight for clearer readability |
| `sub-spacing=1.5` | Expands horizontal spacing in scaled pixels to avoid crowded or joined characters |
| `sub-border-size=3.2` | Thickens the text outline for contrast over complex scenes |
| `sub-shadow-offset=1.5` | Applies a shadow displacement in scaled pixels for added separation |
| `sub-ass-override=force` | Enforces user-defined styling over embedded SSA/ASS script formatting |
| `embeddedfonts=no` | Disables fonts embedded inside Matroska containers and ASS scripts |

- **Live Style Controls:** Adjust font, colour, spacing, and margins in real time during playback.
- **External Subtitles:** Load `.srt`, `.ass`, and `.vtt` subtitle files alongside embedded tracks.

### 4. Media Library & Network Streaming
- **Library Views:** Dedicated **Folder** and **All Videos** tabs with generated video thumbnails.
- **Search & Sorting:** Integrated search bar with sorting by **Date**, **Name**, **Size**, and **Duration**.
- **Display & Visibility:** Switch between List and Grid layouts and hide or show individual folders.
- **Playback Continuity:** Inline resume progress bars, a **Last Played** indicator, and a **Floating Play Button** for immediate resumption.
- **Network Stream Player:** Direct URL playback for **HTTP** and **HLS** streams.

## Touch Gestures

| Gesture | Action |
| :--- | :--- |
| **Vertical Swipe (Left Half)** | Adjust screen brightness |
| **Vertical Swipe (Right Half)** | Adjust audio volume |
| **Horizontal Swipe** | Seek forward or backward |
| **Double-Tap (Left / Right)** | Jump `-10s` or `+10s` |
| **Double-Tap (Centre)** | Toggle Play / Pause |
| **Screen Lock Control** | Lock on-screen touch input to prevent accidental touches |

## Build & Installation

1. Push or fork the repository on GitHub.
2. Navigate to the **Actions** tab and trigger the build workflow.
3. Wait for compilation to complete (typically around **2 minutes**).
4. Download the generated APK from the workflow **Artifacts** section and install it on an Android 8.0+ (`arm64-v8a`) device.

## Configuration Notes

Custom parameters added through the in-app `mpv.conf` editor persist across application restarts. Retain the six default subtitle properties listed above to preserve bold, well-spaced subtitle rendering. If playback issues occur with a specific video encoding, switch to the **CPU Fallback** preset or adjust `hwdec`, `vo`, and frame-drop controls manually.

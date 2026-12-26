# ViralCut Studio

**ViralCut Studio** is a hardware-accelerated Android video studio built with **Kotlin**, **Jetpack Compose (Material 3)**, and **AndroidX Media3 (`ExoPlayer` + `Transformer`)**. It is designed to cut, format, caption, voice-over, and batch-export viral **9:16** and **16:9** videos directly from massive 1–4 GB source videos or multi-clip folders—without duplicating files in internal storage.

---

## Core Architecture & Key Capabilities

1. **Zero-Copy SAF Long-Video & Bulk Reference Vault**
   - Uses Android **Storage Access Framework (SAF)** with persistent URI read permissions (`OpenDocument`, `OpenMultipleDocuments`, and `OpenDocumentTree`).
   - Source `.mp4` battles, full movies, clip folders, BGM, SFX, and `.jpg`/`.png`/`.webp` explainer images stay in place—zero copying into `filesDir` (image dimensions are read lazily via `inJustDecodeBounds`).
   - JSON scripts can reference clips, audio, and popup images purely by filename (e.g., `"media": "pool_clip.mp4"`, `"bgm": "phonk_beat.mp3"`, `"sfx": "bruh.mp3"`, `"popup_img": "reference.png"`), and the Vault auto-resolves them with dedicated `Video / Audio / Image` filter chips and missing-media warnings.

2. **60fps WYSIWYG Compose Preview = Final Media3 Export**
   - Both the interactive **Sync & Preview** stage and **Media3 `Transformer`** hardware encoder share the same deterministic renderer (`ViralCutCanvasDrawer`), with preallocated paints/rectangles and `EmojiRunSplitter` run separation so `Paint.Style.STROKE` outlines never turn color emojis (`💀🔥✅❌`) into black silhouettes.

3. **Offline 48kHz Stereo PCM Audio Pre-Mixer (`OfflineAudioPreMixer`)**
   - Normalizes and pre-mixes multi-rate tracks (22.05 kHz / 44.1 kHz ElevenLabs TTS, Freesound MP3/WAV SFX, looped BGM, and clipped video audio) into a single **48,000 Hz stereo 16-bit RIFF WAV** master track before Media3 muxing, complete with 25 ms ramped ducking envelopes and soft limiting—preventing sample-rate drift and desync on long exports.

4. **Single-Key ElevenLabs TTS + `-42 dBFS` Silence Trimmer**
   - Configure one ElevenLabs API key, Voice ID, Model ID, speed, and custom pronunciation dictionary in **Settings** (stored locally in DataStore; zero hardcoded keys).
   - Generated audio is cached by SHA-256 hash and automatically stripped of leading/trailing dead air below `-42 dBFS` (preserving a crisp `60 ms` pad) via `TtsSilenceTrimmer`.

5. **3-Layer Freesound CC0 SFX Engine (`FreesoundSfxRepository`)**
   - Scenes and ranking clips support named SFX cues (`WHOOSH_CUT`, `POP_CALLOUT`, `DING_SUCCESS`, `BUZZ_ERROR`, `SUB_BASS_IMPACT`, `HEARTBEAT_THUMP`, `TENSION_RISER`, `DRAMATIC_BOOM`), custom search queries, or Vault filenames.
   - Resolution order:
     1. **Zero-Copy Media Vault** exact/case-insensitive filename match
     2. **Freesound API v2 (CC0)** cached MP3 preview (when an optional Freesound key is entered in Settings)
     3. **Offline Procedural PCM Synth** fallback so SFX never fail offline

6. **Foreground Batch Export, Thermal Guard & `.SRT` Sidecars**
   - `ExportForegroundService` renders single cuts or a full Batch Queue sequentially (`8 / 12 / 16 Mbps`, `30 / 60 fps`) into `Movies/ViralCutStudio`, cleans up temporary pre-mix WAVs cleanly, cools down between clips when device thermal status reaches `MODERATE`/`SEVERE`, and optionally exports matching `.srt` subtitle files to `Downloads/ViralCutStudio`.

---

## The 4 Studio Modes

### 1. Rhyme Check Mode (`rhyme_check`)
- **True 3-Layer 1080×1920 Stack**:
  - **Layer 1 (Header + Lyric Card, `48%–56%`, default `54%`)**: Full-verse accumulating rhyme card (Paper-Gray `#EAEAEA` or Dark Studio `#141821`) with extra intra-line vertical clearance so wrapped highlight pills never touch.
  - **Layer 2 (Middle Explainer Band, `240px`)**: Dedicated non-overlapping band directly above the video displaying large `PUNCHLINE EXPLAINER` cards (`160×160` Vault thumbnail + bold title + 2–3 line subtitle, or full-width text when `popup_img` is blank) with `180 ms` slide/fade transitions, or a minimal progress/page/emcee strip when idle.
  - **Layer 3 (Bottom Video Viewport, `~33.5%`)**: Unobscured 16:9 FlipTop/MV video framing with zoom and X/Y pan, matched 1:1 between Compose Preview and Media3 export.
- **Readable Lyric Flow & Focus**: Active-Bar Focus Dimming (`100%` active + accent bar, `85%` finished, `45%` upcoming), separate intra-line vs inter-bar spacing, orphan-word wrapping protection, live `MULTI X/Y` counter pill, and `Page X/Y` indicator.
- **Unbroken Multi-Color Syllables**: Supports `[1@0.95]la[/1][2@1.10]wa[/2]` syllable tags inside a single word without breaking kerning or wrapping mid-word, across 12 color groups.
- **Tap-to-Sync & Page Shift**: Play at `0.5×`, `0.75×`, or `1.0×`, stamp whole bars or tagged syllables, shift an entire page `±200 ms`, nudge lines `±100 ms`, or swap in replacement audio / optional ElevenLabs intro TTS.

### 2. Movie Recap Mode (`movie_recap`)
- Muted auto-cut scenes from long source videos in `9:16` vertical or `16:9` widescreen (`Center-Crop` or `Letterbox Dark`).
- Per-scene **ElevenLabs TTS** synthesis with auto-fit timing (`TRIM` clip end or `SPEED` `0.85×–1.20×`), monetization length warning (`> 6s`), `RecapColorPreset` (`CLEAN`, `CINEMATIC_WARM`, `NOIR`), looped BGM (`0%–40%`), per-scene SFX cues + offset, and proportional timed bottom captions.

### 3. Viral Ranking Mode (`ranking`)
- **Exact 9:16 Formula**: Solid `#000000` top bar (`Y = 0..350px`) featuring a centered 2-line multi-color title (`[#FACC15]Football[/] [#EF4444]Moments[/] 💀`), plus an `81.77%` bottom video viewport with per-clip `zoom` and `offset_y`.
- **Two Overlay Styles**:
  - `SIDE_LIST`: Left-aligned heavy-stroke slots (`1..10`) with progressive reveal + optional `0.6s` center pop callout on each cut transition.
  - `LEVEL_CALLOUT`: Floating corner rank pill callout (`#1`, `#2`, etc.).
- **Orders & Transitions**: Supports `Top Down (1 → N)`, `Countdown (N → 1)`, and `Blind / Custom` (`CUSTOM_ORDER`) array playback, configurable `flash_ms` black-flash cuts, `Clips from Vault` batch clip importer, per-clip volume, BGM, TTS commentary (`Duck` or `Intro Hold`), and SFX cues.

### 4. Reaction Mode (`reaction`)
- Dual Zero-Copy SAF video inputs (`Source` + `Reactor`) synced with an adjustable `reactor_start_ms` offset (`±100 ms` / `±500 ms` nudge).
- **Split-Screen** (`0.40–0.60` ratio, Top/Bottom swap, multi-color hook banner) or **Picture-in-Picture** (`25%–45%` scale in any of the 4 corners), with independent `zoom`, `offset_y`, and `Source / Reactor` audio mixer sliders.

---

## How the App Works (5-Tab Workflow)

| Tab | Purpose |
| :--- | :--- |
| **Studio** | Pick active Mode, apply 1-tap Brand Presets or save Drafts, manage the Zero-Copy Vault (`Video / Audio / Image` files or folders), set source video/clip ranges/framing/BGM/SFX, and edit JSON scripts with 1-tap **Import / Paste / Copy / Clear (with Undo)** or add cuts to the Batch Queue. |
| **Preview** | Interactive 60fps 9:16 / 16:9 stage synced with Media3 `ExoPlayer`. Edit bars, Tap-to-Sync, or shift an entire page `±200 ms` (`Rhyme Check`), generate & preview TTS scenes (`Movie Recap`), edit rank commentary & SFX (`Ranking`), or nudge dual-video sync & audio balance (`Reaction`). |
| **Export** | Configure bitrate (`8M / 12M / 16M`), frame rate (`30 / 60 fps`), `.SRT` subtitle export toggle, run single export or process the Batch Queue with live progress & diagnostic log. |
| **Videos** | Browse, play/share, or delete exported MP4 files saved in `Movies/ViralCutStudio`. |
| **Settings** | Configure ElevenLabs API key/voice/model/speed/pronunciation dictionary, optional Freesound API key & SFX disk cache cleanup, Channel Brand Presets CRUD, and default export preferences. |

---

## Building on GitHub Actions

This repository includes `.github/workflows/android-build.yml`, configured for **JDK 21**, **Gradle 9.3.1**, **AGP 9.1.1**, and **compileSdk 37**.

### Automatic Debug APK & Unit Tests
Every `push` or `pull_request` to `main` / `master` (or manual **Run workflow** in the GitHub Actions tab):
1. Restores `.env` from `.env.example` and decodes `debug.keystore.base64` into `debug.keystore` (ignored by git).
2. Runs all JVM & Robolectric unit tests (`./gradlew testDebugUnitTest`).
3. Builds the installable Debug APK (`./gradlew assembleDebug`).
4. Uploads the APK as an Action Artifact named **`ViralCut-Studio-debug-apk`**.

### Optional Signed Release APK & AAB
To build a Play-ready Release APK + AAB from GitHub Actions (either via **Actions → Run workflow → `build_release: true`** or by pushing a `v*` tag like `v1.0.0`), add these three **Repository Secrets** in **Settings → Secrets and variables → Actions**:
- `RELEASE_KEYSTORE_BASE64`: Base64-encoded `.jks` upload keystore (`base64 -w 0 my-upload-key.jks`) using alias `upload`
- `STORE_PASSWORD`: Keystore store password
- `KEY_PASSWORD`: Key password for the `upload` alias

Artifacts are uploaded under **`ViralCut-Studio-release`** (`app-release.apk` and `app-release.aab`).

### Local CLI Build
```bash
# Restore debug keystore once (if building locally from a fresh clone)
base64 -d debug.keystore.base64 > debug.keystore

# Run Robolectric & unit tests
./gradlew testDebugUnitTest

# Build Debug APK
./gradlew assembleDebug
```

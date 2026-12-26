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

3. **Bounded-Memory Streaming 48kHz Audio Pre-Mixer (`OfflineAudioPreMixer`) & Envelope Extractor**
   - Decodes, linearly resamples, ducks, and mixes multi-rate tracks (22.05 kHz / 44.1 kHz ElevenLabs TTS, Freesound MP3/WAV SFX, looped BGM, and long video audio tracks) in fixed **`8,192`-frame primitive chunks** (~32–64 KB) streamed directly to disk via `BufferedOutputStream` + `RandomAccessFile` RIFF/data header patching—eliminating full-clip heap buffering (`< 15 MB` peak heap even on 3–15+ minute exports).
   - `AudioEnvelopeExtractor` streams clips up to 15 minutes (`clip_start..clip_end`) with adaptive stride and direct `.wav` support into 96 RMS bins without allocating full-track PCM buffers.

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
  - **Layer 1 (Header + Lyric Card, `48%–56%`, default `54%`)**:
    - Compact left-aligned `RHYME CHECK` badge beside the emcee name and a high-visibility top-right **MULTIS** Scoreboard Box (`17sp` micro-label + `46sp` bold tabular live count + `/TOTAL`) that pops (`1.0× → 1.14× → 1.0×` over `120 ms`) on every multi trigger.
    - Dynamically centered multi-bar page layout with extra intra-line vertical clearance, active-bar focus dimming (`100%` active + left accent, `85%` finished, `45%` upcoming), and optional `"haymaker": true` punchline emphasis (gold/ember bar highlight).
  - **Layer 2 (Middle Explainer Band, `240px`)**:
    - Dedicated non-overlapping band directly above the video displaying large `PUNCHLINE EXPLAINER` cards (`160×160` Vault thumbnail + bold title + 2–3 line subtitle, or full-width text when `popup_img` is blank) with sequential opaque crossfades, a bottom countdown progress bar, and optional `-16 dB` `POP_CALLOUT` SFX (`"popup_sfx"`).
    - Supports optional opening `"hook_banner"` (first `2.0s`) and closing `"outro_cta"` (final `2.5s`) retention cards, plus a live 12-bar RMS audio-reactive equalizer strip (`AudioEnvelopeExtractor`) when idle.
  - **Layer 3 (Bottom Video Viewport, `~33.5%`)**:
    - Unobscured 16:9 FlipTop/MV framing with zoom, X/Y pan, and synced `1.0× → 1.07× → 1.0×` zoom-punch on `"haymaker"` bars, matched 1:1 between Compose Preview and Media3 export.
- **Unbroken Multi-Color Syllables & Dark/Light Palettes**:
  - Atomic word-wrapping ensures `[1@0.95]la[/1][2@1.10]wa[/2]` syllable tags inside a single word never split across lines or break kerning, while adjacent syllables in the same rhyme group merge cleanly into flush pills across both Light Paper (`#EAEAEA`) and vivid Dark Studio (`#141821`) palettes with WCAG contrast-checked ink.
- **Tap-to-Sync & Page Shift**:
  - Play at `0.5×`, `0.75×`, or `1.0×`, jump `±2s`, stamp whole bars or tagged syllables (`Tag`, `@Now`, `±100 ms`), shift an entire page `±200 ms`, or swap in replacement audio / optional ElevenLabs intro TTS.

### 2. Movie Recap Mode (`movie_recap`)
- Muted auto-cut scenes from long source videos in `9:16` vertical or `16:9` widescreen (`Clean Center-Crop` or `Letterbox Dark`).
- Per-scene **ElevenLabs TTS** synthesis with auto-fit timing (`Trim Clip End` or `Speed Fit 0.85×–1.20×`), monetization length warning (`> 6s`), `RecapColorPreset` (`CLEAN`, `CINEMATIC_WARM`, `NOIR`), looped BGM (`0%–40%`), per-scene SFX cues + offset, and proportional timed bottom captions.

### 3. Viral Ranking Mode (`ranking`)
- **Exact 9:16 Formula**: Solid `#000000` top bar (`Y = 0..350px`) featuring a centered 2-line multi-color title (`[#FACC15]Football[/] [#EF4444]Moments[/] 💀`), plus an `81.77%` bottom video viewport with per-clip `zoom` and `offset_y`.
- **Two Overlay Styles**:
  - `SIDE_LIST`: Left-aligned heavy-stroke slots (`1..10`) with progressive reveal + optional `0.6s` center pop callout on each cut transition.
  - `LEVEL_CALLOUT`: Floating corner rank pill callout (`#1`, `#2`, etc.).
- **Orders & Transitions**: Supports `Top Down (1 → N)`, `Countdown (N → 1)`, and `Blind / Custom` (`CUSTOM_ORDER`) array playback, configurable `flash_ms` black-flash cuts, `Vault Clips` batch clip importer, per-clip volume, BGM, TTS commentary (`Duck` or `Intro Hold`), and SFX cues.

### 4. Reaction Mode (`reaction`)
- Dual Zero-Copy SAF video inputs (`Source Video` + `Reactor Cam`) synced with an adjustable `reactor_start_ms` offset (`±100 ms` / `±500 ms` nudge).
- **Split-Screen** (`0.40–0.60` ratio, Top/Bottom swap, multi-color hook banner) or **Picture-in-Picture** (`25%–45%` scale in any of the 4 corners), with independent `zoom`, `offset_y`, and `Source / Reactor` audio mixer sliders.

---

## How the App Works (5-Tab Workflow)

| Tab | Purpose |
| :--- | :--- |
| **Studio** | Pick active Mode, apply 1-tap Brand Presets or save/auto-restore Drafts (`Save Draft`), manage the Zero-Copy Vault (`Bulk Files` / `Add Folder` with `Video / Audio / Image` filters), set source video/clip ranges (`Use Playhead`), framing/BGM/SFX, and edit JSON scripts using **File / Paste / Copy / Clear (Undo)**, `Load Sample / AI Schema`, or `Apply JSON / Add to Batch`. |
| **Preview** | Interactive 60fps 9:16 / 16:9 stage synced with Media3 `ExoPlayer` (`-2s / Play / +2s` & `0.5×–1.0×` speed). Edit bars (`Tag`, `@Now`, `±100 ms`, `Page Shift ±200 ms`), generate & preview TTS scenes (`Movie Recap`), edit rank commentary & SFX (`Ranking`), or nudge dual-video sync & audio balance (`Reaction`). |
| **Export** | Configure bitrate (`8M / 12M / 16M`), frame rate (`30 / 60 fps`), `.SRT` subtitle export toggle, run single export (`Export Now` / `Queue`) or process the Batch Queue with live progress & diagnostic log. |
| **Videos** | Browse, play/share, or delete exported MP4 files saved in `Movies/ViralCutStudio`. |
| **Settings** | Configure ElevenLabs API key/voice/model/speed/pronunciation dictionary, optional Freesound API key & `Clear Cache`, Channel Brand Presets CRUD, and default export preferences. |

### Step-by-Step Guide (From Raw Clips to Exported Video)
1. **Settings (One-Time Setup):** Add your ElevenLabs API Key + Voice ID (optional, for AI voice-over in Movie Recap / Ranking / Rhyme Check intro) and optional Freesound API Key (for CC0 cloud SFX previews; offline synth works with zero keys). Save reusable Channel Brand Presets if desired.
2. **Load Zero-Copy Vault (`Studio`):** Tap **Add Folder** (SAF directory access) or **Bulk Files** to index your long battle/movie `.mp4`s, short ranking clips, BGM tracks, SFX, and popup `.png/.jpg` images in place without copying files.
3. **Pick Mode & Import/Generate Script (`Studio`):**
   - Select **Rhyme Check**, **Movie Recap**, **Ranking**, or **Reaction**, or apply a Brand Preset.
   - Tap **AI Schema** to copy the prompt-ready JSON schema for your AI tool, paste the generated JSON with **Paste** (or load a `.json` via **File** / try **Load Sample**), then tap **Apply JSON** (or **Add to Batch** if importing an array of clips). Vault filenames (`"media"`, `"bgm"`, `"sfx"`, `"popup_img"`) auto-link automatically.
4. **Sync, Frame & Preview (`Preview`):**
   - Scrub or play at `0.5×–1.0×` speed on the live 60fps 9:16/16:9 canvas.
   - Fine-tune bar/syllable timestamps (`Tag`, `@Now`, `±100 ms`, `Page Shift ±200 ms`), generate per-scene ElevenLabs TTS (`Movie Recap` / `Ranking`), or align `Source` vs `Reactor` video offset (`Reaction`).
5. **Render & Share (`Export` → `Videos`):**
   - Tap the top-bar **EXPORT** pill or open **Export** to choose `8M / 12M / 16M` bitrate, `30 / 60 fps`, and optional `.SRT` subtitles, then hit **Export Now** (or **Export Queue** for batch jobs).
   - Finished `.mp4` files appear in the **Videos** tab (`Movies/ViralCutStudio`) ready to play or share.

### Quick JSON & Markup Syntax Reference
- **Rhyme Syllable Tags:** `[1]la[/1][2@1.10]wa[/2]` — Group ID `1..12` sets pill color; optional `@sec` pins exact timestamp. Multiple tags inside a single word stay atomic when wrapping lines.
- **Line & Retention Fields (`rhyme_check`):** `"haymaker": true` triggers gold/ember bar emphasis + Layer 3 zoom-punch; top-level `"hook_banner"`, `"outro_cta"`, `"popup_sfx": true|false`, and `"popups": [{ "popup_img", "popup_title", "popup_sub", "start_sec", "end_sec" }]` drive Layer 2 cards.
- **Inline Multi-Color Text (`ranking` / `reaction`):** `[#FACC15]Yellow[/] [#EF4444]Red[/] 💀` supports hex color spans plus native emojis.
- **Flexible Timestamps:** Accepts numbers in seconds (`485.2`) or strings (`"08:05.2"`, `"01:02:03.5"`).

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

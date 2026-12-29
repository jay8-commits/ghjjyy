# ViralCut Studio

**ViralCut Studio** is a hardware-accelerated Android video studio built with **Kotlin**, **Jetpack Compose (Material 3)**, and **AndroidX Media3 (`ExoPlayer` + `Transformer`)**. It is designed to cut, format, caption, voice-over, and batch-export viral **9:16** and **16:9** videos directly from massive 1–4 GB source videos or multi-clip folders—without duplicating files in internal storage.

---

## Core Architecture & Key Capabilities

1. **Pro-Grade Dark Studio UI & Theme Modes**
   - Refined **Dark Studio** palette (`#0B0E14` obsidian canvas, `#141923` cards with `1dp` `#232B3A` borders, `#FACC15` electric amber CTAs, `#38BDF8` cyan toggles, `#22C55E` ready badges, `#EF4444` warnings) alongside **Light Clean** and **System** appearance options in **Settings** (persisted via Jetpack DataStore).
   - **Top App Bar** shows the active source video, active **Mode badge**, **Logs** terminal button (`Live Studio Trace` bottom sheet with `Copy Log` & `Clear`), quick video picker, and **`EXPORT`** pill (live percentage progress during renders).

2. **Zero-Copy SAF Long-Video & Bulk Reference Vault**
   - Uses Android **Storage Access Framework (SAF)** with persistent URI read permissions (`OpenDocument`, `OpenMultipleDocuments`, and `OpenDocumentTree`).
   - Source `.mp4` battles, full movies, clip folders, BGM, SFX, and `.jpg`/`.png`/`.webp` explainer images stay in place—zero copying into `filesDir` (image dimensions are read lazily via `inJustDecodeBounds`).
   - JSON scripts reference clips, audio, and popup images purely by filename (`"media"`, `"bgm"`, `"sfx"`, `"flash_sfx"`, `"popup_img"`), and the Vault auto-resolves them with Emerald/Coral status badges, `Video / Audio / Image` filter chips, filename search, and missing-media warnings.

3. **60fps WYSIWYG Compose Preview = Final Media3 Export (+ Safe-Zone Guides)**
   - Both the interactive **Preview** stage and **Media3 `Transformer`** hardware encoder share the same deterministic renderer (`ViralCutCanvasDrawer`), with preallocated paints/rectangles and `EmojiRunSplitter` run separation so `Paint.Style.STROKE` outlines never turn color emojis (`💀🔥✅❌`) into black silhouettes.
   - Preview includes a **Preview-only Safe-Zone Overlay** selector (`Safe: Off / YT Shorts / TikTok / Reels`) to inspect platform UI deadzones without ever baking overlay guides into exported MP4s.

4. **Bounded-Memory Streaming 48kHz Audio Pre-Mixer (`OfflineAudioPreMixer`) & Built-In Beat Synthesizer (`ProceduralBeatSynthesizer`)**
   - Decodes, linearly resamples, ducks, soft-limits, and mixes multi-rate tracks (22.05 kHz / 44.1 kHz ElevenLabs TTS, Freesound MP3/WAV SFX, looped BGM, and long video audio tracks) in fixed **`8,192`-frame primitive chunks** (~32–64 KB) streamed directly to disk via `BufferedOutputStream` + `RandomAccessFile` RIFF/data header patching—eliminating full-clip heap buffering (`< 15 MB` peak heap even on 3–15+ minute exports).
   - Includes a deterministic **Beat Sync Mixer (`SonicAudioProcessor`)** for Rhyme Check that performs pitch-preserved beat tempo stretching (`0.85×–1.15×`), flushes cleanly on loop wraparounds and drop resumes, applies `50 ms` fade ramps or **Vinyl Tape-Stop FX** (`280 ms` smooth deceleration `1.0× → 0.05×` + `40 ms` tail fade) on `beat_breaks`, computes `5 ms`-window vocal RMS auto-ducking, and applies **Studio Vocal-Pocket EQ** (`90 Hz` vocal high-pass filter + `-3.0 dB @ 2000 Hz` beat pocket dip when `beat_ducking` is enabled).
   - Built-in **`ProceduralBeatSynthesizer`** renders multi-bar boom-bap, trap, and chopper loops in `8,192`-frame streaming chunks into SHA-256 cached 48 kHz stereo `.wav` files (`cacheDir/synth_beats/`)—with optional Vault one-shot drum overrides (`*_sample`) and automatic DSP fallback—feeding directly into the same Dual-`ExoPlayer` Preview and `OfflineAudioPreMixer` export pipeline.
   - Supports **Auto-Fade SFX on Clip Cut** (`120 ms` fade-out at transition boundaries) and **Auto-Bleep Censor Ranges** (`15 ms`-ramp `0%` clip ducking + `censor-beep-1.mp3` or `1000 Hz` tone) synced identically across Preview and Export.
   - `AudioEnvelopeExtractor` streams clips up to 15 minutes (`clip_start..clip_end`) with adaptive stride and direct `.wav` support into 96 RMS bins without allocating full-track PCM buffers.

5. **Single-Key ElevenLabs TTS + `-42 dBFS` Silence Trimmer**
   - Configure one ElevenLabs API key, Voice ID, Model ID, speed, and custom pronunciation dictionary in **Settings** (stored locally in DataStore; zero hardcoded keys).
   - Generated audio is cached by SHA-256 hash and automatically stripped of leading/trailing dead air below `-42 dBFS` (preserving a crisp `60 ms` pad) via `TtsSilenceTrimmer`.

6. **3-Layer Freesound CC0 SFX Engine (`FreesoundSfxRepository`)**
   - Scenes and ranking clips support named SFX cues (`WHOOSH_CUT`, `POP_CALLOUT`, `DING_SUCCESS`, `BUZZ_ERROR`, `SUB_BASS_IMPACT`, `HEARTBEAT_THUMP`, `TENSION_RISER`, `DRAMATIC_BOOM`), custom search queries, or Vault filenames.
   - Resolution order:
     1. **Zero-Copy Media Vault** exact/case-insensitive filename match
     2. **Freesound API v2 (CC0)** cached MP3 preview (when an optional Freesound key is entered in Settings)
     3. **Offline Procedural PCM Synth** fallback (including dual-octave filtered-noise `TENSION_RISER` swells) so SFX never fail offline

7. **Strict JSON Validator, Multi-Episode Batch Import & Live Trace Logs**
   - `RhymeJsonParser` validates common LLM key mistakes (e.g., `"clips"` instead of `"items"`, `"script"`/`"dialogue"` instead of `"narration"`, inverted `clip_end < clip_start`, missing `"mode"`), surfaces non-blocking **JSON Validator Hints**, and auto-detects multi-episode scripts (`{ "episodes": [...] }` or `[...]`) with a 1-tap **Add All X to Batch Queue** banner.
   - `ActionTraceLogger` records live `[JSON_PARSE]`, `[DURATION_CLAMP]`, `[VAULT_RESOLVE]`, `[PREVIEW_TIMELINE]`, and `[AUDIO_EXPORT]` events inside the top-bar **Logs** sheet.

8. **Foreground Batch Export, Clean Metadata Muxer, Thermal Guard & `.SRT` Sidecars**
   - `ExportForegroundService` renders single cuts or a full Batch Queue sequentially (`8 / 12 / 16 Mbps`, `30 / 60 fps`) into `Movies/ViralCutStudio`, cleans up temporary pre-mix WAVs cleanly, cools down between clips when device thermal status reaches `MODERATE`/`SEVERE`, and optionally exports matching `.srt` subtitle files to `Downloads/ViralCutStudio`.
   - **Strip Export Metadata (Clean MP4)** (`CleanMetadataMuxerFactory`, **ON by default**): Drops identifying container timestamps (`Mp4TimestampData`), GPS coordinates (`Mp4LocationData`), `XmpData`, and encoder/device `MdtaMetadataEntry` signatures while keeping orientation (`Mp4OrientationData`) and structural track metadata (`android.capture.fps`, `auxiliary.tracks.*`). Toggleable in **Export**, **Settings**, JSON, and **Channel Brand Presets**.

---

## The 4 Studio Modes

### 1. Rhyme Check Mode (`rhyme_check`)
- **True 3-Layer 1080×1920 Stack**:
  - **Layer 1 (Header + Lyric Card, `48%–56%`, default `54%`)**:
    - Compact left-aligned `RHYME CHECK` badge + optional cyan **Beat Pill** (`● 90 BPM` / `● BEAT` with vector vinyl indicator when a beat is loaded) beside the emcee name, and a high-visibility top-right **MULTIS** Scoreboard Box (`17sp` micro-label + `46sp` bold tabular live count + `/TOTAL`) that pops (`1.0× → 1.14× → 1.0×` over `120 ms`) on every multi trigger.
    - Dynamically centered multi-bar page layout with extra intra-line vertical clearance, active-bar focus dimming (`100%` active + left accent, `85%` finished, `45%` upcoming), and optional `"haymaker": true` punchline emphasis (gold/ember bar highlight).
  - **Layer 2 (Middle Explainer Band, `240px`)**:
    - Dedicated non-overlapping band directly above the video displaying large `PUNCHLINE EXPLAINER` cards (`160×160` Vault thumbnail + bold title + 2–3 line subtitle, or full-width text when `popup_img` is blank) with sequential opaque crossfades, a bottom countdown progress bar, and optional `-16 dB` `POP_CALLOUT` SFX (`"popup_sfx"`).
    - Supports optional opening `"hook_banner"` (first `2.0s`) and closing `"outro_cta"` (final `2.5s`) retention cards, plus a live 12-bar RMS audio-reactive equalizer strip (`AudioEnvelopeExtractor`) enhanced with a zero-allocation beat-grid kick/snare pulse when a beat is active.
  - **Layer 3 (Bottom Video Viewport, `~33.5%`)**:
    - Unobscured 16:9 FlipTop/MV framing with zoom, X/Y pan, optional **Video Filter** (`Clean`, `Cypher Dark` contrast + radial vignette, `Noir` grayscale + contrast + vignette), and synced `1.0× → 1.07× → 1.0×` zoom-punch + optional `120 ms` **Haymaker Shake** & impact SFX on `"haymaker"` bars, matched between Compose Preview and Media3 export.
- **Beat Sync Engine & Heavyweight Studio Beat Maker (Acapella Battle Rap Layering)**:
  - Layer an external instrumental beat (`.mp3`/`.wav`/`.m4a`) from the Zero-Copy Vault or SAF picker, **or** generate a studio beat completely offline with **zero Vault files** using 1-tap **`Synth Beat Preset`** pills (`Griselda 86`, `Boom Bap 90`, `Trap 136`, `Chopper 140`) or `"beat_synth"` JSON (external `"beat"` always takes precedence when non-blank; preserves optional ElevenLabs intro TTS and replacement audio).
  - `"beat_synth"` supports swung 16-step patterns (`kick`, `snare`, `hat` choking `open_hat`), multi-bar `bars` (`1..8`) with `bar_fills`, gliding 808/sub `bass_notes` (`"E1->G1"` + `bass_glide_ms`), dark `chords`, kick-triggered `sidechain_duck`, stereo Schroeder `snare_reverb`, `lofi_grit`, `vinyl_crackle`, and optional Vault `*_sample` one-shot overrides with automatic DSP synth fallback.
  - Dual-`ExoPlayer` **Preview** syncs the looping beat player with **Tap Tempo**, 1-tap **Match BPM**, **`±25 ms / ±100 ms` Beat Nudge**, pitch-preserved **Beat Speed (`0.85×–1.15×`)**, **Beat Volume**, **Vocal Auto-Ducking + Vocal-Pocket EQ**, and timed **Beat Drops (`Add Drop`)** with selectable **`Fade` / `Tape Stop`** FX, optional drop SFX, and `resume_at` bar re-syncing.
- **Unbroken Multi-Color Syllables & Dark/Light Palettes**:
  - Atomic word-wrapping ensures `[1@0.95]la[/1][2@1.10]wa[/2]` syllable tags inside a single word never split across lines or break kerning, while adjacent syllables in the same rhyme group merge cleanly into flush pills across both Paper Gray (`#EAEAEA`) and Dark Studio (`#141821`) palettes with WCAG contrast-checked ink.
- **Tap-to-Sync & Page Shift**:
  - Play at `0.5×`, `0.75×`, or `1.0×`, jump `±2s`, stamp whole bars or tagged syllables (`Tag`, `@Now`, `±100 ms`), shift an entire page `±200 ms`, or swap in replacement audio / optional ElevenLabs intro TTS.

### 2. Movie Recap Mode (`movie_recap`)
- Muted auto-cut scenes from long source videos in `9:16` vertical or `16:9` widescreen (`Clean Center-Crop` or `Letterbox Dark`).
- Per-scene **ElevenLabs TTS** synthesis with auto-fit timing (`Auto-Fit Clip End` or `Speed Fit 0.85×–1.20×`), monetization length warning (`> 6s`), `RecapColorPreset` (`CLEAN`, `CINEMATIC_WARM`, `NOIR`), looped BGM (`0%–40%`), per-scene SFX cues + offset, and proportional timed bottom captions.

### 3. Viral Ranking Mode (`ranking`)
- **Exact 9:16 Formula & Locked `350px` Header**: Solid `#000000` top bar (`RANKING_TOP_BAR_HEIGHT = 350f`, `Y = 0..350px`) featuring a centered 2-line multi-color title (`[#FACC15]Football[/] [#EF4444]Moments[/] 💀`), plus an `81.77%` bottom video viewport strictly clipped below `Y = 350px` (zero video leak behind header/grid) with per-clip `zoom`, `offset_y`, and `flip_h`, and rank text composited cleanly above spotlight circles & host layers.
- **Two Overlay Styles**:
  - `SIDE_LIST`: Left-aligned heavy-stroke slots (`1..10`) with progressive reveal + optional `0.6s` center pop callout on each cut transition.
  - `LEVEL_CALLOUT`: Floating corner rank pill callout (`#1`, `#2`, etc.).
- **Orders & Transition SFX**:
  - Supports `Top Down (1 → N)`, `Countdown (N → 1)`, and `Blind / Custom` (`CUSTOM_ORDER`) array playback, configurable `flash_ms` black-flash cuts, automatic `"flash_sfx"` transition impacts (`flash_sfx_volume`) at cut boundaries, and `sfx_cut_on_transition` (`120 ms` auto-fade so long SFX don't bleed into the next clip).
- **Creator FX, Auto TTS Speed-Fit & Layered SFX**:
  - Per-clip **Impact FX** (`None`, `Zoom Punch`, `Micro Shake`) with beat-synced `160 ms` animation in both Preview and Media3 Export.
  - Per-clip **Auto-Bleep Ranges** (`bleep_ranges`) with interactive Start/End editors (`Add Bleep`) that duck original clip audio and overlay a clean censor beep in Preview and Export.
  - **Automatic Per-Clip TTS Speed-Fit**: Overlong ElevenLabs commentary clips automatically compress via `SonicAudioProcessor` (`<= 1.28×`) in `OfflineAudioPreMixer` so voiceovers finish cleanly before clip cuts without mid-word cutoffs.
  - Supports layered `"sfx_events": [{ "sfx", "offset", "volume" }]`, `Vault Clips` batch importer, per-clip volume, looped BGM, ElevenLabs TTS commentary (`Duck Clip Audio (25%)` or `Intro Hold Before Clip`), and a **Show Commentary Captions** toggle (hides the bottom caption box without muting TTS or ducking).
- **Opt-In 2.5D Multi-Host Mascot Engine & Heavy-Edit Polish (`ranking` only)**:
  - **2.5D Host Mascot** (default OFF for 100% backward-compatible renders): Choose from 6 sculpted graphic-novel Bezier 2.5D hosts (`Reaper`, `Cyber Mech`, `Noir`, `Anubis`, `Alien`, `Donut Man` w/ theme-reactive frosting & rolling pin spin), `Auto` or 6 color themes (`Signature`, `Cyber Neon`, `Crimson Ember`, `Royal Gold`, `Toxic Acid`, `Frost Noir`), and 5 bottom-left stages (`Portal Vortex`, `Studio Desk`, `CRT Monitor`, `Comic Panel`, `Shadow Float` sticker cutout) guaranteed to clear 7-slot side lists.
  - **Deterministic 2-Beat Auto-Choreographer (`RankingHostChoreographer`)**: Seeds episode styling from the title so Preview & Export match frame-for-frame, selects context-matched accessories (10 options) and unobstructed setup/punchline actions (20 options) with zero back-to-back repeats, and drives real-time TTS RMS lip-sync (`1.0×–1.05×` speech bounce, blink, breathing, and 2.5D parallax).
  - **Heavy-Edit Polish** (default OFF): Adds varied per-clip camera motion (`Settle Push`, `Slow Pull Out`, `Horiz Drift`) with `180 ms` cut-settle, `220 ms` `highlight_beat_sec` micro-zoom, radial manga speed-lines + vignette/contrast flash, and theme-matched viewport color grading synced across Compose Preview and Media3 Export. Also savable in **Channel Brand Presets**.
- **Opt-In V3.5 / V3.5.2 Heavy-Edit Overdrive, Unified Timeline Disruptor & Roaming Host (`ranking` only, default OFF)**:
  - **Unified Timeline Disruptor (`RankingTimelinePlan`)**: Optional **`0.85s` Cold-Open Peak Teaser** (`auto_teaser_enabled`) with `TENSION_RISER` swell before clip #1, plus 1–2 deterministic **`950–1150 ms` Freeze-Frame Spotlights** (`freeze_spotlight_enabled`) with exact `OPTION_CLOSEST` impact-frame extraction, comic burst frame, halftone/speedlines, and attenuated (`<= -20 dB`) vinyl-stop micro-foley while ElevenLabs TTS plays uninterrupted.
  - **4 Outer-Corner Safe Host Roaming & Card Takeover**: **`host_roaming_enabled`** moves the 2.5D host cleanly across 4 outer-corner safe anchors strictly outside the central spotlight focal zone (`<= 1.50×` max climax scale) with watch/roast/punchline scale tiers and air-whoosh micro-foley; **`card_takeover_enabled`** emphasizes the Rank #1 climax reveal cleanly alongside background card framing.
  - **Heavy FX, Viewport Textures & Streaming BGM**: Pro cut transitions (`Whip Pan`, `Crash Zoom`, `RGB Glitch`, `Impact Flash`), `140 ms` RGB chromatic split, kinetic comic stamps (`0/10!`, `FAIL!`, `WHY?!`, `PEAK!`), living top header shimmer/progress bar, 5 procedural foreground viewport textures (`Film Grain`, `Embers`, `Scanlines`, `Halftone`, `Lens Dust`), and bounded-memory **`RankingProceduralBgm`** 48 kHz streaming BGM auto-ducked by `-5 dB` on TTS + **Vocal Chain DSP** (`90 Hz` HPF, `+2.5 dB @ 3 kHz` presence EQ, `tanh` limiter)—all controllable individually or via 1-tap **V3.5 Overdrive (All On)** and persisted in **Channel Brand Presets**.
- **Opt-In Audio & Visual Hygiene Shields (`ranking` only, default OFF / `1.00×` except Clean Metadata)**:
  - **Clip Audio Pitch (`clip_audio_pitch` / `clip_pitch_auto_vary`)**: Tempo-preserving raw-clip pitch pills (`Off 1.00×`, `-4%`, `+4%`, `-6%`, `+6%`, deterministic `Auto ±3%`) applied exclusively to raw video clip audio (TTS, BGM, and SFX remain untouched) across Preview and Export.
  - **Clip Playback Speed (`clip_playback_speed`)**: Raw-clip speed scaling (`Off 1.00×`, `1.04×`, `1.06×`) scaled cleanly across `RankingTimelinePlan`, Media3 `SpeedChangeEffect`, `ExoPlayer` Preview, and SFX/bleep timing while keeping `FREEZE_HOLD` duration unscaled.
  - **Anti-Music Clip EQ (`clip_anti_music_eq`)**: `140 Hz–6 kHz` `StereoBiquadFilter` dialogue bandpass on raw video clips in `OfflineAudioPreMixer` to attenuate background sub-bass and high-hat bleed without affecting TTS, BGM, or SFX.
  - **Subtle Visual Shield (`visual_shield_enabled`), Flip H (`flip_h`) & `>5.5s raw` Badge**: Applies a `1.08×` micro-crop, subtle color grade, and `~1.5%` animated micro-grain on raw clips; each Ranking clip card provides a 1-tap **Flip H** chip and a non-blocking amber **`>5.5s raw`** info badge when speed-adjusted raw duration exceeds `5.5s`.

### 4. Reaction Mode (`reaction`)
- Dual Zero-Copy SAF video inputs (`Source Video` + `Reactor Cam`) synced with an adjustable `reactor_start_ms` offset (`±100 ms` / `±500 ms` nudge).
- **Split-Screen** (`0.40–0.60` ratio, Top/Bottom swap, multi-color hook banner) or **Picture-in-Picture** (`25%–45%` scale in any of the 4 corners), with independent `zoom`, `offset_y`, and `Source / Reactor` audio mixer sliders.

---

## How the App Works (5-Tab Workflow)

| Tab | Purpose |
| :--- | :--- |
| **Studio** | Top-pinned workflow designed for rapid JSON iteration: an always-visible **Pinned JSON Quick Bar** (`JSON ↑`, `Paste`, `Clear`, `Apply`) stays anchored at the top even while scrolled down; **Mode strip + Step 1 (Script & JSON)** stay permanently at the top with **File / Paste / Copy / Clear (Undo)**, `Load Sample / AI Schema`, Validator Hints, Multi-Episode batch banner, and `Apply JSON / Add to Batch`; **Step 2 (Media Vault & Source Clips)** holds the collapsible Zero-Copy Vault (`Bulk Files` / `Add Folder` w/ `Video / Audio / Image` filters) and clip slots (with Ranking **Flip H** chip & non-blocking **`>5.5s raw`** badge); **Step 3 (Quick Settings)** provides auto-collapsing `Framing & Style` (incl. Rhyme Check Layer 3 filter & Haymaker Shake, Ranking **Show Commentary Captions**, **2.5D Host Mascot**, **Heavy-Edit Polish**, **V3.5 Overdrive (All On)**, roaming/teaser/freeze/takeover switches, **Viewport Textures** & **Subtle Visual Shield**), `Audio, BGM & SFX` (incl. Beat SAF picker, Haymaker SFX, Ranking **Auto Procedural BGM Bed**, **Clip Audio Pitch**, **Clip Playback Speed** & **Anti-Music Clip EQ**), and `Brand Presets & Drafts` accordions. |
| **Preview** | Interactive 60fps 9:16 / 16:9 stage synced with Media3 `ExoPlayer` (`-2s / Play / +2s`, `0.5×–1.0×` speed, and **Safe-Zone** guide toggle `Off / YT Shorts / TikTok / Reels`). Includes the **Beat Sync** studio (1-tap **Synth Beat Presets** `Off / Griselda 86 / Boom Bap 90 / Trap 136 / Chopper 140`, Tap Tempo, Match BPM, Beat Nudge, Speed, Beat Drops w/ `Fade / Tape Stop` FX) + bar/syllable stamping (`Tag`, `@Now`, `±100 ms`, `Page Shift ±200 ms`), TTS scene generation (`Movie Recap`), rank commentary/SFX/Impact FX/Auto-Bleeps + quick Host Mascot, Heavy-Edit, V3.5 Overdrive, Audio/Visual Hygiene & per-clip Flip H/`>5.5s raw` controls (`Ranking`), and dual-video sync (`Reaction`). |
| **Export** | Configure bitrate (`8M / 12M / 16M`), frame rate (`30 / 60 fps`), **`.SRT` Subtitles**, and **Strip Export Metadata (Clean MP4)** (default ON), then run single export (`Export Now` / `Queue`) or process the Batch Queue with live progress & diagnostic log. |
| **Videos** | Browse a **2-column video grid** of exported MP4 files in `Movies/ViralCutStudio/` with thumbnails, durations, in-app playback dialog, share, and delete. |
| **Settings** | Choose **Studio Appearance** (`Dark Studio`, `Light Clean`, `System`), configure ElevenLabs API key/voice/model/speed/pronunciation dictionary, optional Freesound API key & `Clear Cache`, Channel Brand Presets CRUD (preserving watermark, theme, bitrate, Ranking host/polish/V3.5 Overdrive, and hygiene/metadata config), and default export preferences (including **Strip Export Metadata**). |

### Step-by-Step Guide (From Raw Clips to Exported Video)
1. **Settings (Optional One-Time Setup):** Pick your **Studio Appearance** (`Dark Studio` default), add your ElevenLabs API Key + Voice ID (for AI narration in Movie Recap / Ranking / Rhyme Check intro), and optionally add a Freesound API Key (offline synth works with zero keys). Save Channel Brand Presets if desired.
2. **Step 1 — Script & JSON (`Studio` — Always at Top):**
   - Pick your mode (`Rhyme Check`, `Movie Recap`, `Ranking`, or `Reaction`) from the top strip, tap **AI Schema** to copy the prompt-ready JSON template, and use **Paste** (or load a `.json` via **File** / try **Load Sample**).
   - Review any **JSON Validator Hints**, then tap **Apply JSON** (or **Add All X to Batch Queue**). Whenever you want to clear and start fresh—even after scrolling through clips or settings—use **Clear** directly in the top **Pinned JSON Quick Bar** or at the top of the Studio tab.
3. **Step 2 — Media Vault & Source Clips (`Studio`):**
   - Tap **Add Folder** or **Bulk Files** to index long `.mp4`s, short ranking clips, BGM/beats, SFX, and popup `.png/.jpg` images in place without copying files. Vault filenames from your applied JSON auto-link immediately. Use per-clip **Flip H** or watch for the non-blocking **`>5.5s raw`** badge on longer Ranking clips.
4. **Step 3 & Preview (`Studio` → `Preview`):**
   - Fine-tune framing, Layer 3 Video Filter, Beat layer, Haymaker Shake/SFX, Ranking Host/V3.5 Overdrive toggles, Audio/Visual Hygiene (**Clip Audio Pitch**, **Clip Playback Speed**, **Anti-Music Clip EQ**, **Subtle Visual Shield**), BGM/SFX, or brand presets inside the collapsible **Step 3** accordions, then switch to **Preview**.
   - Toggle **Safe** (`YT Shorts` / `TikTok` / `Reels`) to check UI deadzones, dial in **Beat Sync** (Tap Tempo, Match BPM, Beat Nudge, Beat Drops), preview Impact FX, Auto-Bleeps & V3.5 Overdrive (0.85s teaser, freeze spotlight, roaming host, auto BGM) + pitch/speed/shield parity, generate ElevenLabs TTS scenes, or stamp/nudge Rhyme Check timestamps at `0.5×–1.0×` speed.
5. **Render & Share (`Export` → `Videos`):**
   - Tap the top-bar **`EXPORT`** pill (or open **Export**) to pick `8M / 12M / 16M` bitrate, `30 / 60 fps`, **`.SRT` subtitles**, and **Strip Export Metadata (Clean MP4)**, then tap **Export Now** (or **Export Queue**).
   - Finished `.mp4` files appear in the 2-column **Videos** grid (`Movies/ViralCutStudio/`) ready to play or share. Tap the top-bar **Logs** icon anytime to inspect or copy live trace events.

### Quick JSON & Markup Syntax Reference
- **Rhyme Syllable Tags:** `[1]la[/1][2@1.10]wa[/2]` — Group ID `1..12` sets pill color; optional `@sec` pins exact timestamp. Multiple tags inside a single word stay atomic when wrapping lines.
- **Line & Retention Fields (`rhyme_check`):** `"haymaker": true` triggers gold/ember bar emphasis + Layer 3 zoom-punch (plus optional `"haymaker_shake": true|false` and `"haymaker_sfx"`); top-level `"hook_banner"`, `"outro_cta"`, `"popup_sfx": true|false`, `"video_filter": "clean" | "cypher_dark" | "noir"`, and `"popups": [{ "popup_img", "popup_title", "popup_sub", "start_sec", "end_sec" }]` drive Layer 2/3 visuals.
- **Beat Sync Engine & Beat Synth (`rhyme_check`):** Optional `"beat"` (Vault audio filename; takes precedence over `"beat_synth"`), `"beat_bpm"`, `"beat_speed"` (`0.85..1.15`), `"beat_offset_ms"` (`-2000..2000`), `"beat_volume"` (`0.0..1.0`), `"beat_ducking": true|false`, `"beat_breaks": [{ "start": 6.0, "end": 7.5, "resume_at": 0.0, "sfx": "WHOOSH_CUT", "fx": "fade" | "tape_stop" }]`, and `"beat_synth": { "preset": "griselda_boombap" | "classic_boombap" | "hard_trap" | "chopper_dark", "bpm", "swing", "bars", "vinyl_crackle", "lofi_grit", "sidechain_duck", "snare_reverb", "bass_glide_ms", "kick", "snare", "hat", "open_hat", "bar_fills": [{ "bar": 4, "snare": "..." }], "bass_notes": ["E1", "E1->G1"], "chords": ["Dm7", ...], "kick_sample", "snare_sample", "hat_sample", "open_hat_sample" }`.
- **Ranking Transition, Host Mascot, V3.5 Overdrive & Hygiene (`ranking`):**
  - Root: `"flash_ms"`, `"flash_sfx"`, `"flash_sfx_volume"`, `"sfx_cut_on_transition": true|false`, plus optional `"show_commentary_captions": true|false`, `"host_mascot_enabled"`, `"host_archetype"` (`reaper_illuminati` | `cyber_mech` | `noir_detective` | `pharaoh_anubis` | `street_alien` | `donut_man`), `"host_theme"`, `"host_stage"`, `"heavy_edit_polish"`, V3.5 Overdrive flags `"host_roaming_enabled"`, `"auto_teaser_enabled"`, `"freeze_spotlight_enabled"`, `"card_takeover_enabled"`, `"viewport_texture"` (`none` | `film_grain` | `floating_embers` | `cyber_scanlines` | `comic_halftone` | `lens_dust`), `"auto_procedural_bgm"`, and V3.5.2 Hygiene flags `"strip_export_metadata"` (default `true`), `"clip_audio_pitch"` (`0.85..1.15`, default `1.0`), `"clip_pitch_auto_vary"`, `"clip_playback_speed"` (`1.0..1.08`), `"clip_anti_music_eq"`, and `"visual_shield_enabled"`.
  - Per item: `"impact_fx": "none" | "zoom_punch" | "micro_shake"`, `"bleep_ranges": [{ "start": 1.2, "end": 1.6 }]`, `"sfx_events": [{ "sfx": "...", "offset": 0.2, "volume": 0.85 }]`, plus optional `"mascot_action"`, `"mascot_action_punchline"`, `"mascot_accessory"`, `"highlight_beat_sec"`, and `"flip_h"`.
- **Multi-Episode Batch JSON:** Wrap multiple project objects inside `{ "episodes": [ ... ] }` or pass a root JSON array `[ { ... }, { ... } ]`.
- **Inline Multi-Color Text (`ranking` / `reaction`):** `[#FACC15]Yellow[/] [#EF4444]Red[/] 💀` supports hex color spans plus native emojis.
- **Flexible Timestamps:** Accepts numbers in seconds (`485.2`) or strings (`"08:05.2"`, `"01:02:03.5"`).

---

## Building on GitHub Actions

This repository includes `.github/workflows/android-build.yml`, configured for **JDK 21**, **AGP 9.1.1**, and **compileSdk 37**.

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

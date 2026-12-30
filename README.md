# ViralCut Studio

**ViralCut Studio** is a hardware-accelerated Android video studio built with **Kotlin**, **Jetpack Compose (Material 3)**, and **AndroidX Media3 (`ExoPlayer` + `Transformer`)**. It cuts, formats, captions, voice-overs, synthesizes beats for, and batch-exports viral **9:16** and **16:9** videos directly from large 1–4 GB source videos or multi-clip folders—without copying media into internal storage.

---

## Core Architecture & Key Capabilities

1. **Pro-Grade Dark Studio UI & Theme Modes**
   - **Dark Studio** palette (`#0B0E14` obsidian canvas, `#141923` cards with `1dp` `#232B3A` borders, `#FACC15` electric amber CTAs, `#38BDF8` cyan toggles, `#22C55E` ready badges, `#EF4444` warnings) alongside **Light Clean** and **System** appearance options in **Settings** (persisted via Jetpack DataStore).
   - **Top App Bar** displays the active source video, active **Mode** badge, **Logs** terminal button (`Live Studio Trace` bottom sheet with `Copy Log` & `Clear`), quick video picker, and **`EXPORT`** pill (with live percentage progress during renders).

2. **Zero-Copy SAF Long-Video & Bulk Reference Vault**
   - Uses Android **Storage Access Framework (SAF)** with persistent URI read permissions (`OpenDocument`, `OpenMultipleDocuments`, and `OpenDocumentTree`).
   - Source `.mp4` battles, full movies, clip folders, `RankingBGM` / `RankingSFX` / `RankingMemes` folders, and `.jpg`/`.png`/`.webp` explainer or reaction assets remain in place—zero duplication into `filesDir` (image dimensions are read lazily via `inJustDecodeBounds`).
   - JSON scripts reference clips, audio, drum one-shots, and images by filename, and the Vault auto-resolves them with Emerald/Coral status badges, `Video / Audio / Image` filter chips, filename search, and missing-media warnings.

3. **60fps WYSIWYG Compose Preview = Deterministic Media3 Export (+ Safe-Zone Guides)**
   - Both the interactive **Preview** stage and **Media3 `Transformer`** hardware encoder share the same deterministic `tSec`-driven renderer (`ViralCutCanvasDrawer`), with preallocated paints/rectangles and `EmojiRunSplitter` run separation so `Paint.Style.STROKE` outlines never turn color emojis (`💀🔥✅❌`) into black silhouettes.
   - Preview includes a **Preview-only Safe-Zone Overlay** selector (`Safe: Off / YT Shorts / TikTok / Reels`) to inspect platform UI deadzones without baking overlay guides into exported MP4s.

4. **Cloudflare Workers AI Meme & Reaction Image Engine (`AiMemeRepository`)**
   - Generates `768×1024` zero-text reaction artwork via Cloudflare Workers AI (`@cf/black-forest-labs/flux-1-schnell`) using local credentials stored strictly in DataStore Preferences (no hardcoded keys), cached by SHA-256 hash (`cacheDir/ai_memes/`), and pre-decoded (`<= 720px` width) before Preview/Export to keep memory bounded.
   - Supports 8 named `MemeArtStyle` styles (`Anime Shock`, `Claymation`, `Classical Oil`, `Cursed Fisheye`, `Comic Pop`, `Surreal Collage`, `Goofy 3D`, `16-Bit Pixel`) or `Auto Rotate`, strips accidental `"meme"` words + appends strict no-text prompt guards (`ZERO_TEXT_STYLE_SUFFIX`), and falls back cleanly between **Vault images** and **Cloudflare AI** generation.

5. **Bounded-Memory Streaming 48kHz Audio Pre-Mixer (`OfflineAudioPreMixer`) & Studio Beat Synth (`ProceduralBeatSynthesizer`)**
   - Decodes, linearly resamples, ducks, soft-limits, and mixes multi-rate tracks (ElevenLabs TTS, Freesound MP3/WAV SFX, Vault/procedural BGM, beats, and video audio) in fixed **`8,192`-frame primitive chunks** streamed directly to disk via `BufferedOutputStream` + `RandomAccessFile` RIFF/data header patching—eliminating full-clip heap buffering.
   - **`SonicAudioProcessor` Beat Sync Mixer**: Pitch-preserved beat tempo stretching (`0.85×–1.15×`), clean loop/resume flushing, `50 ms` fade ramps or **Vinyl Tape-Stop FX** (`280 ms` smooth deceleration `1.0× → 0.05×` + `40 ms` tail fade) on `beat_breaks`, `5 ms`-window vocal RMS auto-ducking, and **Studio Vocal-Pocket EQ** (`90 Hz` vocal high-pass + `-3.0 dB @ 2000 Hz` beat pocket dip).
   - **Pro Master Bus & Vocal Rescue (`rhyme_check`)**: Toggleable **`Voice Rescue`** (`85 Hz` rumble HPF, `+3.5 dB` vocal presence boost, and crisp saturation/leveling), **`Voice Gain (dB)`**, **`Beat Boost (dB)`**, **`SFX Level`**, and **`Loop Tail Fade`**, matched across Preview and Export.
   - **`ProceduralBeatSynthesizer` (12-Preset Studio Beat Maker)**: Streams 48 kHz stereo multi-bar loops into SHA-256 cached `.wav` files (`cacheDir/synth_beats/`) with 12 presets (`Manila 92`, `Griselda 86`, `Boom Bap 90`, `Trap 136`, `Chopper 140`, `Cypha 94`, `Drill 142`, `G-Funk 96`, `Lo-Fi 84`, `Phonk 130`, `Soul 88`, `Rage 152`), 12 `InstrumentVoice` chord timbres, 5th **Cowbell** drum lane, `BeatPunch` (`Normal` / `Heavy` / `Boom`), parallel drum compression, gliding 808/sub bass, 1-based `bar_fills`, `reentry_fx` turnaround/riser-crash, optional Vault `*_sample` one-shot overrides, and **4-second Solo Beat Audition**.
   - **`AudioEnvelopeExtractor` (60 Hz Spectrum & RMS Envelope)**: Streams clips up to 15 minutes (`clip_start..clip_end`) into 96-bin RMS envelopes plus 60 Hz low-band kick (`40–160 Hz`), mid-voice (`300 Hz–3.4 kHz`), and 8-bar spectrum bins (`AudioSpectrumFrame`) to drive true audio-reactive equalizers identically in Preview and Export.
   - Supports **Auto-Fade SFX on Clip Cut** (`120 ms` fade-out at transitions) and **Auto-Bleep Censor Ranges** (`15 ms`-ramp `0%` clip ducking + censor tone).

6. **Single-Key ElevenLabs TTS + `-42 dBFS` Silence Trimmer**
   - Configure one ElevenLabs API key, Voice ID, Model ID, speed, and custom pronunciation dictionary in **Settings** (stored locally in DataStore; zero hardcoded keys).
   - Generated audio is cached by SHA-256 hash and automatically stripped of leading/trailing dead air below `-42 dBFS` (preserving a crisp `60 ms` pad) via `TtsSilenceTrimmer`.

7. **3-Layer Freesound CC0 SFX Engine (`FreesoundSfxRepository`)**
   - Supports named SFX cues (`WHOOSH_CUT`, `POP_CALLOUT`, `DING_SUCCESS`, `BUZZ_ERROR`, `SUB_BASS_IMPACT`, `HEARTBEAT_THUMP`, `TENSION_RISER`, `DRAMATIC_BOOM`), custom queries, or Vault filenames.
   - Resolution order: **Zero-Copy Media Vault** exact/case-insensitive match → **Freesound API v2 (CC0)** cached MP3 preview → **Offline Procedural PCM Synth** fallback.

8. **Strict JSON Validator, Pre-Flight Diagnostics & Multi-Episode Batch Import**
   - `RhymeJsonParser` catches common LLM schema mistakes (e.g., `"clips"` instead of `"items"`, `"script"`/`"dialogue"` instead of `"narration"`, inverted `clip_end < clip_start`, missing `"mode"`), runs pre-flight diagnostics (page gaps, non-monotonic `@sec` timestamps, orphan tags, `> 7` colors per page, out-of-bounds focus callouts, static hook banner counts), and auto-detects multi-episode scripts (`{ "episodes": [...] }` or `[...]`) with 1-tap **Add All X to Batch Queue**.
   - `ActionTraceLogger` records live `[JSON_PARSE]`, `[DURATION_CLAMP]`, `[VAULT_RESOLVE]`, `[PREVIEW_TIMELINE]`, and `[AUDIO_EXPORT]` events inside the top-bar **Logs** sheet.

9. **Foreground Batch Export, Clean Metadata Muxer, Thermal Guard & `.SRT` Sidecars**
   - `ExportForegroundService` renders single cuts or a full Batch Queue sequentially (`8 / 12 / 16 Mbps`, `30 / 60 fps`) into `Movies/ViralCutStudio`, cleans up temporary pre-mix WAVs, cools down between clips when thermal status reaches `MODERATE`/`SEVERE`, and optionally exports matching `.srt` subtitle files to `Downloads/ViralCutStudio`.
   - **Strip Export Metadata (Clean MP4)** (`CleanMetadataMuxerFactory`, **ON by default**): Drops container timestamps (`Mp4TimestampData`), GPS coordinates (`Mp4LocationData`), `XmpData`, and encoder/device `MdtaMetadataEntry` signatures while keeping orientation (`Mp4OrientationData`) and structural track metadata.

---

## The 4 Studio Modes

### 1. Rhyme Check Mode (`rhyme_check`)
- **True 3-Layer 1080×1920 Stack**:
  - **Layer 1 (Header + Lyric Card, `48%–56%`, default `54%`)**:
    - Compact `RHYME CHECK` badge, emcee header, optional cyan **Beat Pill** (`● 90 BPM` / `● BEAT`), and a dynamic top-right Scoreboard Box (`count_label`, default `RHYMED SYLS`) with spring pop (`1.0× → 1.14× → 1.0×`) and optional breakdown footer.
    - **4-Bucket Rhyme Tiers**: `[1]...[/1]` **Exact** (filled color pill), `[1~]...[/1~]` **Slant** (dashed/subtle outline pill), `[h1]...[/h1]` **Holorime / Multi-Word Phrase** (continuous underline span across spaces), and `[1+]...[/1+]` **Callback** (dotted/callout pill + `↺`), with **`RhymeMode`** (`Auto`, `STRICT`, `FULL SCHEME`) and optional compact **Legend** bar.
    - **Rhyme Scheme Rail & Connector Arcs**: Toggleable left-margin colored scheme rail (`A/B/C/D` pill markers) and toggleable Bezier **Connector Arcs** linking matching rhyme groups across lines (`show_scheme_rail`, `show_rhyme_arcs`), plus active-bar focus dimming, `"haymaker": true` gold/ember bar emphasis, and `visual_preroll_ms` (`-65 ms` default) anticipation offset.
  - **Layer 2 (Middle Explainer Band, `240px`)**:
    - **Locked Brand Handle**: Persists `"@rhymecheckph"` by default across JSON imports unless overridden by non-empty top-level `"brand_handle"` in JSON (with quick lock/clear controls and 1-tap **`Apply Channel Preset (@rhymecheckph)`**).
    - **True Audio-Reactive Equalizer**: Driven directly by the precomputed 60 Hz mixed audio spectrum envelope (`lowBand` kick glow + `midVoice` + 8-bar spectrum bins) identically in Preview and Export, alongside sequential `PUNCHLINE EXPLAINER` cards (`popup_img`, `popup_title`, `popup_sub`, `popup_sfx`), opening `"hook_banner"` (supports `{SYLLABLE_COUNT}`, `{SLANT_COUNT}`, `{HOLORIME_COUNT}`, `{CALLBACK_COUNT}`, `{TOTAL_HITS}`, `{MULTI_COUNT}` placeholders), and closing `"outro_cta"`.
  - **Layer 3 (Bottom Video Viewport, `~33.5%`)**:
    - Framing presets (`fliptop_clean`, `center_left`, `reset_105`), zoom/pan, **Video Filter** (`Clean`, `Cypher Dark`, `Noir`), and synced `1.0× → 1.07× → 1.0×` zoom-punch + optional `120 ms` **Haymaker Shake** & impact SFX.
- **Interactive Sync, Scrubber & Post-Export Workflow**:
  - **Zoomable `1× / 2× / 4×` Mini Vocal Waveform Scrubber** in Preview with draggable/tappable rhyme pill selection, monotonic timestamp snapping (`snapPillTimestampMonotonic`), and **Undo / Redo** history.
  - **Pre-Flight Status Chip** inside Preview flags page gaps, non-monotonic `@sec`, unclosed tags, excess colors, or static hook mismatches.
  - **Studio Beat Sync & Pro DSP**: Switch between all 12 Beat Synth presets, `InstrumentVoice` (12 chord voices), `BeatPunch` (`Normal` / `Heavy` / `Boom`), `reentry_fx`, Vault drum overrides, **Tap Tempo / Match BPM / ±25 ms / ±100 ms Beat Nudge**, **`Audition Beat (Solo 4s)`**, **Beat Drops (`Fade / Tape Stop`)**, and **Pro Master Bus & Vocal Rescue** sliders.
  - **Copy Upload Caption + Pinned Legend**: 1-tap button on the Export Complete card copies formatted FlipTop/Tagalog breakdown stats, key legend (`■ Exact · ▢ Slant · ▬ Phrase · ↺ Callback`), hashtags, and active brand handle.

### 2. Movie Recap Mode (`movie_recap`)
- Muted auto-cut scenes from long source videos in `9:16` vertical or `16:9` widescreen (`Clean Center-Crop` or `Letterbox Dark`).
- Per-scene **ElevenLabs TTS** synthesis with auto-fit timing (`Auto-Fit Clip End` or `Speed Fit 0.85×–1.20×`), monetization length warning (`> 6s`), `RecapColorPreset` (`CLEAN`, `CINEMATIC_WARM`, `NOIR`), looped BGM (`0%–40%`), per-scene SFX cues + offset, and proportional timed bottom captions.

### 3. Viral Ranking Mode (`ranking`)
- **Exact 9:16 Formula & Clean Minimal Layout (`clean_minimal_frame`)**:
  - Solid `#000000` top bar (`Y = 0..340/350px`) with centered multi-color 2-line title (`[#FACC15]Football[/] [#EF4444]Moments[/] 💀`) and optional `clean_minimal_frame` mode that removes grid lines, neon viewport borders, and top progress bar collisions, paired with heavy display typography and optional `video_color_boost` / `brand_watermark`.
  - Strictly clipped bottom video viewport (`zoom`, `offset_y`, `crop_x`, `crop_zoom`, `flip_h`) with rank overlay composited cleanly above spotlight & host layers.
- **Sequential 3-Phase Per-Item Timeline (`RankingTimelinePlan`)**:
  - Eliminates video cutoffs and mid-action overlap via sequential phases: **Phase A** (`white_intro_card`, 1:1 TTS-synced or timed white card reveal with bold `white_card_words`) → **Phase B** (100% raw `VIDEO_CLIP` + optional `FREEZE_HOLD` / `climax_bw_drop`) → **Phase C** (`post_clip_meme` cutaway reaction with `PUNCH_IN` / `SHAKE_POP` zoom & SFX). Fully backward-compatible when Phase A/C fields are omitted.
- **TTS-Synced Word Captions & Interactive Viewport Focus Callouts**:
  - Proportional punctuation-weighted word-sync captions (`clip_caption`, `clip_caption_2` + `clip_caption_2_offset_sec`, `caption_y` safe-zone clamped) and kinetic bottom captions (`kinetic_bottom_captions`).
  - **`focus_callout`** (`circle` ring, `arrow` pointer, or `question` mark `?` with `start_sec`, `end_sec`, `x`, `y`, `radius`/`rx`/`ry`, `angle`, `color`) editable via an **Interactive Tap-to-Place Callout Placer** directly on the Preview canvas (including caption collision guard).
- **Multi-Style AI Meme Overlays (`meme_overlays` & `post_clip_meme`)**:
  - Mix Vault images or Cloudflare FLUX.1-schnell AI reaction visuals in 4 overlay styles (`Ghost Blend`, `Full Cutaway`, `Sticker Pop`, `Host Cutaway Pop`) and 8 `MemeArtStyle` styles (`Anime Shock`, `Claymation`, `Classical Oil`, `Cursed Fisheye`, `Comic Pop`, `Surreal Collage`, `Goofy 3D`, `16-Bit Pixel`, or `Auto Rotate`), plus 1-tap **`Pre-Fetch All Memes`** before Preview/Export.
- **Orders, Vault/Procedural BGM & Creator FX**:
  - Supports `Top Down (1 → N)`, `Countdown (N → 1)`, and `Blind / Custom` (`CUSTOM_ORDER`), `Black Cut` / `White Bloom` flash styles, `"flash_sfx"`, `sfx_cut_on_transition` (`120 ms` auto-fade), `Impact FX` (`Zoom Punch`, `Micro Shake`), **Auto-Bleep Ranges**, **Automatic Per-Clip TTS Speed-Fit** (`tts_speed` up to `1.28×`), layered `"sfx_events"`, and **`auto_vault_bgm`** (`RankingBGM` folder playback with `RankingBgmVibe` procedural fallback: `Chill Default`, `Chaos Phonk`, `Hype Trap`, `Comedic Bounce`).
- **Opt-In 2.5D Host Mascot, V3.5 Overdrive & Hygiene Shields (default OFF / `1.00×` except Clean Metadata)**:
  - **2.5D Host Mascot** (`Reaper`, `Cyber Mech`, `Noir`, `Anubis`, `Alien`, `Donut Man`), 6 color themes, 5 stages, and deterministic **2-Beat Auto-Choreographer** with TTS RMS lip-sync.
  - **V3.5 Overdrive**: `0.85s` Cold-Open Peak Teaser (`auto_teaser_enabled`), `FREEZE_HOLD` spotlight (`freeze_spotlight_enabled`), 4-corner safe **`host_roaming_enabled`**, **`card_takeover_enabled`**, `heavy_edit_polish`, and 5 procedural `viewport_texture` overlays.
  - **Audio & Visual Hygiene Shields**: `clip_audio_pitch` / `clip_pitch_auto_vary`, `clip_playback_speed` (`1.00×–1.08×`), `clip_anti_music_eq` (`140 Hz–6 kHz` dialogue bandpass), `visual_shield_enabled` (`1.08×` micro-crop + micro-grain), per-clip `Flip H`, and non-blocking **`>5.5s raw`** duration badge.

### 4. Reaction Mode (`reaction`)
- Dual Zero-Copy SAF video inputs (`Source Video` + `Reactor Cam`) synced with an adjustable `reactor_start_ms` offset (`±100 ms` / `±500 ms` nudge).
- **Split-Screen** (`0.40–0.60` ratio, Top/Bottom swap, multi-color hook banner) or **Picture-in-Picture** (`25%–45%` scale in any of the 4 corners), with independent `zoom`, `offset_y`, and `Source / Reactor` audio mixer sliders.

---

## How the App Works (5-Tab Workflow)

| Tab | Purpose |
| :--- | :--- |
| **Studio** | Pinned JSON Quick Bar (`JSON ↑`, `Paste`, `Clear`, `Apply`), **Mode strip + Step 1 (Script & JSON)** with `Load Sample / AI Schema`, Validator Hints, **Pre-Flight Diagnostics**, and Multi-Episode Batch Queue import; **Step 2 (Media Vault & Source Clips)** for zero-copy folders (`RankingBGM`, `RankingSFX`, `RankingMemes`, battles, movies) + **`Pre-Fetch Memes`**; **Step 3 (Quick Settings)** accordions for `Framing & Style` (Rhyme framing presets, 4-bucket `RhymeMode`, scheme rail/arcs, visual pre-roll, locked brand handle & `@rhymecheckph` channel preset; Ranking `clean_minimal_frame`, Host Mascot, V3.5 Overdrive, Visual Shield), `Audio, BGM & SFX`, and `Brand Presets & Drafts`. |
| **Preview** | Interactive 60fps 9:16 / 16:9 stage synced with Media3 `ExoPlayer` (`-2s / Play / +2s`, `0.5×–1.0×` speed, **Safe-Zone** guides `Off / YT Shorts / TikTok / Reels`, and **Tap-to-Place Focus Callout** overlay). Includes the **Pre-Flight Status Chip**, **Zoomable `1×/2×/4×` Mini Vocal Waveform Scrubber** with Undo/Redo & pill snap, **Beat Sync & 12-Preset Beat Maker** (`Audition Beat (Solo 4s)`, `BeatPunch`, `InstrumentVoice`, `reentry_fx`, Tap Tempo, Match BPM, Beat Drops), **Pro Master Bus & Vocal Rescue**, ElevenLabs TTS generation, and per-item Ranking FX / Meme / Phase A-B-C / Bleep controls. |
| **Export** | Configure bitrate (`8M / 12M / 16M`), frame rate (`30 / 60 fps`), **`.SRT` Subtitles**, and **Strip Export Metadata (Clean MP4)** (default ON), run single or Batch Queue exports, and use **`Copy Upload Caption + Pinned Legend`** on completed Rhyme Check renders. |
| **Videos** | Browse a **2-column video grid** of exported MP4 files in `Movies/ViralCutStudio/` with thumbnails, durations, in-app playback dialog, share, and delete. |
| **Settings** | **Studio Appearance** (`Dark Studio`, `Light Clean`, `System`), **ElevenLabs TTS** config + pronunciation dictionary, **Freesound API** key + cache stats, **Cloudflare Workers AI** Account ID / API Token + connection test + meme cache stats, **Locked Rhyme Brand Handle** (`@rhymecheckph` default), **Channel Brand Presets** CRUD, and default export preferences. |

### Quick JSON & Markup Syntax Reference
- **4-Bucket Rhyme Tags (`rhyme_check`)**:
  - Exact syllable/word: `[1]la[/1]` or `[1@0.95]la[/1]`
  - Slant rhyme: `[1~]rap[/1~]` or `[1~@1.20]rap[/1~]`
  - Holorime / multi-word phrase: `[h1]walang hanggan[/h1]` or `[h1@1.80]walang hanggan[/h1]`
  - Callback rhyme: `[1+]kanan[/1+]` or `[1+@2.20]kanan[/1+]`
  - Group IDs `1..12` set palette colors; adjacent tags inside a single word stay atomic when wrapping lines.
- **Rhyme Check Visual, Branding & DSP Fields**:
  - Root: `"brand_handle"`, `"count_label"`, `"rhyme_mode": "strict" | "full_scheme"`, `"show_legend"`, `"show_scheme_rail"`, `"show_rhyme_arcs"`, `"visual_preroll_ms"`, `"voice_rescue"`, `"voice_gain_db"`, `"beat_boost_db"`, `"sfx_level"`, `"loop_tail_fade"`, `"hook_banner"` (supports `{SYLLABLE_COUNT}`, `{SLANT_COUNT}`, `{HOLORIME_COUNT}`, `{CALLBACK_COUNT}`, `{TOTAL_HITS}`, `{MULTI_COUNT}`), `"outro_cta"`, `"popup_sfx"`, `"video_filter": "clean" | "cypher_dark" | "noir"`, `"haymaker_shake"`, `"haymaker_sfx"`.
  - Beat Sync & 12-Preset Synth: `"beat"`, `"beat_bpm"`, `"beat_speed"`, `"beat_offset_ms"`, `"beat_volume"`, `"beat_ducking"`, `"beat_breaks": [{ "start", "end", "resume_at", "sfx", "fx": "fade" | "tape_stop" }]`, and `"beat_synth": { "preset": "manila_underground_92" | "griselda_boombap" | "classic_boombap" | "hard_trap" | "chopper_dark" | "old_school_cypha_94" | "drill_manila_142" | "westcoast_gfunk_96" | "lofi_dusty_84" | "memphis_phonk_130" | "soul_chop_88" | "doubletime_rage_152", "bpm", "swing", "bars", "instrument_voice", "beat_punch": "normal" | "heavy" | "boom", "cowbell", "reentry_fx", "vinyl_crackle", "lofi_grit", "sidechain_duck", "snare_reverb", "bass_glide_ms", "kick", "snare", "hat", "open_hat", "bar_fills", "bass_notes", "chords", "kick_sample", "snare_sample", "hat_sample", "open_hat_sample" }`.
- **Ranking 3-Phase, AI Meme, Callout & Hygiene Fields (`ranking`)**:
  - Root: `"clean_minimal_frame"`, `"kinetic_bottom_captions"`, `"auto_vault_bgm"`, `"bgm_vibe": "default" | "chaos_phonk" | "hype_trap" | "comedic_bounce"`, `"tts_speed"`, `"allow_procedural_bgm_fallback"`, `"video_color_boost"`, `"brand_watermark"`, `"flash_style": "black" | "white_bloom"`, `"show_empty_rank_slots"`, `"flash_ms"`, `"flash_sfx"`, `"flash_sfx_volume"`, `"sfx_cut_on_transition"`, `"show_commentary_captions"`, plus V3.5/V3.5.2 host, overdrive, and hygiene shields (`"strip_export_metadata"`, `"clip_audio_pitch"`, `"clip_pitch_auto_vary"`, `"clip_playback_speed"`, `"clip_anti_music_eq"`, `"visual_shield_enabled"`).
  - Per item: `"white_intro_card"`, `"white_card_sync_tts"`, `"white_card_duration_ms"`, `"white_card_words"`, `"clip_caption"`, `"clip_caption_2"`, `"clip_caption_2_offset_sec"`, `"caption_y"`, `"crop_x"`, `"crop_zoom"`, `"climax_bw_drop"`, `"climax_bw_duration_sec"`, `"climax_emoji"`, `"focus_callout": { "type": "circle" | "arrow" | "question", "x", "y", "start_sec", "end_sec", "color", "radius", "rx", "ry", "angle", "stroke_width" }`, `"meme_overlays": [{ "img", "prompt", "style": "ghost_blend" | "cutaway_full" | "sticker_pop" | "host_cutaway_pop", "art_style", "offset_sec", "duration_sec", "opacity" }]`, `"post_clip_meme": { "img", "prompt", "duration_sec", "sfx", "sfx_volume", "zoom_style": "punch_in" | "shake_pop", "art_style" }`, `"impact_fx"`, `"bleep_ranges"`, `"sfx_events"`, `"flip_h"`.
- **Multi-Episode Batch JSON**: Wrap multiple project objects inside `{ "episodes": [ ... ] }` or pass a root JSON array `[ { ... }, { ... } ]`.
- **Inline Multi-Color Text (`ranking` / `reaction`)**: `[#FACC15]Yellow[/] [#EF4444]Red[/] 💀` supports hex color spans plus native emojis.
- **Flexible Timestamps**: Accepts numbers in seconds (`485.2`) or strings (`"08:05.2"`, `"01:02:03.5"`).

---

## Building on GitHub Actions & Local CLI

This repository includes `.github/workflows/android-build.yml`, configured for **JDK 21** and Android Gradle build/test automation.

### Automatic Debug APK & Unit Tests
Every `push` or `pull_request` to `main` / `master` (or manual **Run workflow** in the GitHub Actions tab):
1. Restores `.env` from `.env.example` and decodes `debug.keystore.base64` into `debug.keystore` (ignored by git).
2. Runs all JVM & Robolectric unit tests (`./gradlew testDebugUnitTest`).
3. Builds the installable Debug APK (`./gradlew assembleDebug`).
4. Uploads the APK as an Action Artifact named **`ViralCut-Studio-debug-apk`** and test reports under **`unit-test-reports`**.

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

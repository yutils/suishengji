# SuiShengJi (随声记) — Offline Chinese & English Speech-to-Text for Android

> **Open-source, 100% on-device, free forever, and account-free.** SuiShengJi is an Android voice-to-text app powered by [TinyASR](https://github.com/dkaraush/tinyasr) INT4 Zipformer models. Both a Chinese model pack and an English model pack ship **inside the APK**, so you can switch between Chinese and English offline with zero downloads and zero cloud uploads.

[![License: Apache-2.0](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-3ddc84.svg)](https://developer.android.com)
[![arm64-v8a 16KB](https://img.shields.io/badge/ABI-arm64--v8a%20(16KB%20pages)-brightgreen.svg)](#device-compatibility)
[![Engine: TinyASR](https://img.shields.io/badge/Engine-TinyASR%20INT4-0f766e.svg)](https://github.com/dkaraush/tinyasr)

- **Repository**: https://github.com/yutils/suishengji
- **Project Website (GitHub Pages)**: https://yutils.github.io/suishengji/ (root `index.html`)
- **中文 README**: [README.md](README.md) ｜ **Privacy Policy**: [English](docs/PRIVACY_POLICY.en.md) · [简体中文](docs/PRIVACY_POLICY.md)
- **Downloads (APK)**: https://github.com/yutils/suishengji/releases

## Highlights

- **Two model packs built in, tiny footprint** — Chinese (`zh.tzf`, native `zh-Hans` Simplified and `zh-Hant` Traditional with native Chinese punctuation/quote rules) and English (`en-es-it-pt.tzf`, using `en`) ship pre-bundled. The entire install APK with both models is only around **~83 MB**, compared to hundreds of MB or GB for typical Whisper deployments.
- **Instant CN / EN switching & auto language ID** — Switch between Chinese and English right on the home screen. Multiple models are cached in an LRU pool (up to 2 resident models) so switching languages after warm-up is **instant, with no model reload**. For imported audio files, optional **on-device tinylid** language identification (78 languages, Silero VAD-filtered) automatically routes Chinese audio to the Chinese model and English audio to the English model.
- **Bilingual app UI (中文 / English)** — Switch interface language under *Settings → Appearance → UI Language* (Follow system / 中文 / English). Menus, dialogs, tabs, export templates and notifications update instantly without restarting.
- **Streaming draft + second-pass full-context refinement** — Live transcription shows committed words, open partials and tail predictions as you speak. Draft text is auto-saved to the local database every 10 seconds so nothing is lost. On stop, the draft is saved immediately and a high-accuracy full-context beam-search pass runs in the background, with a built-in **character-level Diff view** to compare Draft vs Refined.
- **Native hotword biasing + post-correction rules** — Uses TinyASR's native `set_context(title, description, caption, score)` API with tiered internal weights (title 2.0, caption 1.3, description 1.0) for names, brands and jargon, plus an optional post-decode replacement table for stubborn homophone mistakes.
- **Word-level timestamps & playback** — Tap any sentence to jump playback to its exact timestamp, drag the vector waveform, adjust playback speed, and follow karaoke-style word highlighting. Exports **TXT, Markdown, SRT, WebVTT, JSON and CSV (UTF-8 BOM)**, plus batch ZIP export — all via Android's Storage Access Framework (no storage permissions).
- **Text toolbox & local insights** — Simplified/Traditional text conversion, conservative filler-word cleanup, smart punctuation and CJK/Latin spacing, percentage digit conversion, one-tap PII masking (phone/ID/email/bank card), rule-based speaking-rate charts, top keywords and action-item candidates (clearly labeled as local rule-based extraction, not cloud AI).
- **Quote posters & open-source sharing** — Render 1080×1440 quote posters locally (4 themes, privacy masking by default) with a scannable QR code linking directly to this open-source project. No referral codes, no referral passwords.

## Screenshots

<table align="center">
  <tr>
    <td align="center"><img src="docs/screenshots/home_zh.png" width="240" alt="Home in Chinese"><br><sub><b>Chinese Home · Instant Language Switch</b></sub></td>
    <td align="center"><img src="docs/screenshots/detail_en_result.png" width="240" alt="Transcript detail"><br><sub><b>Waveform Player · Refined Segments</b></sub></td>
    <td align="center"><img src="docs/screenshots/home_en.png" width="240" alt="Home in English"><br><sub><b>English UI · Bilingual Mode</b></sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/share.png" width="240" alt="Share and open source"><br><sub><b>Share & Open Source · No Invite Codes</b></sub></td>
    <td align="center"><img src="docs/screenshots/settings_en.png" width="240" alt="Settings"><br><sub><b>Preferences · Model & Locale Settings</b></sub></td>
    <td align="center"><img src="docs/screenshots/poster_sample.png" width="240" alt="Quote poster"><br><sub><b>1080×1440 Quote Poster Rendered Locally</b></sub></td>
  </tr>
</table>

## Build Variants

The project uses a **single flavor** (no `store`/`pure` split): `assembleRelease` builds the one release APK directly.

| Variant | Task | Permissions | Ads |
|---|---|---|---|
| **`release`** | `assembleRelease` / `bundleRelease` | Declares `INTERNET` **only for GitHub update checks & APK downloads**; ASR itself never uses network | `ENABLE_ADS=false`, uses `NoOpAdProvider` (zero ad SDKs bundled) |

Even when ads are enabled in a custom fork, they only initialize **after explicit privacy policy consent**. Choosing "Decline (Offline Only)" on first launch never blocks any transcription feature.

## Measured On-device Benchmarks

| Test | Device | Result |
|---|---|---|
| English MP3 (explicit `en`) | Z Flip5 (built-in `en-es-it-pt.tzf`) | 18.7 s audio transcribed at **44.30× real-time**, with native capitalization and punctuation |
| Auto CN/EN on English audio (default set to `zh-Hans`) | Z Flip5 | tinylid detected **English (88%)**, routed to English model automatically at **44.83× real-time** |
| Auto CN/EN on Chinese audio (default set to `en`) | Z Flip5 | tinylid detected **Chinese (96%)**, routed to Chinese model automatically at **29.03× real-time** |
| Language switching overhead | Both devices | Dual-model LRU cache (up to 2 resident models) keeps warm models in memory: switching back and forth between Chinese and English requires **no model reload** |

Additional real-device results (Samsung Galaxy Z Flip5, Snapdragon 8 Gen 2, Android 15):
- Chinese streaming draft CER: **3.94%** on a 127-char test script.
- Chinese second-pass full-context refinement: **21.56× real-time** (1.34 s for 28.8 s audio), producing tinypar paragraphs and 126 timestamped word units.
- MP3 file import transcription (MediaCodec decode + resample to 16 kHz): **35.11× real-time**, CER **4.72%**.
- Xiaomi Mi 10 (Snapdragon 865, MIUI 14 / Android 13): full SAF import, decode and refinement flow verified working; 28.8 s audio completed in ~9.4 s including initial model load.

## Automatic Updates (versionCode mapping)

- In `app/build.gradle.kts`, set `versionCode` only. `versionName` is derived automatically as `major = code / 100`, `minor = (code / 10) % 10`, `patch = code % 10` (e.g. code `1` -> `0.0.1`, `12` -> `0.1.2`, `206` -> `2.0.6`, `1234` -> `12.3.4`).
- When publishing a GitHub Release, use tag `0.0.1` (numeric) and release title `v0.0.1` (with `v`), and attach the signed APK to the release assets.
- On startup the app silently checks `yutils/suishengji` releases in the background: it prompts only when a newer release exists, and stays completely silent on network errors or when up to date. To avoid `api.github.com`'s 60 req/hour anonymous IP rate limit on shared proxies, it prefers public `github.com` endpoints (`releases/latest` redirect for the formal release tag, `expanded_assets` for APK assets/size/SHA-256, and `releases.atom` for notes) and falls back to the REST API. Manual checks are available in *Me -> About -> Check for Updates* (unreachable network and rate-limit failures are reported distinctly). Updates download with HTTP Range resume, automatic stall retries and SHA-256 verification, then launch the system package installer via FileProvider.

### Project Website (GitHub Pages)
The repository root contains `index.html` — a bilingual (中文 / English) landing page with an auto-resolving "Download Latest" button (queries GitHub Releases API and falls back to the Releases page if unavailable), real-device screenshots, and inline SVG architecture & pipeline diagrams. To publish it: **Settings → Pages → Deploy from a branch → `main` / `(root)`**; it will be served at `https://yutils.github.io/suishengji/`. A `.nojekyll` file is included so no Jekyll build is needed.

## Quick Build from Source

The repository already includes the prebuilt ARM64 static engine library (`app/src/main/cpp/prebuilt/arm64-v8a/libtinyasr.a`) and all model assets, so **you do not need Rust installed** to build the app.

### Prerequisites
- JDK **17+** (Gradle Daemon uses JDK 25 via `gradle/gradle-daemon-jvm.properties`, or Android Studio JBR)
- Android SDK **35** (`compileSdk` is 37), NDK **27.0.12077973**, CMake **3.22.1**
- Gradle **9.9.4** + AGP **9.5.3** + Kotlin/Compose plugin **2.5.0** (via wrapper)
- Internet access on the first Gradle run to fetch standard Jetpack Compose / AndroidX dependencies from Google Maven & Maven Central

### Commands

```bash
# Release APK (no ads; INTERNET is used only for GitHub update checks)
./gradlew :app:assembleRelease

# AAB bundle
./gradlew :app:bundleRelease

# Unit tests + release builds staged into dist/
bash scripts/build-release.sh
```
On Windows use `gradlew.bat` instead of `./gradlew`.

**Release signing rule**: if `app/doc/yujingtest.jks` exists locally, Release builds sign with it (store/key password `123456`, alias `test`). If the file does not exist (e.g. after a fresh clone), Release automatically falls back to debug signing so anyone can build out of the box. `*.jks` is git-ignored and never committed.

To recompile `libtinyasr.a` from the pinned Rust source yourself, install Rust with `aarch64-linux-android` target and run `bash scripts/build-engine.sh`.

## Bundled Models & Licenses

Pinned TinyASR upstream commit: `c2e03f26442ab2e4b9e14c3919a85eede2f86d84` (officially licensed under **Apache-2.0** since 2026-12-29; C ABI v10). All model files are hash-verified by `scripts/verify-model-assets.py` during release builds.

| Asset | Role | License |
|---|---|---|
| `zh.tzf` | Chinese model (`zh-Hans`, `zh-Hant`) | Apache-2.0 (TinyASR) |
| `en-es-it-pt.tzf` | English model (`en`, also bundles `es`, `it`, `pt` tags) | Apache-2.0 (TinyASR) |
| `tinypar.tpar` | All-language paragraph splitting (~790 KB) | Apache-2.0 (TinyASR) |
| `silero_vad.onnx` | Voice activity detection | MIT (Silero Team) |
| `tinylid.bin` | 78-language spoken language ID | Apache-2.0 (TinyASR) |
| OpenCC char tables / ZXing Core | Script conversion / QR codes | Apache-2.0 |

Training corpus attribution (per upstream README): TinyASR models were trained primarily on **YODAS v3 (ESPnet, CC BY 3.0)**; see [`NOTICE`](NOTICE) and the [dataset card](https://huggingface.co/datasets/espnet/yodas3) for per-source attribution.

SuiShengJi's own source code is licensed under **Apache License 2.0** ([`LICENSE`](LICENSE)).

## Honest Limitations

- **Per-session single language**: TinyASR sessions decode one language tag at a time. Switching between Chinese and English across sessions/files is instant, and file import supports auto language ID, but intra-sentence code-switching does not swap models mid-sentence (the Chinese model still handles occasional English loanwords in Chinese speech).
- **Manual speaker tags**: Speaker labels are manual annotations, not voiceprint diarization (clearly labeled in-app).
- **System speech service**: A standard `RecognitionService` is implemented, which works with keyboards/apps using standard `SpeechRecognizer`. Some third-party IMEs call their own proprietary cloud voice services and ignore the system default engine.

## Device Compatibility

- Android **8.0+ (API 26)**, `arm64-v8a`; AOSP-based HarmonyOS 4.x and earlier (not HarmonyOS NEXT, which cannot run APKs).
- ELF 16KB page-size aligned (`max-page-size=16384`, verified `0x4000`).
- Portrait lock is enabled by default (configurable in Settings).
- Built-in keep-alive guidance for Xiaomi/Redmi (HyperOS/MIUI), Huawei/Honor, OPPO/OnePlus/realme, vivo/iQOO, Samsung One UI and Meizu.

## Contributing

Stars ⭐, issues and pull requests are welcome at https://github.com/yutils/suishengji ! When reporting bugs, please attach the in-app diagnostic summary (Settings → About → Copy Diagnostics), which contains only device/OS/memory/engine info and **never** any of your transcript text.

# Privacy Policy — SuiShengJi (随声记)

**Effective date:** December 31, 2026  
**Open-source repository:** https://github.com/yutils/suishengji

SuiShengJi is a free, open-source, offline-first speech-to-text application for Android. It does not require account registration, sign-in, phone numbers, or personal identity information.

## 1. Audio and Transcripts Stay on Your Device

- Live microphone recording, streaming recognition, second-pass full-context refinement, imported file transcription, text cleanup, keyword insights, and share-poster rendering all run **locally on your phone's processor**.
- Audio recordings and transcripts are stored in the app's private sandbox directory (`files/` and app database) and are **never uploaded** by SuiShengJi to any server operated by the developer. The developer does not operate a transcription backend.
- You can delete individual transcripts (moved to a 30-day local Trash or permanently deleted along with audio) or wipe all local transcripts and audio at any time in Settings.
- Android Auto Backup is disabled for transcripts, databases, model files, and shared preferences via `data_extraction_rules.xml`.

## 2. Permissions and Why They Are Used

| Permission | Purpose | When requested |
|---|---|---|
| `RECORD_AUDIO` | Capture microphone audio for offline transcription | Only when you tap Start Recording |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MICROPHONE` | Keep offline transcription running reliably when the screen is off or the app is in background, with a visible notification | Automatically during background recording |
| `POST_NOTIFICATIONS` (Android 13+) | Display foreground recording status and pause/stop controls | Optional; recording still works if declined |
| `INTERNET` / `ACCESS_NETWORK_STATE` | Used **exclusively to check for and download app updates from GitHub** (GitHub API and release APK download URLs). Requests are anonymous and carry no personal data, audio, or transcripts | Declared in Manifest; update checks are silent if offline |

SuiShengJi deliberately **never requests**: Contacts, Call logs, SMS, Precise location, Read/Write external storage (all file import/export uses Android's Storage Access Framework), `QUERY_ALL_PACKAGES`, System alert window (overlay), or Camera.

## 3. Advertising and Third-party SDKs

- By default, the delivered builds use `NoOpAdProvider` and bundle **no third-party advertising SDK, analytics SDK, or push SDK**.
- If you tap **"Decline (Offline Only)"** on the first-launch privacy dialog, no advertising SDK will ever be initialized, and all offline transcription features remain 100% free and fully functional.
- If a future distribution explicitly integrates a third-party ad SDK, that SDK will only be initialized **after** you explicitly consent to the Privacy Policy, and its details (name, vendor, data collected, privacy policy URL) will be listed in `docs/THIRD_PARTY_NOTICES.md` and the in-app SDK list before release. Even then, transcription audio and transcripts are never part of ad requests.

## 4. Local Insights, Templates, and Sharing

- Keyword frequency, speech pace charts, and key-point/action-item candidates are computed **locally by deterministic rule-based algorithms** on your device. No transcript text is sent to any LLM or cloud API.
- When you export (TXT, Markdown, SRT, VTT, CSV, JSON, ZIP) or share a quote poster, files are written to the location you choose via the system document picker or saved to your gallery via MediaStore. Sharing to other apps happens through the Android system share sheet under your explicit action.

## 5. Open-source Transparency

The complete source code, pinned TinyASR model hashes, and this policy are publicly auditable at:
https://github.com/yutils/suishengji

If you have privacy questions or find an issue, please open an issue at https://github.com/yutils/suishengji/issues .

## 6. Update Checks and APK Downloads

SuiShengJi is distributed as a free, open-source app via GitHub without bundled ad SDKs. The `INTERNET` permission is used **only to check for and download updates from GitHub**:
- After you dismiss the initial privacy dialog, the app makes one anonymous background request to `https://api.github.com/repos/yutils/suishengji/releases` to check whether a newer release exists. Network failures are silent and never show an error popup during automatic checks.
- Manual checks are available under *Me -> About -> Check for Updates*. If GitHub cannot be reached during a manual check, the app tells you that it cannot reach GitHub.
- Downloading an update fetches the APK from GitHub's release download URLs and invokes Android's system package installer. Any installation confirmation or OS-level permission prompt is handled natively by the system installer interface.

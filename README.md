# TG Lite — Ultra-Lightweight Telegram Client for Android 7.0+ (API 24+)

Minimalistic, debloated Telegram client built directly on **TDLib** with pure Android Framework Views (zero AppCompat, zero Material, zero Compose, zero Firebase/GMS).

## Key Optimizations
- **~25 MB Total PSS RAM** on Android 7.1.2 (`armeabi-v7a`) with TDLib running.
- **< 10 MB per-ABI APK** (`armeabi-v7a` / `arm64-v8a`) with R8 Full Mode.
- **100% Debloated**: No Stories, no WebView (links open in external browser with strict `http`/`https` scheme validation), no VoIP/WebRTC, no Lottie/TGS animations, no Mini Apps / Wallet / Stars, no background services.
- **Privacy & Features**:
  - **Ghost Mode (Режим невидимки)**: hides online status and suppresses read receipts (`ViewMessages`).
  - **Message Actions**: long-press to copy text, delete for self, or delete for everyone.
  - **Local Encryption**: TDLib SQLite metadata encrypted with a per-device 256-bit random key; `allowBackup="false"`, `usesCleartextTraffic="false"`.
  - **Settings**: font size, photo auto-download (OFF by default), cache TTL, one-tap cache wipe, custom `api_id` / `api_hash`.

## Build
1. Configure Android SDK in `local.properties` (`sdk.dir=...`).
2. Optionally add `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD` to `local.properties` for release signing.
3. Run `./gradlew assembleRelease`.

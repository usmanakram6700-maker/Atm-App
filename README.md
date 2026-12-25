# ATM Watcher (`com.usman.atmwatcher`)

An Android (Kotlin + Jetpack Compose) Accessibility Service app that monitors the official UBL ATM Monitoring app **purely by reading what is already visible on screen** and raises local alarm-style alerts when an ATM goes down, a hardware device turns red, cash drops below your thresholds, or the login session expires.

---

## Privacy & Security Guarantees

- **Zero bank/monitoring network traffic**: ATM Watcher **never** calls any banking or ATM-monitoring API, backend server, or endpoint.
- **No credential handling**: Never reads password fields (`isPassword == true` nodes are skipped), never stores passwords or OTPs, and never attempts auto-login.
- **Single-app scope**: Strictly ignores every app except the exact package name you configure in Settings.
- **100% local OCR fallback**: On Android 11+, if a screen renders as an opaque canvas or needs Device Health box color sampling, screenshots stay strictly in RAM, are processed offline via Google ML Kit Text Recognition, and are recycled immediately without ever touching disk.
- **Optional Telegram forwarding (off by default)**: If you explicitly opt in and supply your own Bot Token + Chat ID, alert text is sent to `https://api.telegram.org`. Leave it OFF for 100% offline local-only operation.

---

## Opening & Building in Android Studio

1. Open the `Atm App` folder in **Android Studio** (Ladybug / 2024.2+ recommended, JDK 17).
2. Let Gradle sync (uses Gradle 8.9, AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01, Room 2.6.1, WorkManager 2.10.0, ML Kit Text Recognition 16.0.1).
3. Run unit tests (`./gradlew testDebugUnitTest`) or install directly onto your device (`Run > app`).

---

## First-Time Setup on Device

### 1. Confirm Target App Package Name
1. Open **ATM Watcher → Settings**.
2. The target package name is pre-filled as `com.qubits.ubl.atm.prod` (UBL ATM Monitoring — Flutter app). You can edit it if needed.
3. Tap **Save Target & Interval** (keep **Enable OCR Fallback** ON so Device Health box colors and any custom Flutter widgets are always read reliably).

### 2. Allow Restricted Settings (Android 13 / 14 / 15 — Sideloaded APKs)
When installing an APK outside Google Play, Android greys out the Accessibility toggle until you explicitly allow restricted settings:
1. Open **ATM Watcher → Setup** and tap **Open App Info** (or go to **Settings → Apps → ATM Watcher**).
2. Tap the **three-dot menu (`⋮`)** in the top-right corner.
3. Tap **Allow restricted settings** and authenticate with your PIN / fingerprint.

### 3. Enable Accessibility Service
1. Open **ATM Watcher → Setup** (or **Settings**) and tap **Open Accessibility Settings**.
2. Open **Downloaded apps** (or **Installed services**).
3. Select **ATM Watcher Monitor** and switch **Use ATM Watcher Monitor** to **ON**.
4. Return to ATM Watcher — the live status badge will turn green (**Watcher Active**).

### 4. Battery Optimization Exemption (Xiaomi / MIUI / HyperOS)
MIUI aggressively kills background services unless you configure all three settings:
1. **Standard Android exemption**: Tap **Ignore Battery Optimizations** inside ATM Watcher → **Allow**.
2. **MIUI Autostart**: Go to **Settings → Apps → Manage apps → ATM Watcher → Autostart** → turn **ON**.
3. **MIUI Battery Saver**: Go to **Settings → Apps → Manage apps → ATM Watcher → Battery saver** → choose **No restrictions**.
4. **Lock in Recents**: Open the Recent Apps switcher, long-press the **ATM Watcher** card, and tap the **Padlock** icon so MIUI does not swipe-kill it.

---

## Architecture Overview

| Layer | Key Files |
|---|---|
| Accessibility & Polling | `service/AtmAccessibilityService.kt`, `service/WatcherForegroundService.kt`, `worker/WatcherBackupWorker.kt` |
| Parsing & OCR Fallback | `parser/NodeTreeExtractor.kt`, `parser/ScreenParser.kt`, `ocr/OcrFallbackExtractor.kt`, `ocr/ColorSampler.kt` |
| Data & Diff Engine | `model/AtmSnapshot.kt`, `domain/SnapshotDiffEngine.kt`, `domain/MonitoringCoordinator.kt` |
| Persistence | `data/db/AtmWatcherDatabase.kt`, `AtmSnapshotEntity.kt`, `AlertLogEntity.kt`, `data/settings/SettingsRepository.kt` |
| Alerts | `notification/AlertNotifier.kt`, `notification/AlertDismissReceiver.kt`, `notification/TelegramNotifier.kt` |
| Compose UI | `MainActivity.kt`, `ui/MainViewModel.kt`, `ui/screens/AlertLogScreen.kt`, `SettingsScreen.kt`, `OnboardingScreen.kt` |

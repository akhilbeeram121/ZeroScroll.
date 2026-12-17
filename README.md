# ZeroScroll. — Local-First YouTube Shorts & Instagram Reels Blocker

**ZeroScroll.** (`com.akhil.instalight`) is a 100% offline, on-device Android digital wellbeing app that blocks **YouTube Shorts** and **Instagram Reels / short-form video loops** under a strict **single-mode Restricted Timer**, while keeping useful features (Instagram Home feed, DMs, Stories, and regular long-form YouTube videos) usable.

---

## Exact Purpose & Behavior

Unlike standard app blockers that lock the entire Instagram or YouTube app, **ZeroScroll.** enforces granular rules directly on your phone via Android's Accessibility API:

- **Single-Mode Restricted Lock**:
  - When no timer is running (**Standby / Unlocked**), you choose your rules and lock duration (`15m`–`24h` or custom).
  - Once locked, **there is no early unlock, pause, or rule bypass** until the countdown reaches `00:00:00`.
  - Timer state uses monotonic `SystemClock.elapsedRealtime()` anchoring within a boot session (preventing clock-jump bypasses) and restores automatically across device reboots via `BootReceiver` and `StrictFocusForegroundService`.
- **Instagram (`com.instagram.android`)**:
  - **Home Screen Feed**: Scrolling your Home feed (even past inline Reel cards) remains **100% allowed**.
  - **Reels Tab & Explore -> Reel**: Blocked immediately (`GLOBAL_ACTION_BACK`).
  - **Any Opened Reel (DM message, URL link, notification, Home tap, or Profile)**: Plays **only that single Reel** (when *Allow Single Opened Reel / Shared Link* is enabled). The moment you **swipe up or swipe down** (or it auto-advances to another Reel), **ZeroScroll.** automatically hits **Back** (`GLOBAL_ACTION_BACK`) and blocks further Reels until you exit the viewer.
- **YouTube (`com.google.android.youtube`)**:
  - **Regular Videos (`watch?v=`), Home, Subscriptions & Search**: Remain fully playable.
  - **Shorts Tab & Shorts Feeds**: Blocked immediately (`GLOBAL_ACTION_BACK`).
  - **Shared Shorts Links (`youtube.com/shorts/*`)**: Plays only that single Short and exits via Back on any vertical swipe or auto-advance.

---

## Top 3 Benefits

1. **Stops Doomscrolling Without Cutting Off Communication**
   Stay connected on Instagram DMs, Stories, and Home updates—and keep watching educational/long-form YouTube videos—while eliminating infinite vertical video loops.
2. **True Strict Timer Enforcement**
   Only one lock mode exists: once you lock Restricted Mode for your chosen duration, you cannot disable or relax the rules until the countdown completes.
3. **100% Local-First Privacy & Ultra-Low Battery Drain**
   - `INTERNET` and `ACCESS_NETWORK_STATE` permissions are explicitly removed (`tools:node="remove"`) from `AndroidManifest.xml`.
   - Zero analytics, zero crash SDKs, zero cloud sync, and zero risky third-party dependencies.
   - Uses Android's native `NotificationCompat` chronometer countdown (no 1-second background polling) and bounded breadth-first Accessibility inspection scoped strictly to YouTube, Instagram, and Settings reminder checks.

---

## Fixing "Restricted Setting" When Sideloading (WhatsApp / File Manager / Browser)

On **Android 13, 14, and 15+**, if you install an APK sent via **WhatsApp, Telegram, Chrome, or a File Manager**, Android's OS security policy grays out the Accessibility toggle with:

> *"Restricted setting — For your security, this setting is currently unavailable."*

An app **cannot** bypass this Android OS protection programmatically—the user must approve it once in App Info (**takes 10 seconds**):

1. Install the `.apk` on your phone.
2. Open **ZeroScroll.**.
3. On the **Permission Health Check** screen, tap **Open Accessibility** once and tap **ZeroScroll. Guard** so Android triggers/registers the restricted prompt (if not already shown).
4. Return to **ZeroScroll.** and tap **Open App Info** (or open **Phone Settings -> Apps -> ZeroScroll.**).
5. Tap the **⋮ (three dots)** menu in the **top-right corner** -> tap **Allow restricted settings** -> confirm with fingerprint/PIN.
   - *(On some Realme UI / ColorOS / Xiaomi HyperOS / OnePlus phones, the `⋮` menu only appears after you try tapping **ZeroScroll. Guard** in Accessibility once!)*
6. Go back to **Settings -> Accessibility -> Downloaded apps -> ZeroScroll. Guard** and toggle it **ON**.

> **Tip:** Installing directly via **ADB (`adb install`)** or **Android Studio** automatically skips the "Restricted setting" lock completely!

---

## All Ways to Copy & Install on Your Android Phone (After Downloading the Source ZIP)

First, extract the downloaded GitHub source `.zip` (or `git clone` the repository) into a folder on your PC (for example `D:\blocker`).

### Prerequisites (For Building from Source)
- **JDK 17 or JDK 21**
- **Android SDK** (Platform `android-35` and Build-Tools `35.0.0`, installed automatically via Android Studio or `sdkmanager`)
- Create `local.properties` in the project root pointing to your Android SDK, e.g.:
  ```properties
  sdk.dir=C:/Users/<YourUsername>/AppData/Local/Android/Sdk
  ```
- Enable **Developer options** and **USB debugging** on your Android phone (*Settings -> About phone -> tap Build number 7 times -> System / Additional settings -> Developer options -> USB debugging*).

---

### Method 1: Android Studio (Easiest — Skips "Restricted Setting")
1. Open **Android Studio** -> **Open** -> select the extracted project folder.
2. Let Gradle sync finish.
3. Connect your Android phone with a USB cable (approve **"Allow USB debugging?"** on your phone).
4. Select your phone in the top device dropdown and click **Run ▶** (`Shift + F10`).

### Method 2: Command Line USB Install via ADB (Fastest — Skips "Restricted Setting")
From the project root in PowerShell / Terminal:
```powershell
.\gradlew.bat assembleRelease
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r "app\build\outputs\apk\release\app-release.apk"
```
*(Approve the **"Allow USB debugging?"** popup on your phone if prompted.)*

### Method 3: Wireless ADB over Wi-Fi (No USB Cable — Skips "Restricted Setting")
On **Android 11+**:
1. Connect phone and PC to the same Wi-Fi network.
2. On your phone, go to **Developer options -> Wireless debugging** -> turn **ON**.
3. Tap **Pair device with pairing code** and run on your PC:
   ```powershell
   & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" pair <PHONE_IP>:<PAIR_PORT>
   & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" connect <PHONE_IP>:<CONNECT_PORT>
   & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r "app\build\outputs\apk\release\app-release.apk"
   ```

### Method 4: Build APK & Transfer via USB (MTP), Quick Share, WhatsApp, or Drive
1. Build the release APK on your PC:
   ```powershell
   .\gradlew.bat assembleRelease
   ```
   Output APK path: `app\build\outputs\apk\release\app-release.apk` (~1.2 MB, R8-minified).
2. Copy `app-release.apk` to your phone using:
   - **USB File Transfer (MTP)** into `Downloads/`, OR
   - **Windows Quick Share / Nearby Share**, OR
   - **WhatsApp / Telegram / Google Drive** (note: when installing from these apps, follow the **Allow restricted settings** steps above!).
3. Tap the `.apk` on your phone -> allow *"Install unknown apps"* for your file manager/WhatsApp -> install -> follow the **Allow restricted settings** steps above.

---

## Phone Setup & Battery Survival Guide (Realme, OnePlus, Xiaomi, Samsung, Vivo)

To prevent OEM battery savers from stopping the Accessibility Guard or timer notification during long focus locks:

1. **Permission Health Check** (inside **ZeroScroll.**):
   - **Accessibility Guard**: Enable **ZeroScroll. Guard** (use **Open App Info -> ⋮ -> Allow restricted settings** if grayed out).
   - **Battery Optimization**: Set to **Unrestricted** / **No restrictions**.
   - **Notifications** (Android 13+): Allow notifications so the live countdown stays visible.
2. **OEM-Specific Recommendations**:
   - **Realme UI / OPPO ColorOS / OnePlus OxygenOS**: *App Info -> Battery usage -> Allow background activity*, and **Lock** **ZeroScroll.** in your **Recents** view (`⋮ -> Lock`).
   - **Xiaomi MIUI / HyperOS**: *App Info -> Battery saver -> No restrictions*, enable **Autostart**, and lock **ZeroScroll.** in Recents.
   - **Samsung One UI**: *App Info -> Battery -> Unrestricted*, and ensure **ZeroScroll.** is not in *Sleeping* or *Deep sleeping apps*.
   - **Vivo Funtouch / OriginOS**: Allow *High background power consumption* and lock **ZeroScroll.** in Recents.

---

## Architecture & Security Overview

- **Package**: `com.akhil.instalight` (Min SDK 26 / Android 8.0, Target/Compile SDK 35)
- **Stack**: Kotlin, Jetpack Compose + Material 3, MVVM + `StateFlow`, Preferences DataStore, Room DB
- **Key Modules**:
  - `core/model/`: `BlockerConfig`, `AllowedMediaSession`, `ProtectionMode`, `TargetPlatform`
  - `core/utils/`: `UrlParser`, `TimeFormatter`, `PermissionChecker`
  - `data/`: `PreferencesRepository` (DataStore), `StatsDatabase` (Room local stats & history)
  - `service/`: `SocialLiteAccessibilityService`, `ReelsDetector`, `BlockingEngine`, `OverlayGuardManager`, `StrictFocusForegroundService`, `BootReceiver`
  - `ui/`: `MainViewModel`, `DashboardScreen`, `OnboardingScreen`, `HistoryScreen`, `SettingsScreen`
- **Tests**: Run `./gradlew.bat testDebugUnitTest` (13 unit tests covering URL parsing, monotonic/reboot timer persistence, UI tree detection, and blocking/swipe-back decisions).

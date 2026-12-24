# Blackout

A lightweight, **100% offline**, open-source Android app (Kotlin + Jetpack Compose + Material 3) that covers your screen with pure `#000000` black while videos, podcasts, and games keep playing in the background — saving battery on AMOLED displays and blocking accidental touches in pockets.

> **Zero `INTERNET` permission** • No ads • No analytics • No tracking • Target release APK **< 3 MB**

---

## Features

### Core
- **Pure Black Fullscreen Overlay (`WindowManager`)**: Uses `TYPE_APPLICATION_OVERLAY`, opaque `#000000` pixel format, `FLAG_KEEP_SCREEN_ON`, and immersive sticky mode so background playback never pauses and accidental touches never leak through.
- **Accidental-Touch-Proof Unlock**:
  - **Double-Tap** (default)
  - **Slide-to-Unlock** (minimal custom Canvas slider at the bottom)
  - **Long-Press (1s)** with a circular radial progress ring around your finger
  - Optional faint unlock hint that fades out after 2 seconds (and pulses briefly on single tap or Back key)
- **Draggable Floating Trigger Button**: Semi-transparent edge-snapping lock icon remembering its side and relative vertical position across restarts and orientation changes. Tap to black out; long-press to open settings. Adjustable opacity (`25%`–`100%`) and size (`Small` / `Medium` / `Large`).
- **Quick Settings Tile & Persistent Notification**: Toggle Blackout directly from the Quick Settings shade (`BlackoutTileService`) or persistent notification actions (`Turn On` / `Unlock` and `Stop Service`).
- **Proximity Sensor Pocket Mode**: Optional `TYPE_PROXIMITY` listener with safe near/far thresholds and debounce (`350ms` cover / `200ms` uncover). Automatically ignores jitter if you locked manually and pauses listening when the screen turns off.
- **Always-On Dim Clock & Battery (Burn-in Protection)**: Optional dim clock (`5%`–`40%` opacity, default `15%`), localized date, and charging-aware battery percentage that smoothly shifts position across a 12-point cycle every 60 seconds.
- **Single-Screen AMOLED Settings UI**: Pure `#000000` background, `#121212` cards, direct one-tap permission setup, live floating-button opacity and clock brightness previews, and English + Bengali (`values-bn`) localization.

### Additional Enhancements
- **Minimum Hardware Brightness Toggle**: Optionally lowers `WindowManager.LayoutParams.screenBrightness` to `0.01f` while active to save additional power on both LCD and OLED panels, restoring normal brightness on unlock.
- **Sleep Timer (`Off` / `15m` / `30m` / `60m` / `90m`)**: Keeps the screen pure black while clearing `FLAG_KEEP_SCREEN_ON` once the timer expires so Android sleeps the display cleanly without flashing bright video at bedtime.
- **Haptic Feedback Toggle**: Subtle vibration on lock, unlock, and slide completion.
- **Optional Auto-Start on Boot (`BootReceiver`)**: Restarts the floating trigger or pocket mode after device reboot (only when opted in and overlay permission is granted).
- **Custom Launcher Icons**: Generated from the provided artwork as adaptive icons (seamless diagonal vector gradient + feathered foreground), Android 13+ monochrome themed icon, and optimized legacy/round WebP mipmaps (~65 KB total).

---

## Prompt Issues Identified & Resolved

1. **App Name / Package Mismatch**: Resolved the conflict between header `App Name: Blackout` and body `"ScreenVeil" (com.nextxdev.screenveil)` by standardizing on **`Blackout`** and package **`com.nextxdev.blackout`** (`BlackoutTileService.kt`).
2. **Android 14/15 `foregroundServiceType="specialUse"` Crash Risk**: Added the mandatory `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_SPECIAL_USE` permissions plus the required `android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE` `<property>` tag inside `<service>`.
3. **`WindowInsetsController` vs `minSdk 26`**: Added proper API-level branching — `WindowInsetsController` on API 30+ and an isolated legacy immersive-sticky helper on API 26–29 — plus `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS` (API 30+) / `SHORT_EDGES` (API 28–29).
4. **Overlay Focusability**: Separated `WindowManager.LayoutParams` for the floating button (`FLAG_NOT_FOCUSABLE`) and the active blackout overlay (focusable, `PixelFormat.OPAQUE`, intercepts Back key safely so stray gestures don't unlock the screen).
5. **Proximity Sensor Compatibility**: Avoided hardcoding `values[0] == 0f` by clamping the threshold to `min(maximumRange, 5f)` and adding debounce + screen-off unregistration + `<uses-feature android:required="false" />`.
6. **APK Size Under 3 MB with Jetpack Compose**: Used `android:Theme.Material.NoActionBar` (no `appcompat` / XML Material library), omitted `material-icons-extended` in favor of 5 lightweight `ImageVector` paths, enabled R8 full-mode shrinking + resource shrinking, and excluded unused metadata.
7. **Complete Gradle Project & Installable Release CI**: Included Gradle 8.10.2 wrapper, `settings.gradle.kts`, `gradle/libs.versions.toml`, `proguard-rules.pro`, unit tests, and GitHub Actions CI (`.github/workflows/build.yml`) that runs tests, lint, asserts **zero `INTERNET` permission** in the merged manifest, asserts **release APK < 3 MB**, signs release builds, and uploads both Debug and Release APK artifacts.

---

## Project Structure

```text
.
├── .github/workflows/build.yml
├── app/
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/nextxdev/blackout/
│       │   │   ├── BlackoutApp.kt
│       │   │   ├── BlackoutTileService.kt
│       │   │   ├── BootReceiver.kt
│       │   │   ├── MainActivity.kt
│       │   │   ├── OverlayLogic.kt
│       │   │   ├── OverlayService.kt
│       │   │   ├── PrefsManager.kt
│       │   │   ├── overlay/
│       │   │   │   ├── BlackoutOverlayView.kt
│       │   │   │   ├── FloatingButtonView.kt
│       │   │   │   └── SlideToUnlockView.kt
│       │   │   └── ui/
│       │   │       ├── components/Icons.kt
│       │   │       └── theme/Theme.kt
│       │   └── res/
│       │       ├── drawable/
│       │       ├── drawable-nodpi/
│       │       ├── mipmap-*/
│       │       ├── values/
│       │       └── values-bn/
│       └── test/java/com/nextxdev/blackout/
│           └── OverlayLogicTest.kt
├── build.gradle.kts
├── gradle.properties
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/
├── gradlew
├── gradlew.bat
└── settings.gradle.kts
```

---

## Building Locally

Requirements: JDK 17 and Android SDK Platform 35.

```bash
# Run unit tests
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug

# Build shrunk release APK
./gradlew assembleRelease
```

To sign release builds locally or in GitHub Actions, set these environment variables / repository secrets:
- `KEYSTORE_BASE64` (CI) or `KEYSTORE_PATH` (local)
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`

When no release keystore secret is configured, CI generates an ephemeral keystore so the downloaded release APK artifact can be installed directly for testing.

## Privacy Guarantee

Blackout declares **no `android.permission.INTERNET`** and **no `ACCESS_NETWORK_STATE`**. All settings are stored strictly on-device in private `SharedPreferences` (`blackout_prefs`). GitHub Actions verifies the final merged release `AndroidManifest.xml` on every build.

## License

Released under the [MIT License](LICENSE).

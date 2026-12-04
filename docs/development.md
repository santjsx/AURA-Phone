# Development & Release Guide

## Prerequisites

- **JDK**: 17 or 21
- **Android SDK**: Android 10 (API 29) minSdk · Android 15 (API 35) targetSdk · API 36 compileSdk
- **Build System**: Gradle Wrapper (`./gradlew` / `./gradlew.bat`), Kotlin `2.0.21`, AGP `8.7.3`, Jetpack Compose BOM

> **Setup**: Create or update `local.properties` at the repository root with your local Android SDK path (`sdk.dir=...`). Never commit `local.properties` or signing keystores.

---

## Build & Run

```powershell
# Build debug APK (app/build/outputs/apk/debug/line-<version>-debug.apk)
.\gradlew.bat assembleDebug

# Install debug build to a connected device or emulator
.\gradlew.bat installDebug
```

### Signed Release Builds

Release builds enable R8 minification and resource shrinking. Set the following environment variables before running `assembleRelease`:

```powershell
$env:AURA_RELEASE_KEYSTORE = "path/to/release.jks"
$env:AURA_RELEASE_KEY_ALIAS = "your-alias"
$env:AURA_RELEASE_STORE_PASSWORD = "***"
$env:AURA_RELEASE_KEY_PASSWORD = "***"

.\gradlew.bat assembleRelease
```

---

## Automated Verification

```powershell
# Run JVM unit tests
.\gradlew.bat testDebugUnitTest

# Compile instrumentation tests and run Android Lint
.\gradlew.bat compileDebugAndroidTestKotlin lintDebug

# Run targeted UI & regression suites on a connected device/emulator
.\gradlew.bat connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.aura.phone.ui.VisualVerificationCaptureTest,com.aura.phone.ui.keypad.DialpadLayoutStabilityTest,com.aura.phone.ui.call.CallScreenLayoutStabilityTest,com.aura.phone.ui.call.LockScreenCallActionsTest,com.aura.phone.ui.contacts.ContactsFastScrollTest,com.aura.phone.ui.recents.RecentsFilterTest,com.aura.phone.ui.postcall.PostCallUiRegressionTest,com.aura.phone.core.notification.CallNotificationRegressionTest"
```

Note that live `InCallService`, `CallScreeningService`, Dual-SIM DSDS/DSDA routing, and carrier VoLTE transitions require real hardware with active cellular SIMs.

---

## Licensing & Clean-Room Provenance

Line is an independent, clean-room Android application (`applicationId = "com.aura.phone"`). All telephony, contacts, call-log, search, poster, and screening implementations use public Android SDK APIs alongside permissive open-source libraries (Apache-2.0, BSD-2-Clause, SIL OFL 1.1). Zero copyleft (GPL) source code is included.

Full third-party copyright and license notices are maintained in [`THIRD_PARTY_NOTICES.md`](../THIRD_PARTY_NOTICES.md). No repository-wide open-source license is granted unless stated otherwise.

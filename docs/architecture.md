# Line — Architecture & Engineering Guarantees

Line (`com.aura.phone`) is a native Android default dialer built on Kotlin, Jetpack Compose, Unidirectional Data Flow (MVI), and direct Android Telecom platform APIs.

---

## 1. Core Module Layout (`app/src/main/java/com/aura/phone/`)

| Layer | Responsibility | Key Components |
| :--- | :--- | :--- |
| **Telecom Engine** (`core/telecom/`) | Platform call ownership, actions, audio routing, proximity sensor | `AuraInCallService`, `CallRegistry`, `AndroidTelecomController`, `ProximityController`, `CallPresentationCoordinator` |
| **Notifications** (`core/notification/`) | Incoming/ongoing `CallStyle` notifications, missed calls, floating bubble | `CallNotificationManager`, `CallNotificationReceiver`, `OngoingCallForegroundService`, `MissedCallReceiver`, `FloatingCallBubbleService` |
| **Call Log** (`core/calllog/`) | Authoritative `CallLog.Calls` observation, grouping, fast startup cache, backup | `SystemCallLogRepository`, `CallLogFastCache`, `CallLogBackupService` |
| **Contacts & Search** (`core/contacts/`, `core/search/`) | Authoritative `ContactsContract` observation, raw-contact CRUD, fast index, T9 search | `SystemContactsRepository`, `ContactsFastCache`, `ContactsSectionIndex`, `ContactAccountManager`, `ContactWriteOperations`, `T9SearchEngine` |
| **Posters** (`core/poster/`) | Versioned custom Contact Posters, photo asset downsampling (`1920x1920`), WCAG contrast guards | `PosterRepository`, `LocalPosterRepository`, `ContrastGuard`, `PhotoFrame` |
| **Spam Shield** (`core/screening/`) | Native `CallScreeningService`, 7-layer rules, blocklist/allowlist SQLite & `BlockedNumberContract` | `AuraCallScreeningService`, `CallScreeningEngine`, `PhoneNumberNormalizer`, `LocalSpamShieldRepository`, `SpamDatabaseHelper` |
| **Design System** (`core/designsystem/`) | Vice City After Dark palette, bundled `Manrope` typography, shapes, shared surfaces | `Color.kt`, `Type.kt`, `Gradients.kt`, `Shape.kt`, `MonochromeComponents.kt`, `PosterSurface.kt` |
| **UI Screens** (`ui/`) | Utility screens, Dialpad, active/incoming/post-call presentation, Poster Studio, Settings | `MainActivity`, `CallActivity`, `UnifiedCallScreen`, `RecentsScreen`, `ContactsScreen`, `DialpadBottomSheet`, `PosterStudioScreen` |

---

## 2. Telecom Call Lifecycle (`CallRegistry`)

`CallRegistry` maps `android.telecom.Call.STATE_*` callbacks on the Main Looper into immutable `CallSnapshot.state` values:

1. `RINGING_INCOMING` (`STATE_RINGING`) → `"Incoming call"` (hidden timer; Lock-screen hold-and-slide `IncomingCallStage` + heads-up/FSI `CallStyle` notification).
2. `CONNECTING` (`STATE_CONNECTING`, `STATE_NEW`, `STATE_PULLING_CALL`, `STATE_AUDIO_PROCESSING`) → `"Connecting…"`.
3. `DIALING` (`STATE_DIALING`, `STATE_SELECT_PHONE_ACCOUNT`) → `"Calling…"` or `"Select SIM"` (`SimSelectionDialog`).
4. `ACTIVE` (`STATE_ACTIVE`) → `"On call"` with live monotonic timer anchored on `connectElapsedRealtimeMillis`.
5. `ON_HOLD` (`STATE_HOLDING`) → `"On hold"` (retains elapsed duration).
6. `DISCONNECTING` (`STATE_DISCONNECTING`) → `"Disconnecting…"`.
7. `DISCONNECTED` (`STATE_DISCONNECTED`) → `"Call ended"` / disconnect reason (`PostCallControlPanel` with `3000ms` auto-dismiss when unlocked, canceled on interaction).

**Reliability Guarantees:**
- **Zero-Flash Saved Posters**: `CallViewModel` resolves `PosterResolutionState` synchronously via `PosterFastCache` & `ContactsFastCache` with `(callId, lookupGeneration)` guards and Coil prewarming before revealing the call stage.
- **Identity & Privacy Precedence**: Saved `ContactsContract` names override carrier CNAP; restricted/private calls never leak saved contacts; phone numbers and DTMF digits are redacted in diagnostics; `PhoneNumberSanitizer.buildSmsUri(...)` constructs SMS URIs.
- **Service-Owned Proximity & Audio**: `ProximityController` is owned by `AuraInCallService` (never `CallActivity`) and activates only on `AudioRoute.EARPIECE`. Audio routing supports both API 34+ `CallEndpoint` and legacy `CallAudioState`.
- **UI Isolation & Zero Layout Shift**: `modalTouchBoundary()` and `isolateBackgroundWhen()` block pointer fall-through and TalkBack focus behind overlays. Dialpad regions keep fixed geometry across input/T9 state transitions.

---

## 3. Privacy-First Call Screening (`CallScreeningEngine`)

1. **Emergency & Outgoing Guard**: Emergency numbers and outgoing calls never block or silence.
2. **Explicit Rules & Whitelists**: User/system `BlockedNumberContract` entries block regardless of protection level; `TrustedNumberItem` allowlists and saved contacts take precedence before automatic heuristics.
3. **Deterministic Budget & Offline Default**: Ships with `LocalOnlyReputationProvider` (`isConfigured = false`)—no phone numbers are transmitted externally by default. `AuraCallScreeningService` guards single responses with `AtomicBoolean` and enforces a `1800ms` internal timeout to fail open safely.
4. **Canonical Number Normalization**: `PhoneNumberNormalizer` generates strict canonical keys (E.164, short-code, service, regional) and uses symmetric 10-digit suffix matching (`len >= 10` on both sides).

---

## 4. Known Platform, Carrier & OEM Limitations

- **Carrier Ringback State**: Public `android.telecom.Call` reports `STATE_CONNECTING` / `STATE_DIALING` without a separate cellular remote-ringing state; Line displays `"Connecting…"` / `"Calling…"`.
- **Call Recording**: Unprivileged Android apps cannot capture cellular uplink/downlink streams without privileged `CAPTURE_AUDIO_OUTPUT`. The Record control remains explicitly disabled (`Unavailable on this device`).
- **Role Dependencies**: Lock-screen full-screen incoming calls (`USE_FULL_SCREEN_INTENT` on Android 14+) and live call screening (`AuraCallScreeningService`) require `ROLE_DIALER` / `ROLE_CALL_SCREENING` grants.
- **Carrier Capabilities**: Hold, Conference Merge/Swap, and ViLTE video depend on carrier IMS provisioning and DSDA/DSDS modem hardware; Bluetooth friendly names require `BLUETOOTH_CONNECT` on Android 12–13.
- **Force-Stopped State**: Force-stopping Line in System Settings halts background receivers until launched again or bound by Telecom.

Custom iconography standards and the 81-icon runtime asset set are documented in [`docs/iconography.md`](iconography.md).

package com.aura.phone

import android.app.Application
import com.aura.phone.core.calllog.CallLogFastCache
import com.aura.phone.core.calllog.CallLogRepository
import com.aura.phone.core.calllog.SystemCallLogRepository
import com.aura.phone.core.contacts.ContactsRepository
import com.aura.phone.core.contacts.SystemContactsRepository
import com.aura.phone.core.notification.CallNotificationManager
import com.aura.phone.core.permissions.RoleManagerHelper
import com.aura.phone.core.poster.LocalPosterRepository
import com.aura.phone.core.poster.PosterRepository
import com.aura.phone.core.reminders.LocalReminderRepository
import com.aura.phone.core.reminders.ReminderRepository
import com.aura.phone.core.screening.CallScreeningDecisionCache
import com.aura.phone.core.screening.CallScreeningEngine
import com.aura.phone.core.screening.LocalOnlyReputationProvider
import com.aura.phone.core.screening.LocalSpamShieldRepository
import com.aura.phone.core.screening.NumberReputationProvider
import com.aura.phone.core.screening.ScreeningDiagnostics
import com.aura.phone.core.screening.SpamShieldRepository
import com.aura.phone.core.search.T9SearchEngine
import com.aura.phone.core.settings.CallExtrasRepository
import com.aura.phone.core.settings.LocalSettingsRepository
import com.aura.phone.core.settings.SettingsRepository
import com.aura.phone.core.settings.TTSAnnouncer
import com.aura.phone.core.telecom.AndroidPresentationSurfaceAdapter
import com.aura.phone.core.telecom.AndroidTelecomController
import com.aura.phone.core.telecom.CallActionDispatcher
import com.aura.phone.core.telecom.CallAudioFeedbackManager
import com.aura.phone.core.telecom.CallPresentationCoordinator
import com.aura.phone.core.telecom.CallRegistry
import com.aura.phone.core.telecom.CallingDiagnostics
import com.aura.phone.core.telecom.PresentationSurfaceAdapter
import com.aura.phone.core.telecom.ProximityController
import com.aura.phone.core.telecom.RingtoneVolumeManager
import com.aura.phone.core.telecom.TelecomController
import com.aura.phone.core.updates.OtaUpdateManager
import com.aura.phone.core.designsystem.components.prewarmPosterImage
import com.aura.phone.core.designsystem.theme.preloadAuraFonts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AuraApplication : Application() {

    lateinit var callingDiagnostics: CallingDiagnostics
        private set

    lateinit var callRegistry: CallRegistry
        private set

    lateinit var telecomController: TelecomController
        private set

    lateinit var callActionDispatcher: CallActionDispatcher
        private set

    lateinit var callNotificationManager: CallNotificationManager
        private set

    lateinit var presentationSurfaceAdapter: PresentationSurfaceAdapter
        private set

    lateinit var callPresentationCoordinator: CallPresentationCoordinator
        private set

    lateinit var proximityController: ProximityController
        private set

    lateinit var callAudioFeedbackManager: CallAudioFeedbackManager
        private set

    lateinit var ringtoneVolumeManager: RingtoneVolumeManager
        private set

    lateinit var roleManagerHelper: RoleManagerHelper
        private set

    lateinit var callLogRepository: CallLogRepository
        private set

    lateinit var contactsRepository: ContactsRepository
        private set

    lateinit var t9SearchEngine: T9SearchEngine
        private set

    lateinit var posterRepository: PosterRepository
        private set

    lateinit var spamShieldRepository: SpamShieldRepository
        private set

    lateinit var reputationProvider: NumberReputationProvider
        private set

    lateinit var screeningDiagnostics: ScreeningDiagnostics
        private set

    lateinit var callScreeningCache: CallScreeningDecisionCache
        private set

    lateinit var callScreeningEngine: CallScreeningEngine
        private set

    lateinit var reminderRepository: ReminderRepository
        private set

    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var callExtrasRepository: CallExtrasRepository
        private set

    lateinit var ttsAnnouncer: TTSAnnouncer
        private set

    lateinit var otaUpdateManager: OtaUpdateManager
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        appScope.launch { preloadAuraFonts(this@AuraApplication) }
        val telecom = getSystemService(android.telecom.TelecomManager::class.java)
        callingDiagnostics = CallingDiagnostics(this)
        callRegistry = CallRegistry(
            accountLabel = { handle ->
                try { telecom?.getPhoneAccount(handle)?.label?.toString() } catch (_: SecurityException) { null }
            },
            bluetoothNameResolver = { device -> safeBluetoothDeviceName(device) },
            diagnostics = callingDiagnostics
        )
        telecomController = AndroidTelecomController(this, callRegistry, callingDiagnostics)
        callActionDispatcher = CallActionDispatcher(
            context = this,
            callRegistry = callRegistry,
            telecomController = telecomController,
            diagnostics = callingDiagnostics
        )
        callNotificationManager = CallNotificationManager(this)
        proximityController = ProximityController(this)
        callAudioFeedbackManager = CallAudioFeedbackManager(this)
        ringtoneVolumeManager = RingtoneVolumeManager(this)
        roleManagerHelper = RoleManagerHelper(this)
        callLogRepository = SystemCallLogRepository(this)
        contactsRepository = SystemContactsRepository(this)
        t9SearchEngine = T9SearchEngine()
        posterRepository = LocalPosterRepository(this)
        reputationProvider = LocalOnlyReputationProvider()
        screeningDiagnostics = ScreeningDiagnostics()
        callScreeningCache = CallScreeningDecisionCache()
        spamShieldRepository = LocalSpamShieldRepository(this, reputationProvider = reputationProvider)
        callScreeningEngine = CallScreeningEngine(
            spamShieldRepository = spamShieldRepository,
            contactsRepository = contactsRepository,
            reputationProvider = reputationProvider,
            diagnostics = screeningDiagnostics
        )
        reminderRepository = LocalReminderRepository(this)
        settingsRepository = LocalSettingsRepository(this)
        presentationSurfaceAdapter = AndroidPresentationSurfaceAdapter(
            context = this,
            notificationManager = callNotificationManager,
            diagnostics = callingDiagnostics
        )
        callPresentationCoordinator = CallPresentationCoordinator(
            callRegistry = callRegistry,
            surface = presentationSurfaceAdapter,
            settingsRepository = settingsRepository,
            diagnostics = callingDiagnostics
        )
        callActionDispatcher.presentationCoordinator = callPresentationCoordinator
        callExtrasRepository = CallExtrasRepository(this)
        ttsAnnouncer = TTSAnnouncer(this)
        otaUpdateManager = OtaUpdateManager(this)

        appScope.launch {
            (callLogRepository as? CallLogFastCache)?.warmCache()
            (contactsRepository as? SystemContactsRepository)?.warmCache()
            (posterRepository as? LocalPosterRepository)?.let { repo ->
                repo.warmCache()
                repo.listCachedPhotoPosters().forEach { poster ->
                    prewarmPosterImage(this@AuraApplication, poster)
                }
            }
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun safeBluetoothDeviceName(device: android.bluetooth.BluetoothDevice?): String? {
        if (device == null) return null
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.BLUETOOTH_CONNECT
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }
        return try {
            device.name?.takeIf { it.isNotBlank() }
        } catch (_: SecurityException) {
            null
        }
    }
}

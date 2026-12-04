package com.aura.phone.ui.postcall

import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.aura.phone.AuraApplication
import com.aura.phone.core.contacts.ContactResolutionState
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.model.CallState
import com.aura.phone.core.poster.model.ContactPoster
import com.aura.phone.core.settings.CallScreenThemeId
import com.aura.phone.core.settings.CustomCallThemeConfig
import com.aura.phone.ui.call.UnifiedCallScreen
import com.aura.phone.ui.call.openContactOrInsert
import kotlinx.coroutines.launch

@Composable
fun PostCallSummaryScreen(
    call: CallSnapshot,
    onRedial: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    themeId: CallScreenThemeId = CallScreenThemeId.VICE_CITY,
    customConfig: CustomCallThemeConfig = CustomCallThemeConfig(),
    poster: ContactPoster? = null,
    photoUri: String? = null,
    useContactPhoto: Boolean = true,
    useDotMatrixAvatars: Boolean = true,
    frozenDurationSeconds: Long? = null,
    isContactSaved: Boolean = false,
    contactResolutionState: ContactResolutionState? = null
) {
    val context = LocalContext.current
    val app = context.applicationContext as? AuraApplication
    val reminderRepo = app?.reminderRepository
    val extrasRepo = app?.callExtrasRepository
    val spamRepo = app?.spamShieldRepository
    val scope = rememberCoroutineScope()

    val endedSnapshot = remember(call) { call.copy(state = CallState.DISCONNECTED) }
    val existingNote = remember(call.number) { extrasRepo?.getNoteForNumber(call.number)?.text }

    UnifiedCallScreen(
        call = endedSnapshot,
        themeId = themeId,
        customConfig = customConfig,
        poster = poster,
        photoUri = photoUri,
        useContactPhoto = useContactPhoto,
        useDotMatrixAvatars = useDotMatrixAvatars,
        frozenDurationSeconds = frozenDurationSeconds,
        isContactSaved = isContactSaved,
        contactResolutionState = contactResolutionState,
        existingNote = existingNote,
        onAnswer = {},
        onDecline = {},
        onEndCall = onDismiss,
        onMuteToggle = {},
        onHoldToggle = {},
        onAudioRouteSelect = {},
        onDtmfDigitPress = {},
        onDtmfDigitRelease = {},
        onCallBack = onRedial,
        onMessage = {
            if (call.number.isNotBlank()) {
                val smsIntent = Intent(
                    Intent.ACTION_VIEW,
                    com.aura.phone.core.telecom.PhoneNumberSanitizer.buildSmsUri(call.number)
                ).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                runCatching { context.startActivity(smsIntent) }
            }
            onDismiss()
        },
        onOpenContact = {
            openContactOrInsert(
                context = context,
                number = call.number,
                isSavedContact = isContactSaved || contactResolutionState == ContactResolutionState.SAVED_CONTACT,
                lookupUri = call.contactLookupUri,
                lookupKey = call.contactLookupKey
            )
        },
        onSaveNote = { noteText ->
            if (call.number.isNotBlank()) {
                extrasRepo?.saveNote(call.number, call.displayName, noteText)
            }
        },
        onScheduleReminder = { minutes, note ->
            if (call.number.isNotBlank() && reminderRepo != null) {
                scope.launch {
                    reminderRepo.scheduleReminder(
                        number = call.number,
                        contactName = call.displayName.ifBlank { null },
                        delayMinutes = minutes,
                        note = note
                    )
                }
            }
        },
        onBlockCaller = {
            if (call.number.isNotBlank() && spamRepo != null) {
                scope.launch {
                    spamRepo.blockNumber(call.number, "Blocked post-call")
                    onDismiss()
                }
            }
        },
        onClosePostCall = onDismiss,
        modifier = modifier
    )
}

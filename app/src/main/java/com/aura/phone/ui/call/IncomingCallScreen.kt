package com.aura.phone.ui.call

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.poster.model.ContactPoster
import com.aura.phone.core.settings.CallScreenThemeId
import com.aura.phone.core.settings.CustomCallThemeConfig

@Composable
fun IncomingCallScreen(
    call: CallSnapshot,
    poster: ContactPoster? = null,
    isSimpleMode: Boolean = false,
    reducedMotion: Boolean = false,
    isLocked: Boolean = false,
    themeId: CallScreenThemeId = CallScreenThemeId.VICE_CITY,
    customConfig: CustomCallThemeConfig = CustomCallThemeConfig(),
    photoUri: String? = null,
    useContactPhoto: Boolean = true,
    useDotMatrixAvatars: Boolean = true,
    hasVoicemailConfigured: Boolean = false,
    startRevealed: Boolean = false,
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    onRejectWithMessage: (String) -> Unit = { onDecline() },
    modifier: Modifier = Modifier
) {
    UnifiedCallScreen(
        call = call,
        themeId = themeId,
        customConfig = customConfig,
        poster = poster,
        photoUri = photoUri,
        useContactPhoto = useContactPhoto,
        useDotMatrixAvatars = useDotMatrixAvatars,
        hasVoicemailConfigured = hasVoicemailConfigured,
        reducedMotion = reducedMotion,
        startIncomingRevealed = startRevealed,
        onAnswer = onAnswer,
        onDecline = onDecline,
        onRejectWithMessage = onRejectWithMessage,
        onEndCall = onDecline,
        onMuteToggle = {},
        onHoldToggle = {},
        onAudioRouteSelect = {},
        onDtmfDigitPress = {},
        onDtmfDigitRelease = {},
        modifier = modifier
    )
}

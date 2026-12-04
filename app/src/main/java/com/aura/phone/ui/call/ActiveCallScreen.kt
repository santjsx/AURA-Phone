package com.aura.phone.ui.call

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.aura.phone.core.model.AudioRoute
import com.aura.phone.core.model.CallSnapshot
import com.aura.phone.core.poster.model.ContactPoster
import com.aura.phone.core.settings.CallScreenThemeId
import com.aura.phone.core.settings.CustomCallThemeConfig

@Composable
fun ActiveCallScreen(
    call: CallSnapshot,
    poster: ContactPoster? = null,
    isMuted: Boolean,
    audioRoute: AudioRoute,
    reducedMotion: Boolean = false,
    simpleMode: Boolean = false,
    themeId: CallScreenThemeId = CallScreenThemeId.VICE_CITY,
    customConfig: CustomCallThemeConfig = CustomCallThemeConfig(),
    photoUri: String? = null,
    useContactPhoto: Boolean = true,
    useDotMatrixAvatars: Boolean = true,
    availableAudioRoutes: Set<AudioRoute> = setOf(AudioRoute.EARPIECE, AudioRoute.SPEAKER),
    bluetoothDeviceName: String? = null,
    hasMultipleCalls: Boolean = false,
    onMuteToggle: () -> Unit,
    onHoldToggle: () -> Unit,
    onAudioRouteToggle: () -> Unit,
    onAudioRouteSelect: (AudioRoute) -> Unit = { onAudioRouteToggle() },
    onEndCall: () -> Unit,
    onDtmfDigitPress: (Char) -> Unit,
    onDtmfDigitRelease: (Char) -> Unit,
    onAddCall: () -> Unit = {},
    onSwapCalls: () -> Unit = {},
    onMergeCalls: () -> Unit = {},
    onVideoCall: () -> Unit = {},
    onOpenContact: () -> Unit = {},
    onSaveNote: (String) -> Unit = {},
    onBlockCaller: () -> Unit = {},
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
        isMuted = isMuted,
        audioRoute = audioRoute,
        availableAudioRoutes = availableAudioRoutes,
        bluetoothDeviceName = bluetoothDeviceName,
        hasMultipleCalls = hasMultipleCalls,
        reducedMotion = reducedMotion,
        onAnswer = {},
        onDecline = {},
        onEndCall = onEndCall,
        onMuteToggle = onMuteToggle,
        onHoldToggle = onHoldToggle,
        onAudioRouteSelect = onAudioRouteSelect,
        onAddCall = onAddCall,
        onSwapCalls = onSwapCalls,
        onMergeCalls = onMergeCalls,
        onVideoCall = onVideoCall,
        onDtmfDigitPress = onDtmfDigitPress,
        onDtmfDigitRelease = onDtmfDigitRelease,
        onOpenContact = onOpenContact,
        onSaveNote = onSaveNote,
        onBlockCaller = onBlockCaller,
        modifier = modifier
    )
}

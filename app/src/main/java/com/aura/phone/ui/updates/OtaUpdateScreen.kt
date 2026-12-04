package com.aura.phone.ui.updates

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.annotation.DrawableRes
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import com.aura.phone.R
import com.aura.phone.core.designsystem.components.LineIcon
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.aura.phone.core.designsystem.components.SegmentedListItem
import com.aura.phone.core.designsystem.components.SegmentedSectionLabel
import com.aura.phone.core.designsystem.components.modalTouchBoundary
import com.aura.phone.core.designsystem.components.tactilePressScale
import com.aura.phone.core.designsystem.theme.AuraPlatformTextStyle
import com.aura.phone.core.designsystem.theme.EditorialSerifFamily
import com.aura.phone.core.designsystem.theme.LocalAuraPalette
import com.aura.phone.core.designsystem.theme.LocalReducedMotion
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.designsystem.theme.SuggestedCardShape
import com.aura.phone.core.designsystem.theme.vicePageBackground
import com.aura.phone.core.updates.InstallChannel
import com.aura.phone.core.updates.OtaPhase
import com.aura.phone.core.updates.OtaReleaseInfo
import com.aura.phone.core.updates.OtaReleaseNotesDisplay
import com.aura.phone.core.updates.OtaUpdateManager
import com.aura.phone.core.updates.OtaUpdateState
import com.aura.phone.core.updates.OtaVersionUtils
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OtaUpdateScreen(
    otaManager: OtaUpdateManager,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    val reducedMotion = LocalReducedMotion.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by otaManager.state.collectAsState()

    var showSourceDialog by remember { mutableStateOf(false) }

    val predictiveBackMod = com.aura.phone.ui.navigation.rememberPredictiveBackModifier(enabled = true) {
        if (showSourceDialog) {
            showSourceDialog = false
        } else {
            onNavigateBack()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                otaManager.refreshPermissionState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.pendingInstallerConfirmIntent) {
        val confirmIntent = otaManager.consumeInstallerConfirmIntent() ?: return@LaunchedEffect
        runCatching {
            if (context !is android.app.Activity) {
                confirmIntent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(confirmIntent)
        }.onFailure { err ->
            otaManager.onInstallerLaunchFailed(err.localizedMessage ?: "Unable to open Android package installer.")
        }
    }

    val localApkLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            otaManager.importAndStageLocalApk(uri)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .modalTouchBoundary()
            .then(predictiveBackMod)
            .vicePageBackground()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onNavigateBack,
                modifier = Modifier.size(48.dp)
            ) {
                LineIcon(
                    iconRes = R.drawable.ic_line_back,
                    contentDescription = "Back",
                    tint = palette.primaryText,
                    modifier = Modifier.size(22.dp)
                )
            }

            Box(
                modifier = Modifier
                    .padding(end = 6.dp)
                    .clip(CircleShape)
                    .background(palette.primarySurface)
                    .clickable(role = Role.Button) { showSourceDialog = true }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LineIcon(R.drawable.ic_line_adjust, contentDescription = null, tint = palette.primaryText, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Source", fontFamily = NeutralSansFamily, fontSize = 13.sp, color = palette.primaryText)
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "ota_title") {
                Column {
                    Text(
                        text = "App updates",
                        fontFamily = EditorialSerifFamily,
                        fontSize = 34.sp,
                        lineHeight = 40.sp,
                        color = palette.primaryText
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.ota_subtitle, stringResource(R.string.app_name)),
                        fontFamily = NeutralSansFamily,
                        fontSize = 14.sp,
                        color = palette.secondaryText
                    )
                }
            }

            // Current Installation + Status Hero Card
            item(key = "ota_hero") {
                val (badgeLabel, badgeColor) = when (state.phase) {
                    is OtaPhase.Checking -> "CHECKING" to palette.primaryText
                    is OtaPhase.UpToDate -> "UP TO DATE" to palette.callGreen
                    is OtaPhase.UpdateAvailable -> "UPDATE READY" to palette.callGreen
                    is OtaPhase.Downloading -> "DOWNLOADING" to palette.primaryText
                    is OtaPhase.Verifying -> "VERIFYING" to palette.accentPeach
                    is OtaPhase.ReadyToInstall -> "VERIFIED" to palette.callGreen
                    is OtaPhase.Installing -> "INSTALLING" to palette.primaryText
                    is OtaPhase.Installed -> "INSTALLED" to palette.callGreen
                    is OtaPhase.Error -> "ATTENTION" to palette.missedCallRed
                    OtaPhase.Idle -> "READY" to palette.secondaryText
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(SuggestedCardShape)
                        .background(palette.primarySurface)
                        .animateContentSize(animationSpec = tween(if (reducedMotion) 1 else 220))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = badgeLabel,
                            fontFamily = NeutralSansFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            letterSpacing = 1.1.sp,
                            color = badgeColor
                        )
                        Text(
                            text = "Build ${state.currentVersionCode}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = palette.secondaryText
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "v${state.currentVersionName}",
                                fontFamily = EditorialSerifFamily,
                                fontSize = 30.sp,
                                color = palette.primaryText
                            )
                            Text(
                                text = state.currentPackageName,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = palette.tertiaryText
                            )
                        }

                        state.lastCheckedMillis?.let { ts ->
                            val formatted = remember(ts) {
                                SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()).format(Date(ts))
                            }
                            Text(
                                text = "Checked $formatted",
                                fontFamily = NeutralSansFamily,
                                fontSize = 11.sp,
                                color = palette.tertiaryText
                            )
                        }
                    }

                    // Active Phase Body inside Hero Card (keyed by phase kind so progress ticks never flash!)
                    val phaseKind = when (state.phase) {
                        OtaPhase.Idle -> "idle"
                        OtaPhase.Checking -> "checking"
                        is OtaPhase.UpToDate -> "uptodate"
                        is OtaPhase.UpdateAvailable -> "available"
                        is OtaPhase.Downloading -> "downloading"
                        is OtaPhase.Verifying -> "verifying"
                        is OtaPhase.ReadyToInstall -> "ready"
                        is OtaPhase.Installing -> "installing"
                        is OtaPhase.Installed -> "installed"
                        is OtaPhase.Error -> "error"
                    }
                    AnimatedContent(
                        targetState = phaseKind,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                        label = "OtaHeroPhase"
                    ) { kind ->
                        val phase = state.phase
                        when (kind) {
                            "idle" -> {
                                if (state.installChannel == InstallChannel.PLAY_STORE) {
                                    Text(
                                        text = "Updates are managed automatically through Google Play.",
                                        fontFamily = NeutralSansFamily,
                                        fontSize = 13.sp,
                                        color = palette.secondaryText
                                    )
                                } else {
                                    PrimaryOtaButton(
                                        label = "Check for updates",
                                        iconRes = R.drawable.ic_line_reset,
                                        containerColor = palette.primaryText,
                                        contentColor = palette.background,
                                        onClick = { otaManager.checkForUpdates(isManual = true, openPopupOnSuccess = false) }
                                    )
                                }
                            }
                            "checking" -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(CircleShape)
                                        .background(palette.secondarySurface)
                                        .padding(vertical = 14.dp, horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Checking release server...",
                                        fontFamily = NeutralSansFamily,
                                        fontSize = 14.sp,
                                        color = palette.secondaryText
                                    )
                                }
                            }
                            "uptodate" -> {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        LineIcon(R.drawable.ic_line_success, contentDescription = null, tint = palette.callGreen, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("You are running the latest version.", fontFamily = NeutralSansFamily, fontSize = 14.sp, color = palette.primaryText)
                                    }
                                    PrimaryOtaButton(
                                        label = "Check again",
                                        iconRes = R.drawable.ic_line_reset,
                                        containerColor = palette.secondarySurface,
                                        contentColor = palette.primaryText,
                                        onClick = { otaManager.checkForUpdates(isManual = true, openPopupOnSuccess = false) }
                                    )
                                }
                            }
                            "available" -> {
                                val available = phase as? OtaPhase.UpdateAvailable ?: return@AnimatedContent
                                ReleaseAvailableCardContent(
                                    release = available.release,
                                    primaryActionLabel = "Download in-app (${formatByteSize(available.release.sizeBytes)})",
                                    primaryActionIconRes = R.drawable.ic_line_download,
                                    primaryColor = palette.callGreen,
                                    onPrimaryAction = { otaManager.downloadUpdate(available.release) }
                                )
                            }
                            "downloading" -> {
                                val downloading = phase as? OtaPhase.Downloading ?: return@AnimatedContent
                                val animatedProgress by animateFloatAsState(
                                    targetValue = downloading.progress,
                                    animationSpec = tween(if (reducedMotion) 1 else 140),
                                    label = "OtaDownloadProgress"
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Downloading ${downloading.release.tagName}",
                                            fontFamily = NeutralSansFamily,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = palette.primaryText
                                        )
                                        Text(
                                            text = "${(animatedProgress * 100).toInt()}%",
                                            style = TextStyle(
                                                fontFamily = NeutralSansFamily,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                                fontFeatureSettings = "tnum",
                                                platformStyle = AuraPlatformTextStyle
                                            ),
                                            color = palette.primaryText
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(CircleShape)
                                            .background(palette.secondarySurface)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(animatedProgress.coerceAtLeast(0.03f))
                                                .height(8.dp)
                                                .clip(CircleShape)
                                                .background(palette.primaryText)
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        val downloadedStr = formatByteSize(downloading.bytesDownloaded)
                                        val totalStr = if (downloading.totalBytes > 0L) formatByteSize(downloading.totalBytes) else "Unknown"
                                        Text(
                                            text = "$downloadedStr / $totalStr",
                                            style = TextStyle(
                                                fontFamily = NeutralSansFamily,
                                                fontSize = 11.sp,
                                                fontFeatureSettings = "tnum",
                                                platformStyle = AuraPlatformTextStyle
                                            ),
                                            color = palette.secondaryText
                                        )
                                        if (downloading.bytesPerSecond > 0L) {
                                            Text(
                                                text = "${formatByteSize(downloading.bytesPerSecond)}/s",
                                                style = TextStyle(
                                                    fontFamily = NeutralSansFamily,
                                                    fontSize = 11.sp,
                                                    fontFeatureSettings = "tnum",
                                                    platformStyle = AuraPlatformTextStyle
                                                ),
                                                color = palette.secondaryText
                                            )
                                        }
                                    }
                                    PrimaryOtaButton(
                                        label = "Cancel download",
                                        iconRes = R.drawable.ic_line_close,
                                        containerColor = palette.secondarySurface,
                                        contentColor = palette.primaryText,
                                        onClick = { otaManager.cancelDownload() }
                                    )
                                }
                            }
                            "verifying" -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(palette.secondarySurface)
                                        .padding(vertical = 14.dp, horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator(
                                        color = palette.primaryText,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = "Verifying update…",
                                        fontFamily = NeutralSansFamily,
                                        fontSize = 14.sp,
                                        color = palette.primaryText
                                    )
                                }
                            }
                            "ready" -> {
                                val ready = phase as? OtaPhase.ReadyToInstall ?: return@AnimatedContent
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    ReleaseSummaryMeta(release = ready.release)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(palette.secondarySurface)
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        LineIcon(R.drawable.ic_line_shield_verified, contentDescription = null, tint = palette.callGreen, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                text = "Package & SHA-256 verified",
                                                fontFamily = NeutralSansFamily,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = palette.primaryText
                                            )
                                            Text(
                                                text = "${ready.verification.packageName} · Build ${ready.verification.versionCode ?: "?"}",
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                color = palette.secondaryText
                                            )
                                        }
                                    }

                                    if (!state.canInstallPackages) {
                                        PrimaryOtaButton(
                                            label = "Allow app installs in Settings",
                                            iconRes = R.drawable.ic_line_shield_verified,
                                            containerColor = palette.primaryText,
                                            contentColor = palette.background,
                                            onClick = {
                                                runCatching { context.startActivity(otaManager.createManageInstallPermissionIntent()) }
                                            }
                                        )
                                    } else {
                                        PrimaryOtaButton(
                                            label = "Install update in-app",
                                            iconRes = R.drawable.ic_line_install,
                                            containerColor = palette.callGreen,
                                            contentColor = Color.White,
                                            onClick = { otaManager.installWithPackageInstaller(ready.release, ready.apkFile) }
                                        )
                                        PrimaryOtaButton(
                                            label = "Install via System Installer",
                                            iconRes = R.drawable.ic_line_update,
                                            containerColor = palette.secondarySurface,
                                            contentColor = palette.primaryText,
                                            onClick = { otaManager.installViaSystemInstallerIntent(ready.release, ready.apkFile) }
                                        )
                                    }
                                }
                            }
                            "installing" -> {
                                val installing = phase as? OtaPhase.Installing ?: return@AnimatedContent
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = installing.message,
                                        fontFamily = NeutralSansFamily,
                                        fontSize = 14.sp,
                                        color = palette.primaryText
                                    )
                                    Text(
                                        text = "Confirm the Android system prompt if shown.",
                                        fontFamily = NeutralSansFamily,
                                        fontSize = 12.sp,
                                        color = palette.secondaryText
                                    )
                                }
                            }
                            "installed" -> {
                                val installed = phase as? OtaPhase.Installed ?: return@AnimatedContent
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    LineIcon(R.drawable.ic_line_success, contentDescription = null, tint = palette.callGreen, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Update ${installed.release.tagName} installed.",
                                        fontFamily = NeutralSansFamily,
                                        fontSize = 14.sp,
                                        color = palette.primaryText
                                    )
                                }
                            }
                            "error" -> {
                                val err = phase as? OtaPhase.Error ?: return@AnimatedContent
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(verticalAlignment = Alignment.Top) {
                                        LineIcon(R.drawable.ic_line_warning, contentDescription = null, tint = palette.missedCallRed, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Column {
                                            Text(err.title, fontFamily = NeutralSansFamily, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = palette.primaryText)
                                            Spacer(Modifier.height(2.dp))
                                            Text(err.message, fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText)
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Box(Modifier.weight(1f)) {
                                            PrimaryOtaButton(
                                                label = "Retry check",
                                                iconRes = R.drawable.ic_line_reset,
                                                containerColor = palette.secondarySurface,
                                                contentColor = palette.primaryText,
                                                onClick = { otaManager.checkForUpdates() }
                                            )
                                        }
                                        if (err.isAuthOrPrivateRepo) {
                                            Box(Modifier.weight(1f)) {
                                                PrimaryOtaButton(
                                                    label = "Configure source",
                                                    iconRes = R.drawable.ic_line_adjust,
                                                    containerColor = palette.primaryText,
                                                    contentColor = palette.background,
                                                    onClick = { showSourceDialog = true }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Clean User-Facing Release Notes
            val activeRelease = when (val p = state.phase) {
                is OtaPhase.UpdateAvailable -> p.release
                is OtaPhase.Downloading -> p.release
                is OtaPhase.Verifying -> p.release
                is OtaPhase.ReadyToInstall -> p.release
                is OtaPhase.Installing -> p.release
                is OtaPhase.Installed -> p.release
                is OtaPhase.Error -> p.release
                else -> null
            }
            if (activeRelease != null) {
                item(key = "ota_changelog") {
                    val notesDisplay = remember(activeRelease.tagName, activeRelease.versionName, activeRelease.changelog, activeRelease.publishedAt) {
                        OtaVersionUtils.formatReleaseNotesForDisplay(activeRelease)
                    }
                    ReleaseNotesCardSection(display = notesDisplay)
                }
            }

            // Install Tools & Diagnostics
            item(key = "ota_tools") {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SegmentedSectionLabel("Update options")
                    SegmentedListItem(
                        index = 0,
                        count = 3,
                        onClick = { localApkLauncher.launch(arrayOf("application/vnd.android.package-archive")) }
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LineIcon(R.drawable.ic_line_folder, contentDescription = null, tint = palette.primaryText, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Install local APK file", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                                Text("Verify signature & package ID before in-app install", fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText)
                            }
                        }
                    }
                    SegmentedListItem(
                        index = 1,
                        count = 3,
                        onClick = {
                            runCatching { context.startActivity(otaManager.createManageInstallPermissionIntent()) }
                        }
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LineIcon(R.drawable.ic_line_shield_verified, contentDescription = null, tint = palette.primaryText, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Install permission", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                                Text(
                                    text = if (state.canInstallPackages) stringResource(R.string.ota_install_allowed, stringResource(R.string.app_name)) else "Tap to allow unknown app installs",
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 12.sp,
                                    color = if (state.canInstallPackages) palette.callGreen else palette.missedCallRed
                                )
                            }
                        }
                    }
                    SegmentedListItem(
                        index = 2,
                        count = 3,
                        onClick = { otaManager.clearCachedDownloads() }
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LineIcon(R.drawable.ic_line_delete, contentDescription = null, tint = palette.primaryText, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Clear cached update APKs", fontFamily = NeutralSansFamily, fontSize = 15.sp, color = palette.primaryText)
                                Text("Remove temporary downloaded installer files", fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSourceDialog) {
        var feedUrl by remember(state.sourceConfig.feedUrl) { mutableStateOf(state.sourceConfig.feedUrl) }
        var authToken by remember(state.sourceConfig.authToken) { mutableStateOf(state.sourceConfig.authToken) }
        var autoCheck by remember(state.sourceConfig.autoCheckEnabled) { mutableStateOf(state.sourceConfig.autoCheckEnabled) }
        val trimmedUrl = feedUrl.trim()
        val isUrlValid = trimmedUrl.startsWith("https://", ignoreCase = true) ||
            trimmedUrl.startsWith("http://", ignoreCase = true)

        AlertDialog(
            onDismissRequest = { showSourceDialog = false },
            containerColor = palette.bottomSheet,
            title = { Text("Update source", fontFamily = EditorialSerifFamily, color = palette.primaryText) },
            text = {
                Column(
                    modifier = Modifier.imePadding(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Supports GitHub Releases API or a custom JSON feed. Add a read-only token if the GitHub repository is private.",
                        fontFamily = NeutralSansFamily,
                        fontSize = 12.sp,
                        color = palette.secondaryText
                    )
                    OutlinedTextField(
                        value = feedUrl,
                        onValueChange = { feedUrl = it },
                        label = { Text("Release API or JSON URL", color = palette.secondaryText) },
                        singleLine = true,
                        isError = feedUrl.isNotBlank() && !isUrlValid,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = palette.primaryText,
                            unfocusedTextColor = palette.primaryText,
                            focusedBorderColor = palette.primaryText,
                            unfocusedBorderColor = palette.subtleOutline
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (feedUrl.isNotBlank() && !isUrlValid) {
                        Text(
                            text = "URL must start with https:// or http://",
                            fontFamily = NeutralSansFamily,
                            fontSize = 11.5.sp,
                            color = palette.missedCallRed
                        )
                    }
                    OutlinedTextField(
                        value = authToken,
                        onValueChange = { authToken = it },
                        label = { Text("Optional access token", color = palette.secondaryText) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = palette.primaryText,
                            unfocusedTextColor = palette.primaryText,
                            focusedBorderColor = palette.primaryText,
                            unfocusedBorderColor = palette.subtleOutline
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Background check", fontFamily = NeutralSansFamily, fontSize = 14.sp, color = palette.primaryText)
                        Switch(
                            checked = autoCheck,
                            onCheckedChange = { autoCheck = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = palette.background,
                                checkedTrackColor = palette.primaryText,
                                uncheckedThumbColor = palette.secondaryText,
                                uncheckedTrackColor = palette.secondarySurface
                            )
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = isUrlValid,
                    onClick = {
                        otaManager.updateSourceConfig(trimmedUrl, authToken, autoCheck)
                        showSourceDialog = false
                    }
                ) {
                    Text(
                        "Save",
                        color = if (isUrlValid) palette.primaryText else palette.tertiaryText,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showSourceDialog = false }) {
                    Text("Cancel", color = palette.secondaryText)
                }
            }
        )
    }
}

@Composable
private fun ReleaseSummaryMeta(release: OtaReleaseInfo) {
    val palette = LocalAuraPalette.current
    Column {
        Text(
            text = "${release.title} (${release.tagName})",
            fontFamily = NeutralSansFamily,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.primaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = buildString {
                append(release.assetName)
                if (release.sizeBytes > 0L) append(" · ${formatByteSize(release.sizeBytes)}")
                if (release.expectedSha256 != null) append(" · SHA-256")
            },
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            color = palette.secondaryText
        )
    }
}

@Composable
private fun ReleaseAvailableCardContent(
    release: OtaReleaseInfo,
    primaryActionLabel: String,
    @DrawableRes primaryActionIconRes: Int,
    primaryColor: Color,
    onPrimaryAction: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ReleaseSummaryMeta(release = release)
        PrimaryOtaButton(
            label = primaryActionLabel,
            iconRes = primaryActionIconRes,
            containerColor = primaryColor,
            contentColor = Color.White,
            onClick = onPrimaryAction
        )
    }
}

@Composable
private fun PrimaryOtaButton(
    label: String,
    @DrawableRes iconRes: Int,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    val reducedMotion = LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tactilePressScale(interactionSource, reducedMotion, pressedScale = 0.96f)
            .clip(CircleShape)
            .background(containerColor)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = contentColor.copy(alpha = 0.2f)),
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        LineIcon(iconRes = iconRes, contentDescription = null, tint = contentColor, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            fontFamily = NeutralSansFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}

@Composable
fun UpdatePromptDialog(
    state: OtaUpdateState,
    onDownload: (OtaReleaseInfo) -> Unit,
    onLater: (OtaReleaseInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onInstall: (OtaReleaseInfo, File) -> Unit,
    onRequestInstallPermission: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val reducedMotion = LocalReducedMotion.current
    val phase = state.phase
    val activeRelease = when (phase) {
        is OtaPhase.UpdateAvailable -> phase.release
        is OtaPhase.Downloading -> phase.release
        is OtaPhase.Verifying -> phase.release
        is OtaPhase.ReadyToInstall -> phase.release
        is OtaPhase.Installing -> phase.release
        is OtaPhase.Error -> phase.release
        else -> null
    }
    val isBusy = phase is OtaPhase.Downloading || phase is OtaPhase.Verifying || phase is OtaPhase.Installing

    Dialog(
        onDismissRequest = {
            if (!isBusy) {
                if (activeRelease != null && (phase is OtaPhase.UpdateAvailable || phase is OtaPhase.ReadyToInstall)) {
                    onLater(activeRelease)
                } else {
                    onDismiss()
                }
            }
        },
        properties = DialogProperties(
            dismissOnBackPress = !isBusy,
            dismissOnClickOutside = !isBusy
        )
    ) {
        val dialogShape = RoundedCornerShape(20.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(dialogShape)
                .background(palette.bottomSheet)
                .border(0.5.dp, palette.subtleOutline, dialogShape)
                .modalTouchBoundary()
                .testTag("ota_prompt_dialog")
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                palette.accentPeach.copy(alpha = 0.72f),
                                palette.characterPink.copy(alpha = 0.6f),
                                palette.outgoingLavender.copy(alpha = 0.45f)
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (phase) {
                    is OtaPhase.UpdateAvailable -> {
                        val release = phase.release
                        Text(
                            text = "Update available",
                            fontFamily = EditorialSerifFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 20.sp,
                            color = palette.primaryText
                        )
                        Text(
                            text = buildString {
                                append("Version ${release.versionName}")
                                if (release.sizeBytes > 0L) append(" · ${formatByteSize(release.sizeBytes)}")
                            },
                            style = TextStyle(
                                fontFamily = NeutralSansFamily,
                                fontSize = 13.sp,
                                fontFeatureSettings = "tnum",
                                platformStyle = AuraPlatformTextStyle
                            ),
                            color = palette.secondaryText
                        )
                        val summary = remember(release.changelog) {
                            OtaVersionUtils.sanitizeChangelogSummary(release.changelog)
                        }
                        if (summary.isNotBlank()) {
                            Text(
                                text = summary,
                                fontFamily = NeutralSansFamily,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = palette.secondaryText,
                                maxLines = 6,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("ota_prompt_notes")
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TextButton(
                                onClick = { onLater(release) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("ota_prompt_later")
                            ) {
                                Text("Later", fontFamily = NeutralSansFamily, color = palette.secondaryText)
                            }
                            Row(
                                modifier = Modifier
                                    .weight(1.2f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.characterPink)
                                    .clickable(role = Role.Button) { onDownload(release) }
                                    .padding(vertical = 11.dp)
                                    .testTag("ota_prompt_download"),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Download",
                                    fontFamily = NeutralSansFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    color = Color(0xFF1F1622)
                                )
                            }
                        }
                    }

                    is OtaPhase.Downloading -> {
                        val hasKnownTotal = phase.totalBytes > 0L
                        val animatedProgress by animateFloatAsState(
                            targetValue = phase.progress,
                            animationSpec = tween(if (reducedMotion) 1 else 140),
                            label = "OtaDialogProgress"
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Downloading update",
                                fontFamily = EditorialSerifFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 19.sp,
                                color = palette.primaryText
                            )
                            if (hasKnownTotal) {
                                Text(
                                    text = "${(animatedProgress * 100).toInt()}%",
                                    style = TextStyle(
                                        fontFamily = NeutralSansFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        fontFeatureSettings = "tnum",
                                        platformStyle = AuraPlatformTextStyle
                                    ),
                                    color = palette.accentPeach
                                )
                            }
                        }
                        Text(
                            text = "Line v${phase.release.versionName}",
                            fontFamily = NeutralSansFamily,
                            fontSize = 13.sp,
                            color = palette.secondaryText
                        )
                        if (hasKnownTotal) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(palette.secondarySurface)
                                    .testTag("ota_prompt_progress")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(animatedProgress.coerceAtLeast(0.03f))
                                        .height(5.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(palette.characterPink, palette.accentPeach)
                                            )
                                        )
                                )
                            }
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .testTag("ota_prompt_progress_indeterminate"),
                                color = palette.characterPink,
                                trackColor = palette.secondarySurface
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val byteLabel = if (hasKnownTotal) {
                                "${formatByteSize(phase.bytesDownloaded)} / ${formatByteSize(phase.totalBytes)}"
                            } else {
                                "${formatByteSize(phase.bytesDownloaded)} downloaded"
                            }
                            Text(
                                text = byteLabel,
                                style = TextStyle(
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 12.sp,
                                    fontFeatureSettings = "tnum",
                                    platformStyle = AuraPlatformTextStyle
                                ),
                                color = palette.secondaryText
                            )
                            if (phase.bytesPerSecond > 0L) {
                                Text(
                                    text = "${formatByteSize(phase.bytesPerSecond)}/s",
                                    style = TextStyle(
                                        fontFamily = NeutralSansFamily,
                                        fontSize = 12.sp,
                                        fontFeatureSettings = "tnum",
                                        platformStyle = AuraPlatformTextStyle
                                    ),
                                    color = palette.tertiaryText
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = onCancelDownload,
                                modifier = Modifier.testTag("ota_prompt_cancel")
                            ) {
                                Text("Cancel", fontFamily = NeutralSansFamily, color = palette.secondaryText)
                            }
                        }
                    }

                    is OtaPhase.Verifying -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(
                                color = palette.accentPeach,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Verifying update…",
                                    fontFamily = EditorialSerifFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 18.sp,
                                    color = palette.primaryText
                                )
                                Text(
                                    text = "Checking package signature and integrity",
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 12.sp,
                                    color = palette.secondaryText
                                )
                            }
                        }
                    }

                    is OtaPhase.ReadyToInstall -> {
                        Text(
                            text = "Ready to install",
                            fontFamily = EditorialSerifFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 20.sp,
                            color = palette.primaryText
                        )
                        Text(
                            text = "Line v${phase.release.versionName} passed integrity and signature verification.",
                            fontFamily = NeutralSansFamily,
                            fontSize = 13.sp,
                            color = palette.secondaryText
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TextButton(
                                onClick = { onLater(phase.release) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("ota_prompt_later")
                            ) {
                                Text("Later", fontFamily = NeutralSansFamily, color = palette.secondaryText)
                            }
                            if (!state.canInstallPackages) {
                                Row(
                                    modifier = Modifier
                                        .weight(1.3f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(palette.primaryText)
                                        .clickable(role = Role.Button) { onRequestInstallPermission() }
                                        .padding(vertical = 11.dp),
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = "Allow in settings",
                                        fontFamily = NeutralSansFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = palette.background
                                    )
                                }
                            } else {
                                Row(
                                    modifier = Modifier
                                        .weight(1.2f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(palette.callGreen)
                                        .clickable(role = Role.Button) { onInstall(phase.release, phase.apkFile) }
                                        .padding(vertical = 11.dp)
                                        .testTag("ota_prompt_install"),
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = "Install",
                                        fontFamily = NeutralSansFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }

                    is OtaPhase.Installing -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(
                                color = palette.callGreen,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Installing update…",
                                    fontFamily = EditorialSerifFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 18.sp,
                                    color = palette.primaryText
                                )
                                Text(
                                    text = phase.message,
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 12.sp,
                                    color = palette.secondaryText
                                )
                            }
                        }
                    }

                    is OtaPhase.Error -> {
                        Text(
                            text = phase.title,
                            fontFamily = EditorialSerifFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 19.sp,
                            color = palette.missedCallRed
                        )
                        Text(
                            text = phase.message,
                            fontFamily = NeutralSansFamily,
                            fontSize = 13.sp,
                            color = palette.secondaryText
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TextButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("ota_prompt_close")
                            ) {
                                Text("Close", fontFamily = NeutralSansFamily, color = palette.secondaryText)
                            }
                            if (phase.release != null) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(palette.primarySurface)
                                        .border(0.5.dp, palette.subtleOutline, RoundedCornerShape(12.dp))
                                        .clickable(role = Role.Button) { onDownload(phase.release) }
                                        .padding(vertical = 10.dp),
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = "Retry",
                                        fontFamily = NeutralSansFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        color = palette.primaryText
                                    )
                                }
                            }
                        }
                    }

                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun ReleaseNotesCardSection(display: OtaReleaseNotesDisplay) {
    val palette = LocalAuraPalette.current
    val reducedMotion = LocalReducedMotion.current
    var showFullNotes by remember(display) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(if (reducedMotion) 1 else 180))
            .testTag("ota_release_notes_section")
    ) {
        SegmentedSectionLabel("What's new")
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = display.versionTitle,
                    fontFamily = NeutralSansFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = palette.primaryText
                )
                if (!display.dateLabel.isNullOrBlank()) {
                    Text(
                        text = display.dateLabel,
                        fontFamily = NeutralSansFamily,
                        fontSize = 12.sp,
                        color = palette.tertiaryText
                    )
                }
            }

            when {
                display.bullets.isNotEmpty() -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        display.bullets.forEach { bullet ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = "•",
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    color = palette.characterPink,
                                    modifier = Modifier.padding(end = 10.dp)
                                )
                                Text(
                                    text = bullet,
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    color = palette.secondaryText,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
                display.fallbackParagraphs.isNotEmpty() -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        display.fallbackParagraphs.forEach { paragraph ->
                            Text(
                                text = paragraph,
                                fontFamily = NeutralSansFamily,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = palette.secondaryText
                            )
                        }
                    }
                }
                else -> {
                    Text(
                        text = "No release notes provided for this update.",
                        fontFamily = NeutralSansFamily,
                        fontSize = 13.sp,
                        color = palette.tertiaryText
                    )
                }
            }

            if (display.fallbackParagraphs.isNotEmpty() && display.bullets.isNotEmpty()) {
                display.fallbackParagraphs.forEach { notice ->
                    Text(
                        text = notice,
                        fontFamily = NeutralSansFamily,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = palette.accentPeach
                    )
                }
            }

            if (display.hasExpandableDetails && !display.technicalDetails.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button) { showFullNotes = !showFullNotes }
                        .padding(horizontal = 4.dp, vertical = 10.dp)
                        .testTag("ota_release_notes_toggle"),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = if (showFullNotes) "Hide full notes" else "Show full notes",
                        fontFamily = NeutralSansFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = palette.characterPink
                    )
                }
                if (showFullNotes) {
                    Text(
                        text = display.technicalDetails,
                        fontFamily = NeutralSansFamily,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = palette.tertiaryText,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.primarySurface)
                            .padding(14.dp)
                            .testTag("ota_release_notes_full")
                    )
                }
            }
        }
    }
}

package com.aura.phone.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import com.aura.phone.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.phone.AuraApplication
import com.aura.phone.core.designsystem.components.SegmentedListItem
import com.aura.phone.core.designsystem.components.SegmentedSectionLabel
import com.aura.phone.core.designsystem.theme.LocalAuraPalette
import com.aura.phone.core.designsystem.theme.NeutralSansFamily

@Composable
internal fun CallDiagnosticsSection(app: AuraApplication) {
    val palette = LocalAuraPalette.current
    val context = LocalContext.current
    val diagnostics = app.callingDiagnostics
    if (!diagnostics.isEnabled) {
        EmptySubpageCard("Call diagnostics is available only in debug builds.")
        return
    }

    val events by diagnostics.events.collectAsState()
    val session by app.callRegistry.sessionState.collectAsState()
    val pending by app.callActionDispatcher.pendingOperations.collectAsState()
    val presentation by app.callPresentationCoordinator.state.collectAsState()
    var sessionTagInput by remember { mutableStateOf(diagnostics.sessionTag) }
    val appName = stringResource(R.string.app_name)
    val diagnosticsSubject = stringResource(R.string.diagnostics_subject, appName, diagnostics.sessionTag)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SegmentedSectionLabel("Two-device test session ID")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = sessionTagInput,
                onValueChange = { sessionTagInput = it },
                singleLine = true,
                placeholder = { Text("e.g. S01_A_TO_B", color = palette.tertiaryText) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = palette.primaryText,
                    unfocusedTextColor = palette.primaryText,
                    focusedBorderColor = palette.primaryText,
                    unfocusedBorderColor = palette.subtleOutline
                ),
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(palette.primarySurface)
                    .border(0.75.dp, palette.subtleOutline, CircleShape)
                    .clickable { diagnostics.setSessionTag(sessionTagInput) }
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text("Set", fontFamily = NeutralSansFamily, fontSize = 13.sp, color = palette.primaryText)
            }
        }

        SegmentedSectionLabel("Live Telecom state")
        val summaryRows = listOf(
            "Service bound" to session.isServiceBound.toString(),
            "Tracked calls" to session.calls.size.toString(),
            "Foreground call" to (session.foregroundCall?.let { "${it.id.take(8)} (${it.state})" } ?: "None"),
            "Presentation mode" to "${presentation.mode} (owner=${presentation.ownerCallId?.take(8) ?: "none"})",
            "Gen / Violations" to "g=${presentation.generation} viol=${presentation.invariantViolationCount} (${presentation.lastTransitionReason})",
            "Popup / FS / Dialer" to "pop=${presentation.isPopupAttached} fs=${presentation.isFullScreenVisible} dialer=${presentation.isDialerInForeground} lock=${presentation.isDeviceLocked}",
            "Audio route" to "${session.audioRoute} (avail=${session.availableAudioRoutes.joinToString(",")})",
            "Muted" to session.isMuted.toString(),
            "Pending ops" to pending.size.toString()
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            summaryRows.forEachIndexed { idx, (k, v) ->
                SegmentedListItem(index = idx, count = summaryRows.size) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(k, fontFamily = NeutralSansFamily, fontSize = 13.sp, color = palette.secondaryText)
                        Text(v, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = palette.primaryText)
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(palette.primarySurface)
                    .border(0.75.dp, palette.subtleOutline, CircleShape)
                    .clickable {
                        val header = summaryRows.joinToString("\n") { "${it.first}: ${it.second}" }
                        val report = diagnostics.exportRedactedReport(header)
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText(diagnosticsSubject, report))
                        Toast.makeText(context, "Redacted diagnostics copied", Toast.LENGTH_SHORT).show()
                    }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Copy report", fontFamily = NeutralSansFamily, fontSize = 13.sp, color = palette.primaryText)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(palette.primarySurface)
                    .border(0.75.dp, palette.subtleOutline, CircleShape)
                    .clickable {
                        val header = summaryRows.joinToString("\n") { "${it.first}: ${it.second}" }
                        val report = diagnostics.exportRedactedReport(header)
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, diagnosticsSubject)
                            putExtra(Intent.EXTRA_TEXT, report)
                        }
                        runCatching { context.startActivity(Intent.createChooser(shareIntent, "Export diagnostics")) }
                    }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Export", fontFamily = NeutralSansFamily, fontSize = 13.sp, color = palette.primaryText)
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(palette.primarySurface)
                    .border(0.75.dp, palette.subtleOutline, CircleShape)
                    .clickable { diagnostics.clear() }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Clear", fontFamily = NeutralSansFamily, fontSize = 13.sp, color = palette.secondaryText)
            }
        }

        SegmentedSectionLabel("Event timeline (${events.size})")
        if (events.isEmpty()) {
            EmptySubpageCard("No Telecom events recorded yet.")
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.primarySurface)
                    .border(0.75.dp, palette.subtleOutline, RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                events.asReversed().take(80).forEach { ev ->
                    Text(
                        text = "#${ev.seq} +${ev.elapsedMs}ms [${ev.category}]${ev.callId?.let { " ($it)" } ?: ""} ${ev.message}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Normal,
                        color = palette.primaryText
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

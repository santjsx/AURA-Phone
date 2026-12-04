package com.aura.phone.ui.onboarding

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.phone.R
import com.aura.phone.core.designsystem.components.LineIcon
import com.aura.phone.core.designsystem.theme.EditorialSerifFamily
import com.aura.phone.core.designsystem.theme.LocalAuraPalette
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.designsystem.theme.ViceGradients

@Composable
fun DefaultDialerPrompt(
    isDefaultDialer: Boolean,
    onRequestDefaultDialer: () -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.primarySurface)
            .padding(16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(palette.secondarySurface),
                contentAlignment = Alignment.Center
            ) {
                LineIcon(
                    iconRes = if (isDefaultDialer) R.drawable.ic_line_success else R.drawable.ic_line_shield,
                    contentDescription = null,
                    tint = if (isDefaultDialer) palette.callGreen else palette.accentOrchid,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isDefaultDialer) "Default Phone active" else stringResource(R.string.onboarding_title),
                    fontFamily = EditorialSerifFamily,
                    fontSize = 18.sp,
                    color = palette.primaryText
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isDefaultDialer) {
                        stringResource(R.string.status_default_granted)
                    } else {
                        stringResource(R.string.default_dialer_prompt_subtitle, stringResource(R.string.app_name))
                    },
                    fontFamily = NeutralSansFamily,
                    fontSize = 12.sp,
                    color = palette.secondaryText
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(CircleShape)
                .background(if (isDefaultDialer) palette.callGreen else palette.primaryText)
                .clickable(role = Role.Button) {
                    if (isDefaultDialer) onContinue() else onRequestDefaultDialer()
                },
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!isDefaultDialer) {
                    LineIcon(
                        iconRes = R.drawable.ic_line_call,
                        contentDescription = null,
                        tint = palette.background,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = if (isDefaultDialer) stringResource(R.string.btn_continue) else stringResource(R.string.btn_set_default),
                    fontFamily = NeutralSansFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (isDefaultDialer) Color.White else palette.background
                )
            }
        }
    }
}

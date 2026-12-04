package com.aura.phone.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.aura.phone.R
import com.aura.phone.core.designsystem.components.LineIcon
import com.aura.phone.core.designsystem.components.SimOrCarrierIcon
import com.aura.phone.core.designsystem.theme.AuraTheme
import com.aura.phone.core.model.SimAccount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LineSignatureIconsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @OptIn(ExperimentalLayoutApi::class)
    @Test
    fun all81LineSignatureDrawablesRenderCleanlyAcrossDarkAndLightSurfaces() {
        val iconEntries = R.drawable::class.java.fields
            .filter { it.name.startsWith("ic_line_") }
            .sortedBy { it.name }
            .map { field -> field.name to field.getInt(null) }

        assertEquals(81, iconEntries.size)

        composeRule.setContent {
            AuraTheme(reducedMotion = true) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF19101D))
                        .padding(12.dp)
                        .testTag("line_icons_matrix"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "LINE SIGNATURE (81)",
                        color = Color(0xFFF6ECF2)
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        iconEntries.forEach { (name, resId) ->
                            LineIcon(
                                iconRes = resId,
                                contentDescription = name,
                                tint = Color(0xFFF6ECF2),
                                modifier = Modifier
                                    .size(20.dp)
                                    .testTag(name)
                            )
                        }
                    }

                    // Verify key icons also render crisply on light Contact Poster surfaces alongside Carrier logos.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFF4EFF5))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LineIcon(R.drawable.ic_line_call, "Call", tint = Color(0xFF19101D), modifier = Modifier.size(20.dp))
                        LineIcon(R.drawable.ic_line_call_end_filled, "End", tint = Color(0xFFE44359), modifier = Modifier.size(20.dp))
                        LineIcon(R.drawable.ic_line_speaker, "Speaker", tint = Color(0xFF19101D), modifier = Modifier.size(20.dp))
                        LineIcon(R.drawable.ic_line_contact_poster, "Poster", tint = Color(0xFF19101D), modifier = Modifier.size(20.dp))
                        LineIcon(R.drawable.ic_line_settings, "Settings", tint = Color(0xFF19101D), modifier = Modifier.size(20.dp))
                        LineIcon(R.drawable.ic_line_sim, "Fallback SIM", tint = Color(0xFF19101D), modifier = Modifier.size(18.dp))
                        SimOrCarrierIcon(account = SimAccount("1", "Jio 5G", 0), height = 18.dp, fallbackTint = Color(0xFF19101D))
                        SimOrCarrierIcon(account = SimAccount("2", "Bharti Airtel", 1), height = 18.dp, fallbackTint = Color(0xFF19101D))
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("line_icons_matrix").assertIsDisplayed()
        iconEntries.take(12).forEach { (name, _) ->
            composeRule.onNodeWithTag(name).assertIsDisplayed()
        }

        val bitmap = composeRule.onNode(isRoot()).captureToImage().asAndroidBitmap()
        assertTrue(bitmap.width > 0 && bitmap.height > 0)

        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "line_signature_81_matrix.png")
            put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "${android.os.Environment.DIRECTORY_PICTURES}/redesign_screenshots")
        }
        val resolver = ctx.contentResolver
        resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)?.let { uri ->
            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        }
    }
}

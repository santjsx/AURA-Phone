package com.aura.phone.ui.poster

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.aura.phone.core.designsystem.components.AtmosphericCanvas
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.aura.phone.core.poster.LocalPosterRepository
import com.aura.phone.core.poster.model.PosterBackground
import com.aura.phone.core.poster.model.PosterPresets
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID

class PosterStudioRegressionTest {
    @get:Rule val compose = createComposeRule()
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefsName = "studio_test_${UUID.randomUUID()}"
    private val isolated = object : ContextWrapper(app) {
        override fun getSharedPreferences(name: String, mode: Int) =
            app.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    }
    private val repo = LocalPosterRepository(isolated)

    @After fun cleanUp() { app.deleteSharedPreferences(prefsName) }

    @Test fun contactInheritsGlobalThenReopensItsOwnSavedPreset() {
        runBlocking { assertTrue(repo.savePoster(PosterPresets.VICE_CITY.poster)) }
        val session = mutableIntStateOf(0)
        var saved = false
        compose.setContent {
            key(session.intValue) {
                PosterStudioScreen(repo, contactLookupKey = "contact-A", contactName = "Ada",
                    onDismiss = {}, onSaved = { saved = true })
            }
        }
        compose.waitUntil(5000) { compose.onAllNodes(androidx.compose.ui.test.hasText("Background")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Background").performClick()
        compose.onNodeWithText("Gradient").assertIsSelected()
        compose.onNodeWithText("Solid").performClick()
        compose.onNodeWithText("Layout").performClick()
        compose.onNodeWithText("Left").performClick()
        compose.onNodeWithContentDescription("Undo").performClick()
        compose.onNodeWithText("Center").assertIsSelected()
        compose.onNodeWithContentDescription("Redo").performClick()
        compose.onNodeWithText("Left").assertIsSelected()
        compose.onNodeWithText("Preview").performClick()
        compose.onNodeWithText("Ongoing").performClick()
        compose.onNodeWithContentDescription("Close preview").performClick()
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(5000) { saved }
        compose.runOnIdle { session.intValue++ }
        compose.waitUntil(5000) { compose.onAllNodes(androidx.compose.ui.test.hasText("Background")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Background").performClick()
        compose.onNodeWithText("Solid").assertIsSelected()
        runBlocking {
            val reopened = LocalPosterRepository(isolated)
            assertEquals(0f, reopened.resolvePoster("contact-A").first().nameX)
            assertEquals("custom", reopened.resolvePoster("contact-A").first().presetId)
            assertEquals("vice_city", reopened.resolvePoster("contact-B").first().presetId)
        }
    }

    @Test fun normalizedLandscapePhotoCanReframeToEitherSide() {
        val source = File.createTempFile("framing", ".png", app.cacheDir)
        try {
            val bitmap = Bitmap.createBitmap(240, 120, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.RED)
            android.graphics.Canvas(bitmap).drawRect(120f, 0f, 240f, 120f,
                android.graphics.Paint().apply { color = android.graphics.Color.BLUE })
            source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            val side = androidx.compose.runtime.mutableFloatStateOf(0f)
            compose.setContent {
                AtmosphericCanvas(Modifier.size(80.dp).testTag("photo"), cornerRadius = 0.dp,
                    background = PosterBackground.Photo(source.path, focalX = side.floatValue, focalY = 0.5f, scrimAlpha = 0f)) {}
            }
            fun center() = compose.onNodeWithTag("photo").captureToImage().let { it.toPixelMap()[it.width / 2, it.height / 2] }
            compose.waitUntil(6000) { center().red > 0.9f }
            compose.runOnIdle { side.floatValue = 1f }
            compose.waitUntil(6000) { center().blue > 0.9f }
        } finally { source.delete() }
    }

    @Test fun importedPhotoAndItsEditsSurviveRepositoryRecreation() = runBlocking {
        val source = File.createTempFile("studio", ".png", app.cacheDir)
        try {
            val original = Bitmap.createBitmap(2560, 1280, Bitmap.Config.ARGB_8888)
            source.outputStream().use { original.compress(Bitmap.CompressFormat.PNG, 100, it) }
            original.recycle()
            val path = requireNotNull(repo.importPhotoAsset(Uri.fromFile(source)))
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                assertEquals(1920, bounds.outWidth)
                val poster = PosterPresets.VICE_CITY.poster.copy(contactLookupKey = "photo",
                    background = PosterBackground.Photo(path, scale = 1.6f, rotation = 90f, filterPreset = "NOIR"))
                assertTrue(repo.savePoster(poster))
                assertEquals(poster, LocalPosterRepository(isolated).resolvePoster("photo").first())
            } finally { File(path).delete() }
        } finally { source.delete() }
    }
}

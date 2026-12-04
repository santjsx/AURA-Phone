package com.aura.phone.ui.poster

import androidx.lifecycle.SavedStateHandle
import com.aura.phone.core.poster.PosterError
import com.aura.phone.core.poster.PosterErrorReason
import com.aura.phone.core.poster.PosterRepository
import com.aura.phone.core.poster.PosterSaveResult
import com.aura.phone.core.poster.model.PosterPresets
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PosterStudioViewModelTest {
    @Test
    fun continuousEditsUndoTogetherAndDraftSurvivesFailedSaveAndRecreation() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val saved = SavedStateHandle()
            val repo = mockk<PosterRepository>(relaxed = true)
            val seed = PosterPresets.VICE_CITY.poster
            val first = PosterStudioViewModel(saved)
            first.open("session", repo, "Ada", seed)
            runCurrent()
            val initial = requireNotNull(first.state.value.draft)
            assertFalse(first.state.value.hasUnsavedChanges)

            first.edit(initial.copy(nameY = 0.6f), continuous = true)
            first.edit(initial.copy(nameY = 0.8f), continuous = true)
            first.finishGesture()
            assertTrue(first.state.value.hasUnsavedChanges)

            first.undo()
            assertEquals(initial, first.state.value.draft)
            assertFalse(first.state.value.canUndo)
            assertFalse(first.state.value.hasUnsavedChanges)

            first.redo()
            val edited = initial.copy(nameY = 0.8f)
            assertEquals(edited, first.state.value.draft)
            assertTrue(first.state.value.hasUnsavedChanges)

            val restored = PosterStudioViewModel(saved)
            restored.open("session", repo, "Ada", null)
            runCurrent()
            assertEquals(edited, restored.state.value.draft)
            assertTrue(restored.state.value.hasUnsavedChanges)

            val expectedSavedPayload = edited.copy(version = 4)
            coEvery { repo.savePosterDetailed(expectedSavedPayload) } returnsMany listOf(
                PosterSaveResult.Failure(
                    PosterError(PosterErrorReason.PERSISTENCE_FAILED, "Couldn't save the poster. Try again.")
                ),
                PosterSaveResult.Success(expectedSavedPayload.copy(revision = 2L))
            )

            restored.close(true)
            runCurrent()
            assertEquals(edited, restored.state.value.draft)
            assertNotNull(restored.state.value.error)
            assertFalse(restored.state.value.finished)

            restored.close(true)
            runCurrent()
            assertTrue(restored.state.value.finished)
            assertFalse(restored.state.value.hasUnsavedChanges)
            coVerify(exactly = 2) { repo.savePosterDetailed(expectedSavedPayload) }
        } finally {
            Dispatchers.resetMain()
        }
    }
}

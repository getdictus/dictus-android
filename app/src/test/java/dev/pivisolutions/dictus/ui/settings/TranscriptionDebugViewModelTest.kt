package dev.pivisolutions.dictus.ui.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.pivisolutions.dictus.debug.TranscriptionDebugStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class TranscriptionDebugViewModelTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Before fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = TranscriptionDebugViewModel(
        TranscriptionDebugStore(File(folder.root, TranscriptionDebugStore.FILE_NAME), folder.root),
        PreferenceDataStoreFactory.create { File(folder.root, "test.preferences_pb") },
    )

    @Test
    fun `an exported copy without entries can be cleared, not exported`() = runBlocking {
        File(folder.root, "dictus-polish-debug-20261230-120000.json").writeText("{}")

        val state = viewModel().state.first { !it.refreshing }

        assertEquals(0, state.storedCount)
        assertTrue(state.canClear)
    }

    @Test
    fun `nothing stored leaves nothing to clear`() = runBlocking {
        assertFalse(viewModel().state.first { !it.refreshing }.canClear)
    }
}

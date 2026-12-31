package dev.pivisolutions.dictus.ime.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The popup option height follows the row height as iOS `longpressKeySize` (#554): 60 % of the
 * row less two 12 dp insets, at least 24 dp.
 */
class KeyPopupSizeTest {

    @Test fun `every phone row gives the 24 dp floor`() {
        for (row in listOf(MIN_ROW_HEIGHT_DP, 53f, MAX_ROW_HEIGHT_DP)) {
            assertEquals("row $row", 24f, keyPopupOptionHeight(row.dp).value, 0.01f)
            assertEquals("row $row", 48f, keyPopupHeight(row.dp).value, 0.01f)
        }
    }

    @Test fun `two taller rows give two sizes`() {
        assertEquals(33.6f, keyPopupOptionHeight(80.dp).value, 0.01f)
        assertEquals(45.6f, keyPopupOptionHeight(100.dp).value, 0.01f)
        assertEquals(69.6f, keyPopupHeight(100.dp).value, 0.01f)
    }

    @Test fun `the preview spans the key cell and its insets`() {
        assertEquals(35f + 4f + 24f, keyPreviewWidth(35.dp, 4.dp).value, 0.01f)
    }
}

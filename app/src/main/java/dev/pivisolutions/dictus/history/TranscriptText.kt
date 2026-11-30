package dev.pivisolutions.dictus.history

import android.graphics.Rect as AndroidRect
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import dev.pivisolutions.dictus.R
import dev.pivisolutions.dictus.core.vocabulary.ObservedVariant

/**
 * The variant « Ajouter au vocabulaire » would open the sheet with, or null when the item is not
 * offered: the selection gives no variant ([ObservedVariant]), or the vocabulary is not available
 * (Pro and its switch, iOS `VocabularyAvailability.isEntitled`). iOS's condition (#723), read when
 * the menu opens.
 */
internal fun vocabularyVariantFor(text: String, selection: TextRange, isVocabularyAvailable: Boolean): String? {
    if (!isVocabularyAvailable || selection.collapsed) return null
    return ObservedVariant.from(text.substring(selection.min, selection.max))
}

/**
 * The text of a saved transcript, selectable word by word, whose selection toolbar offers
 * « Ajouter au vocabulaire » right after Copy. Port of iOS `TranscriptTextView` (#723 on iOS, #210).
 *
 * WHY a read-only [BasicTextField] and not `SelectionContainer`: a `SelectionContainer` never says
 * what is selected, and the item needs the selection. A read-only field keeps it in its
 * [TextFieldValue], opens no keyboard and draws no cursor.
 *
 * WHY a [TextToolbar] of its own: Compose 1.7's toolbar has a fixed set of items (copy, paste, cut,
 * select all). This one draws the same floating ActionMode with one more item.
 *
 * @param isVocabularyAvailable read each time the toolbar opens, as iOS: Pro or the switch can
 *   change while the screen is open.
 */
@Composable
fun TranscriptText(
    text: String,
    style: TextStyle,
    isVocabularyAvailable: Boolean,
    onAddToVocabulary: (variant: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var value by remember(text) { mutableStateOf(TextFieldValue(text)) }
    val currentValue by rememberUpdatedState(value)
    val available by rememberUpdatedState(isVocabularyAvailable)
    val onAdd by rememberUpdatedState(onAddToVocabulary)
    val view = LocalView.current
    val addLabel = stringResource(R.string.history_add_to_vocabulary)
    val toolbar = remember(view, addLabel) {
        VocabularyTextToolbar(view, addLabel) {
            vocabularyVariantFor(currentValue.text, currentValue.selection, available)
                ?.let { variant -> { onAdd(variant) } }
        }
    }
    DisposableEffect(toolbar) { onDispose { toolbar.hide() } }

    CompositionLocalProvider(LocalTextToolbar provides toolbar) {
        BasicTextField(
            value = value,
            // Read-only: only the selection moves. The text stays the transcript's.
            onValueChange = { value = it.copy(text = text) },
            readOnly = true,
            textStyle = style,
            modifier = modifier.testTag("history_detail_text"),
        )
    }
}

/**
 * The platform's floating text toolbar, as Compose's own `AndroidTextToolbar` draws it, with
 * « Ajouter au vocabulaire » after Copy. [addAction] is asked each time the menu is prepared and
 * returns null when the item is not offered.
 */
private class VocabularyTextToolbar(
    private val view: View,
    private val addLabel: String,
    private val addAction: () -> (() -> Unit)?,
) : TextToolbar {

    private var actionMode: ActionMode? = null
    private var rect = Rect.Zero
    private var items: List<Pair<String, () -> Unit>> = emptyList()

    override var status: TextToolbarStatus = TextToolbarStatus.Hidden
        private set

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?,
    ) {
        this.rect = rect
        items = listOfNotNull(
            onCopyRequested?.let { view.context.getString(android.R.string.copy) to it },
            addAction()?.let { addLabel to it },
            onPasteRequested?.let { view.context.getString(android.R.string.paste) to it },
            onCutRequested?.let { view.context.getString(android.R.string.cut) to it },
            onSelectAllRequested?.let { view.context.getString(android.R.string.selectAll) to it },
        )
        status = TextToolbarStatus.Shown
        val mode = actionMode
        if (mode == null) {
            actionMode = view.startActionMode(callback, ActionMode.TYPE_FLOATING)
        } else {
            mode.invalidate()
            mode.invalidateContentRect()
        }
    }

    override fun hide() {
        status = TextToolbarStatus.Hidden
        actionMode?.finish()
        actionMode = null
    }

    private val callback = object : ActionMode.Callback2() {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean = true

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
            menu.clear()
            items.forEachIndexed { index, (label, _) ->
                menu.add(Menu.NONE, index, index, label).setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
            }
            return true
        }

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
            val action = items.getOrNull(item.itemId)?.second
            // Hidden first: Select all shows the toolbar again from inside its action.
            hide()
            action?.invoke()
            return true
        }

        override fun onDestroyActionMode(mode: ActionMode) {
            actionMode = null
            status = TextToolbarStatus.Hidden
        }

        override fun onGetContentRect(mode: ActionMode, view: View, outRect: AndroidRect) {
            outRect.set(rect.left.toInt(), rect.top.toInt(), rect.right.toInt(), rect.bottom.toInt())
        }
    }
}

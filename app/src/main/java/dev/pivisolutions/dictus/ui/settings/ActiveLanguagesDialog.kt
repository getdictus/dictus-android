package dev.pivisolutions.dictus.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pivisolutions.dictus.R
import dev.pivisolutions.dictus.core.theme.DictusColors
import dev.pivisolutions.dictus.core.theme.LocalDictusColors

/**
 * « Langues actives » (#486): one checkbox per keyboard language, its layout underneath. A tap on
 * ☰ cycles only the checked ones. The last checked line is greyed and cannot be unchecked.
 * Every tap is saved at once, like the other rows of Réglages.
 */
@Composable
fun ActiveLanguagesDialog(
    options: List<ActiveLanguageOption>,
    onToggle: (code: String, active: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_active_languages)) },
        text = {
            Column {
                options.forEach { option ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = option.checked,
                                enabled = !option.locked,
                                role = Role.Checkbox,
                                onValueChange = { onToggle(option.code, it) },
                            )
                            .padding(vertical = 4.dp)
                            .testTag("settings.keyboard.activeLanguages.${option.code}"),
                    ) {
                        Checkbox(
                            checked = option.checked,
                            // The row handles the tap, so the box is one target for TalkBack.
                            onCheckedChange = null,
                            enabled = !option.locked,
                            colors = CheckboxDefaults.colors(checkedColor = DictusColors.Accent),
                        )
                        Column(modifier = Modifier.padding(start = 12.dp)) {
                            Text(
                                text = option.name,
                                color = MaterialTheme.colorScheme.onBackground,
                                fontSize = 16.sp,
                            )
                            Text(
                                text = option.layout,
                                color = LocalDictusColors.current.textSecondary,
                                fontSize = 13.sp,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_ok)) }
        },
    )
}

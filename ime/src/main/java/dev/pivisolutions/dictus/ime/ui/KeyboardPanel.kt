package dev.pivisolutions.dictus.ime.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pivisolutions.dictus.core.theme.DictusColors
import dev.pivisolutions.dictus.ime.R
import dev.pivisolutions.dictus.ime.haptics.HapticHelper
import dev.pivisolutions.dictus.ime.language.KeyboardLayout
import dev.pivisolutions.dictus.ime.language.KeyboardPanelRow
import dev.pivisolutions.dictus.ime.language.KeyboardPanelState
import dev.pivisolutions.dictus.ime.language.SupportedLanguage

/**
 * The keyboard panel (#191), ported from iOS `KeyboardPanelView` (develop): in the key area under
 * the bar, at the key area's height, the keyboard languages with the active one checked, and on
 * each row one pill per [KeyboardLayout].
 *
 * Neither choice closes the panel (iOS #272): a row carries two choices, and closing on the first
 * takes the second away. The bar's ✕ is the way out, and the system back key.
 *
 * WHY the pills come from [KeyboardLayout.entries]: a new layout shows up here with no other
 * change, as QWERTZ did on iOS (#151).
 *
 * The only animation is iOS's open fade, 0.18 s ease-out on this content, never on the bar or the
 * height. Compose scales it by the system animator duration, so « Supprimer les animations » turns
 * it off, as iOS's reduced motion does.
 */
@Composable
fun KeyboardPanel(
    state: KeyboardPanelState,
    onSelectLanguage: (SupportedLanguage) -> Unit,
    onSelectLayout: (KeyboardLayout, SupportedLanguage) -> Unit,
    modifier: Modifier = Modifier,
) {
    val contentAlpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        contentAlpha.animateTo(1f, tween(durationMillis = 180, easing = EaseOut))
    }
    val secondary = panelSecondaryLabel()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(LocalKeyboardSizing.current.keyAreaHeight)
            .background(MaterialTheme.colorScheme.background)
            .alpha(contentAlpha.value),
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = secondary.copy(alpha = 0.3f))

        // Two column headers: without the second, the pills read as a state badge (iOS #272).
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp),
        ) {
            PanelHeader(stringResource(R.string.ime_panel_keyboard_language), secondary)
            Spacer(modifier = Modifier.weight(1f))
            PanelHeader(stringResource(R.string.ime_panel_layout), secondary)
        }

        // Scrollable so a short key area (landscape) clips nothing.
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            state.rows.forEach { row ->
                LanguageRow(row, secondary, onSelectLanguage, onSelectLayout)
            }
        }
    }
}

@Composable
private fun PanelHeader(text: String, color: Color) {
    Text(
        text = text.uppercase(),
        color = color,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
    )
}

/**
 * One row: the language on the left, its layout pills on the right. Sibling controls, each with
 * the row's full 44dp height as its touch target, as iOS draws them.
 */
@Composable
private fun LanguageRow(
    row: KeyboardPanelRow,
    secondary: Color,
    onSelectLanguage: (SupportedLanguage) -> Unit,
    onSelectLayout: (KeyboardLayout, SupportedLanguage) -> Unit,
) {
    val view = LocalView.current
    val label = MaterialTheme.colorScheme.onBackground
    val name = row.language.profile.displayName
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(ROW_HEIGHT)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(ROW_HEIGHT)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    HapticHelper.performKeyHaptic(view)
                    onSelectLanguage(row.language)
                }
                .clearAndSetSemantics {
                    contentDescription = name
                    role = Role.Button
                    selected = row.isActive
                    onClick {
                        onSelectLanguage(row.language)
                        true
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.width(18.dp), contentAlignment = Alignment.Center) {
                if (row.isActive) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        tint = label,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = name,
                color = label,
                fontSize = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        KeyboardLayout.entries.forEach { layout ->
            LayoutPill(
                layout = layout,
                language = row.language,
                isSelected = row.layout == layout,
                secondary = secondary,
                onClick = {
                    HapticHelper.performKeyHaptic(view)
                    onSelectLayout(layout, row.language)
                },
            )
        }
    }
}

/** A layout pill: 28dp drawn, the row's 44dp to tap. */
@Composable
private fun LayoutPill(
    layout: KeyboardLayout,
    language: SupportedLanguage,
    isSelected: Boolean,
    secondary: Color,
    onClick: () -> Unit,
) {
    val name = layout.persistedValue.uppercase()
    val description = "${language.profile.displayName}, $name"
    Box(
        modifier = Modifier
            .height(ROW_HEIGHT)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                selected = isSelected
                onClick {
                    onClick()
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .height(28.dp)
                .clip(PillShape)
                .background(if (isSelected) DictusColors.Accent else panelTertiaryFill())
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = name,
                color = if (isSelected) Color.White else secondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

/** iOS `.secondary` (secondaryLabel): 60 % of the label color of each appearance. */
@Composable
@ReadOnlyComposable
private fun panelSecondaryLabel(): Color =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
        Color(0xFFEBEBF5).copy(alpha = 0.6f)
    } else {
        Color(0xFF3C3C43).copy(alpha = 0.6f)
    }

/** iOS `tertiarySystemFill`, the unselected pill. */
@Composable
@ReadOnlyComposable
private fun panelTertiaryFill(): Color =
    Color(0xFF767680).copy(alpha = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) 0.24f else 0.12f)

private val ROW_HEIGHT = 44.dp
private val PillShape = RoundedCornerShape(8.dp)

// SwiftUI .easeOut: cubic-bezier(0, 0, 0.58, 1).
private val EaseOut = CubicBezierEasing(0f, 0f, 0.58f, 1f)

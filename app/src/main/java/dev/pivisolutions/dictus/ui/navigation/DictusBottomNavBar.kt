package dev.pivisolutions.dictus.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import dev.pivisolutions.dictus.R
import dev.pivisolutions.dictus.core.theme.DictusColors
import androidx.compose.material3.MaterialTheme
import dev.pivisolutions.dictus.navigation.AppDestination

private val BarHeight = 80.dp
private val BarMargin = 8.dp

@Composable
private fun bottomNavBarInsets(): WindowInsets =
    WindowInsets.tappableElement.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)

/**
 * Height the bar takes at the bottom of the window, its margins and insets included.
 *
 * WHY: the bar is drawn over the tab screens rather than beside them, so the NavHost keeps one
 * size when the bar comes and goes (#444). The tab screens leave this much room at their bottom.
 */
@Composable
fun bottomNavBarHeight(windowInsets: WindowInsets = bottomNavBarInsets()): Dp =
    BarHeight + BarMargin * 2 + windowInsets.asPaddingValues().calculateBottomPadding()

/**
 * Pill-style bottom navigation bar with 3 tabs: Accueil, Modèles, Réglages.
 *
 * WHY pill style: The Dictus design language uses a rounded container for the nav bar
 * to match the iOS app's visual style. The pill shape (corner 31dp) is distinct from
 * Material 3's default NavigationBar and is specified in mockup frame `d7cJl`.
 *
 * WHY no NavigationBar: Material 3's NavigationBar applies elevation and color theming
 * that would require significant overrides. A custom implementation using a Box with
 * rounded corners is simpler and maps 1:1 to the spec.
 *
 * WHY Memory icon for Modèles: Chip/processor icon better represents "model management"
 * semantics than a download arrow. Matches iOS visual parity for the models tab.
 *
 * WHY equal-weight tabs: The three labels have different widths ("Home" vs "Settings"),
 * so Arrangement.SpaceEvenly left the middle tab off the screen's centre axis. Each tab now
 * occupies an equal 1/3 cell and centres its content inside it, which puts the middle tab
 * exactly on the centre axis regardless of label length or locale.
 *
 * WHY filled pill indicator: Replaces the small 8dp dot with a translucent filled pill
 * behind the active tab for improved visibility and iOS visual parity.
 *
 * WHY tappableElement insets (#343): targetSdk 36 makes the window edge-to-edge from
 * Android 15, so the bar has to keep clear of the system navigation bar itself. The
 * tappable-element insets cover the 3-button bar (at the bottom, or on the side in
 * landscape) and are zero for the gesture handle, which the bar may overlap: gesture
 * navigation keeps the same look. Before Android 15 the window fits the system bars and
 * these insets are zero.
 *
 * @param currentRoute The current navigation route string used to highlight the active tab.
 * @param onNavigate Callback invoked when the user taps a tab.
 * @param windowInsets System insets the bar keeps clear of.
 */
@Composable
fun DictusBottomNavBar(
    currentRoute: String,
    onNavigate: (AppDestination) -> Unit,
    windowInsets: WindowInsets = bottomNavBarInsets(),
) {
    Box(
        modifier = Modifier
            .windowInsetsPadding(windowInsets)
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = BarMargin)
            .height(BarHeight)
            .clip(RoundedCornerShape(31.dp))
            .background(MaterialTheme.colorScheme.surface),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NavTab(
                label = stringResource(R.string.nav_home),
                icon = Icons.Outlined.Home,
                isActive = currentRoute == AppDestination.Home.route,
                onClick = { onNavigate(AppDestination.Home) },
            )
            NavTab(
                label = stringResource(R.string.nav_models),
                icon = Icons.Outlined.Memory,
                isActive = currentRoute == AppDestination.Models.route,
                onClick = { onNavigate(AppDestination.Models) },
            )
            NavTab(
                label = stringResource(R.string.nav_settings),
                icon = Icons.Outlined.Settings,
                isActive = currentRoute == AppDestination.Settings.route,
                onClick = { onNavigate(AppDestination.Settings) },
            )
        }
    }
}

@Composable
private fun RowScope.NavTab(
    label: String,
    icon: ImageVector,
    isActive: Boolean,
    onClick: () -> Unit,
) {
    // Active tab uses AccentHighlight tint; unselected uses theme-aware muted color
    // In dark theme: white at 70% opacity. In light theme: dark gray (matches iOS).
    val unselectedColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
    val iconTint = if (isActive) DictusColors.AccentHighlight else unselectedColor
    val labelColor = if (isActive) DictusColors.AccentHighlight else unselectedColor

    // Equal-width cell: each tab owns exactly 1/3 of the bar and centres its pill inside it
    Box(
        modifier = Modifier.weight(1f),
        contentAlignment = Alignment.Center,
    ) {
        // Filled pill background behind active tab for iOS visual parity and improved visibility
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(
                    if (isActive) DictusColors.Accent.copy(alpha = 0.15f) else Color.Transparent
                )
                .clickable(role = Role.Tab, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = iconTint,
                    modifier = Modifier.padding(0.dp),
                )
                Text(
                    text = label,
                    color = labelColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

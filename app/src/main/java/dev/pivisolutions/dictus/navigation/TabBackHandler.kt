package dev.pivisolutions.dictus.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState

/**
 * Back from the [route] tab (Home, Models, Settings) to the entry under it, with no predictive
 * preview.
 *
 * WHY (#311): with predictive back on, the NavHost would scrub the tab fade-through with the
 * finger. iOS has no back swipe between tabs (DictusApp/Views/MainTabView.swift, one
 * NavigationStack per tab of a TabView), so the swipe stays a plain back here: the fade plays
 * once the finger lifts, as before. A plain [BackHandler] composed inside a destination is
 * registered after the NavHost's own handler and so takes the gesture first.
 *
 * Enabled only while [route] is the current entry, so a screen pushed over the tab keeps the
 * NavHost's preview, and only with an entry under it, so the tab that is the graph's start (Home,
 * or Models when the app is launched on it) leaves back to Android.
 */
@Composable
internal fun TabBackHandler(navController: NavController, route: String) {
    val current by navController.currentBackStackEntryAsState()
    BackHandler(
        enabled = current?.destination?.route == route && navController.previousBackStackEntry != null,
    ) {
        navController.popBackStack()
    }
}

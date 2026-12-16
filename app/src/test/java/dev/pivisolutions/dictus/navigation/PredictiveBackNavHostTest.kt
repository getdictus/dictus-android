package dev.pivisolutions.dictus.navigation

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The back swipe with predictive back on (#311), on a NavHost wired as AppNavHost's: the same
 * transitions, the History sheet, a screen pushed from Settings, and [TabBackHandler] on the
 * three tabs.
 */
@RunWith(RobolectricTestRunner::class)
class PredictiveBackNavHostTest {

    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var navController: NavHostController
    private val home = AppDestination.Home.route
    private val models = AppDestination.Models.route
    private val settings = AppDestination.Settings.route
    private val history = AppDestination.History.route
    private val licences = AppDestination.Licences.route

    private fun setNavHost(start: String = home) {
        composeRule.setContent {
            navController = rememberNavController()
            NavHost(
                navController = navController,
                startDestination = start,
                enterTransition = { screenEnter() },
                exitTransition = { screenExit() },
                popEnterTransition = { screenPopEnter() },
                popExitTransition = { screenPopExit() },
            ) {
                composable(home) {
                    TabBackHandler(navController, home)
                    Screen(home)
                }
                composable(models) {
                    TabBackHandler(navController, models)
                    Screen(models)
                }
                composable(settings) {
                    TabBackHandler(navController, settings)
                    Screen(settings)
                }
                composable(history) { Screen(history) }
                composable(licences) { Screen(licences) }
            }
        }
        composeRule.waitForIdle()
    }

    @Composable
    private fun Screen(route: String) = Text(route, Modifier.testTag(route))

    private fun onUi(block: () -> Unit) {
        composeRule.runOnUiThread(block)
        composeRule.waitForIdle()
    }

    private val dispatcher get() = composeRule.activity.onBackPressedDispatcher

    private fun currentRoute() = navController.currentDestination?.route

    // The bottom bar's navigation (AppNavHost.MainTabsScreen).
    private fun openTab(route: String) = onUi {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    @Test
    fun `a back swipe drags History down over Home, a cancelled one keeps it, a released one closes it`() {
        setNavHost()
        onUi { navController.navigate(history) }

        onUi { dispatcher.startBackSwipe() }
        // The preview: Home is drawn under History while the finger is held.
        composeRule.onNodeWithTag(home).assertExists()
        composeRule.onNodeWithTag(history).assertExists()
        assertEquals(history, currentRoute())

        onUi { dispatcher.dispatchOnBackCancelled() }
        composeRule.onNodeWithTag(home).assertDoesNotExist()
        assertEquals(history, currentRoute())

        onUi { dispatcher.swipeBack() }
        composeRule.onNodeWithTag(history).assertDoesNotExist()
        assertEquals(home, currentRoute())
    }

    @Test
    fun `a back swipe slides a screen pushed from Settings back to Settings`() {
        setNavHost()
        openTab(settings)
        onUi { navController.navigate(licences) }

        onUi { dispatcher.startBackSwipe() }
        composeRule.onNodeWithTag(settings).assertExists()
        assertEquals(licences, currentRoute())

        onUi { dispatcher.dispatchOnBackCancelled() }
        assertEquals(licences, currentRoute())

        onUi { dispatcher.swipeBack() }
        assertEquals(settings, currentRoute())
        composeRule.onNodeWithTag(licences).assertDoesNotExist()
    }

    @Test
    fun `a back swipe on the Models and Settings tabs shows no preview and leads Home on release`() {
        setNavHost()
        for (tab in listOf(models, settings)) {
            openTab(tab)

            onUi { dispatcher.startBackSwipe() }
            // iOS has no swipe between tabs: nothing is previewed under the finger.
            composeRule.onNodeWithTag(home).assertDoesNotExist()
            assertEquals(tab, currentRoute())

            onUi { dispatcher.onBackPressed() }
            assertEquals(home, currentRoute())
            composeRule.onNodeWithTag(tab).assertDoesNotExist()
        }
    }

    @Test
    fun `a cancelled back swipe on a tab stays on it`() {
        setNavHost()
        openTab(models)

        onUi { dispatcher.swipeBack(cancel = true) }

        assertEquals(models, currentRoute())
    }

    @Test
    fun `on a graph started on Models, a back swipe on Home shows no preview either`() {
        setNavHost(start = models)
        openTab(home)

        onUi { dispatcher.startBackSwipe() }
        composeRule.onNodeWithTag(models).assertDoesNotExist()

        onUi { dispatcher.onBackPressed() }
        assertEquals(models, currentRoute())
    }

    @Test
    fun `a tab that is the graph's start leaves back to Android`() {
        // The Models launch starts the graph on a tab (MainTabsScreen's startDestination).
        setNavHost(start = models)

        composeRule.runOnUiThread { assertFalse(dispatcher.hasEnabledCallbacks()) }
    }
}

package dev.pivisolutions.dictus.navigation

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.pivisolutions.dictus.R
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.service.DictationController
import androidx.compose.material3.MaterialTheme
import dev.pivisolutions.dictus.home.HomeScreen
import dev.pivisolutions.dictus.core.premium.HistoryAvailability
import dev.pivisolutions.dictus.core.premium.HistoryEntryPoint
import dev.pivisolutions.dictus.core.premium.ProFeature
import dev.pivisolutions.dictus.core.releasenotes.WhatsNew
import dev.pivisolutions.dictus.feedback.FeedbackLogScreen
import dev.pivisolutions.dictus.feedback.FeedbackScreen
import dev.pivisolutions.dictus.history.HistoryClearViewModel
import dev.pivisolutions.dictus.history.HistoryRoute
import dev.pivisolutions.dictus.history.HistoryViewModel
import dev.pivisolutions.dictus.models.ModelsScreen
import dev.pivisolutions.dictus.onboarding.OnboardingDownloadNotice
import dev.pivisolutions.dictus.onboarding.OnboardingKeyboardSetupScreen
import dev.pivisolutions.dictus.onboarding.OnboardingLanguageScreen
import dev.pivisolutions.dictus.recording.RecordingScreen
import dev.pivisolutions.dictus.service.ModelInstaller
import dev.pivisolutions.dictus.recording.LastTranscriptionStore
import dev.pivisolutions.dictus.onboarding.OnboardingMicPermissionScreen
import dev.pivisolutions.dictus.onboarding.OnboardingModelDownloadScreen
import dev.pivisolutions.dictus.onboarding.OnboardingStep
import dev.pivisolutions.dictus.onboarding.OnboardingSuccessScreen
import dev.pivisolutions.dictus.onboarding.OnboardingTestRecordingScreen
import dev.pivisolutions.dictus.onboarding.OnboardingViewModel
import dev.pivisolutions.dictus.onboarding.OnboardingWelcomeScreen
import dev.pivisolutions.dictus.permission.KeyboardMicRequest
import dev.pivisolutions.dictus.pro.PaywallRoute
import dev.pivisolutions.dictus.pro.ProHubRoute
import dev.pivisolutions.dictus.pro.ProViewModel
import dev.pivisolutions.dictus.ui.onboarding.OnboardingShell
import dev.pivisolutions.dictus.ui.navigation.DictusBottomNavBar
import dev.pivisolutions.dictus.ui.navigation.bottomNavBarHeight
import dev.pivisolutions.dictus.ui.settings.DebugLogsScreen
import dev.pivisolutions.dictus.ui.settings.LicencesScreen
import dev.pivisolutions.dictus.ui.settings.SettingsScreen
import dev.pivisolutions.dictus.ui.settings.SoundPickerScreen
import dev.pivisolutions.dictus.ui.settings.SoundSettingsScreen
import dev.pivisolutions.dictus.ui.settings.TranscriptionDebugScreen
import dev.pivisolutions.dictus.vocabulary.VocabularyRoute
import dev.pivisolutions.dictus.vocabulary.VocabularySuggestionsRoute
import dev.pivisolutions.dictus.voicenotes.VoiceNoteSettingsScreen
import dev.pivisolutions.dictus.whatsnew.ReleaseNotesScreen
import dev.pivisolutions.dictus.whatsnew.WhatsNewSheet
import dev.pivisolutions.dictus.whatsnew.WhatsNewViewModel
import kotlinx.coroutines.flow.map

/**
 * Root navigation host for the Dictus app.
 *
 * Acts as an onboarding gate: reads `HAS_COMPLETED_ONBOARDING` from DataStore
 * and shows either the onboarding flow (Plan 03) or the main tab layout.
 *
 * WHY tri-state loading (null/false/true): DataStore reads are asynchronous. Using
 * `collectAsState(initial = null)` gives us three states:
 * - null:  DataStore not yet read — show blank/splash to avoid flicker
 * - false: Onboarding not complete — show OnboardingPlaceholder (Plan 03 will replace)
 * - true:  Onboarding complete — show main tabs
 *
 * WHY DataStore here (not ViewModel): AppNavHost is the structural root; the
 * onboarding gate decision must be made before any tab ViewModel is created.
 * Reading DataStore directly in the root composable is the cleanest pattern
 * for a single boolean gate.
 *
 * @param dataStore Application-scoped DataStore for persistent preferences.
 * @param dictationController Service controller for dictation (may be null if not yet bound).
 * @param imeEnabled Whether the Dictus keyboard is enabled in system settings.
 * @param imeSelected Whether the Dictus keyboard is selected as the default input method.
 * @param onOpenKeyboardSettings Callback to open system keyboard settings.
 * @param onOpenAppSettings Callback to open app details settings.
 * @param openSettingsRequested Settings alone, without bottom navigation: the keyboard's ☰ long press (#86).
 * @param onCloseSettings Leaves that Settings screen for the app the user was typing in (#416).
 * @param openModelsRequested Start on the Models tab: the keyboard's mic tap with no model (#247).
 * @param microphoneRequested Ask for the microphone on Home: the keyboard's refused-mic notice (#307).
 * @param openVoiceNoteId Start on the History, on this shared voice note: the keyboard's « Ouvrir dans Dictus » (#428).
 */
@Composable
fun AppNavHost(
    dataStore: DataStore<Preferences>,
    dictationController: DictationController?,
    imeEnabled: Boolean,
    imeSelected: Boolean,
    onOpenKeyboardSettings: () -> Unit,
    onShowKeyboardPicker: () -> Unit,
    onOpenAppSettings: () -> Unit,
    openSettingsRequested: Boolean = false,
    onCloseSettings: () -> Unit = {},
    openModelsRequested: Boolean = false,
    microphoneRequested: Boolean = false,
    openVoiceNoteId: String? = null,
) {
    val hasCompletedOnboarding by dataStore.data
        .map { it[PreferenceKeys.HAS_COMPLETED_ONBOARDING] ?: false }
        .collectAsState(initial = null)

    // What's new's launch record (#442), before the onboarding gate: the activity's view model,
    // the one the tabs read, records a launch that has not completed onboarding as up to date, so
    // a new install's onboarding is never followed by What's new.
    hiltViewModel<WhatsNewViewModel>()

    if (openSettingsRequested) {
        // The IME entry point intentionally has no bottom navigation. This allows Settings and
        // its child screens without exposing Home/Models or mutating onboarding completion.
        MainTabsScreen(
            dataStore = dataStore,
            dictationController = dictationController,
            imeEnabled = imeEnabled,
            imeSelected = imeSelected,
            onOpenKeyboardSettings = onOpenKeyboardSettings,
            onOpenAppSettings = onOpenAppSettings,
            startDestination = AppDestination.Settings.route,
            showMainNavigation = false,
            onCloseSettings = onCloseSettings,
        )
        return
    }

    when (hasCompletedOnboarding) {
        null -> {
            // DataStore not yet read — show blank screen to avoid flash
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            )
        }
        false -> {
            // Onboarding not complete — show the full 7-step onboarding flow
            OnboardingScreen(
                dictationController = dictationController,
                imeEnabled = imeEnabled,
                imeSelected = imeSelected,
                onOpenKeyboardSettings = onOpenKeyboardSettings,
                onShowKeyboardPicker = onShowKeyboardPicker,
            )
        }
        true -> {
            MainTabsScreen(
                dataStore = dataStore,
                dictationController = dictationController,
                imeEnabled = imeEnabled,
                imeSelected = imeSelected,
                onOpenKeyboardSettings = onOpenKeyboardSettings,
                onOpenAppSettings = onOpenAppSettings,
                startDestination = when {
                    openModelsRequested -> AppDestination.Models.route
                    openVoiceNoteId != null -> AppDestination.History.route
                    else -> AppDestination.Home.route
                },
                microphoneRequested = microphoneRequested,
                openVoiceNoteId = openVoiceNoteId,
                // These launches ask for a screen of their own: What's new waits for the next
                // activation, as iOS does for a URL (#442).
                activationOpenedByIntent = openModelsRequested || microphoneRequested || openVoiceNoteId != null,
            )
        }
    }
}

/**
 * Full onboarding flow, one [OnboardingStep] at a time inside the [OnboardingShell] (#196).
 *
 * Hosts an [OnboardingViewModel] via hiltViewModel() and switches between step screens
 * using a simple when(step) expression. Each screen receives the ViewModel's
 * current state and delegates actions back via callbacks. The shell draws the frame
 * around them: back chevron, dashed progress bar, Skip.
 *
 * The completion step's "Commencer" tap calls viewModel.advanceStep(), which writes
 * HAS_COMPLETED_ONBOARDING=true to DataStore. AppNavHost's collectAsState() on that
 * key triggers recomposition and switches to MainTabsScreen automatically.
 *
 * WHY when(step) (not NavHost): The step count is small and the transitions are purely
 * sequential. A simple when keeps the code easy to read and avoids navigation graph
 * complexity for a one-time flow. The shell slides the pages (AnimatedContent).
 *
 * IME state comes from MainActivity, which re-reads Android's system state after settings
 * and picker round trips. The system remains the source of truth across process recreation.
 */
@Composable
private fun OnboardingScreen(
    dictationController: DictationController?,
    imeEnabled: Boolean,
    imeSelected: Boolean,
    onOpenKeyboardSettings: () -> Unit,
    onShowKeyboardPicker: () -> Unit,
) {
    val viewModel: OnboardingViewModel = hiltViewModel()

    val currentStep by viewModel.currentStep.collectAsState()
    val micGranted by viewModel.micPermissionGranted.collectAsState()
    val preparation by viewModel.preparation.collectAsState()
    val languageSetup by viewModel.languageSetup.collectAsState()
    val savedKeyboard by viewModel.savedKeyboard.collectAsState()
    val downloadNotice by viewModel.downloadNotice.collectAsState()
    val notificationRequest by viewModel.notificationRequest.collectAsState()

    // The persisted step is still being read: the bare background, as AppNavHost does above.
    val step = currentStep ?: run {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        )
        return
    }

    OnboardingShell(
        step = step,
        onBack = { viewModel.goBack() },
        onSkip = { viewModel.skipStep() },
    ) { pageStep ->
        // A page's moves only count while it is the step on screen (see advanceFrom).
        val onNext = { viewModel.advanceFrom(pageStep) }
        when (pageStep) {
            OnboardingStep.Welcome -> OnboardingWelcomeScreen(
                onNext = onNext,
            )
            // Read with the step, so it is set whenever the step is.
            OnboardingStep.Language -> languageSetup?.let { setup ->
                OnboardingLanguageScreen(
                    setup = setup,
                    model = viewModel.recommendedModelInfo,
                    onLanguage = { viewModel.setKeyboardLanguage(it) },
                    onLayout = { viewModel.setKeyboardLayout(it) },
                    onContinue = { viewModel.confirmLanguage() },
                )
                if (downloadNotice) {
                    OnboardingDownloadNotice(
                        model = viewModel.recommendedModelInfo,
                        requestNotifications = notificationRequest,
                        onNotificationsRequested = { viewModel.notificationPermissionRequested() },
                        onDismiss = { viewModel.dismissDownloadNotice() },
                    )
                }
            }
            OnboardingStep.Microphone -> OnboardingMicPermissionScreen(
                micGranted = micGranted,
                onPermissionResult = { viewModel.setMicPermissionGranted(it) },
                onNext = onNext,
                onDecline = { viewModel.skipStep() },
            )
            OnboardingStep.KeyboardSetup -> savedKeyboard?.let { keyboard ->
                OnboardingKeyboardSetupScreen(
                    keyboard = keyboard,
                    imeEnabled = imeEnabled,
                    imeSelected = imeSelected,
                    onOpenSettings = onOpenKeyboardSettings,
                    onOpenPicker = onShowKeyboardPicker,
                    onNext = onNext,
                )
            }
            OnboardingStep.ModelPreparation -> OnboardingModelDownloadScreen(
                preparation = preparation,
                engine = dictationController?.engineState?.collectAsState()?.value,
                onStart = { viewModel.startPreparation() },
                onRetryInstall = { viewModel.retryDownload() },
                onLoadEngine = { dictationController?.prewarmEngine() },
                onNext = onNext,
            )
            OnboardingStep.FirstDictation -> OnboardingTestRecordingScreen(
                isDictusKeyboard = imeSelected,
                // Like iOS leaveFirstDictation: the test dictation must not greet the user on Home.
                onNext = {
                    LastTranscriptionStore.instance.clear()
                    onNext()
                },
            )
            OnboardingStep.Completion -> OnboardingSuccessScreen(
                onComplete = onNext,
            )
        }
    }
}

// The bar's show/hide: critically damped, no bounce, settled in about 220 ms. Compose scales
// springs by the system animator scale, so « Remove animations » makes the change instant.
private val BarSlideSpring = spring<IntOffset>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
private val BarFadeSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)

/**
 * Main 3-tab layout with bottom navigation.
 *
 * DictusBottomNavBar is drawn over the NavHost and slides in and out with the tabs.
 * Each tab preserves its scroll state via saveState = true on navigation.
 *
 * WHY popUpTo + saveState: Without this, tapping a tab creates a new back-stack
 * entry every time. popUpTo clears intermediate destinations and saveState restores
 * the tab's previous scroll position when the user returns to it.
 */
@Composable
private fun MainTabsScreen(
    dataStore: DataStore<Preferences>,
    dictationController: DictationController?,
    imeEnabled: Boolean,
    imeSelected: Boolean,
    onOpenKeyboardSettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
    startDestination: String = AppDestination.Home.route,
    showMainNavigation: Boolean = true,
    onCloseSettings: (() -> Unit)? = null,
    microphoneRequested: Boolean = false,
    activationOpenedByIntent: Boolean = false,
    openVoiceNoteId: String? = null,
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: AppDestination.Home.route
    val voiceNoteRequest = rememberSaveable(saver = VoiceNoteLaunchRequest.Saver) { VoiceNoteLaunchRequest(openVoiceNoteId) }
    // Outside the NavHost, the owner is the activity rather than a back stack entry.
    val activityViewModelOwner = checkNotNull(LocalViewModelStoreOwner.current)
    // One Pro state for Home's card, Settings' row and the hub (#207).
    val proViewModel: ProViewModel = hiltViewModel(activityViewModelOwner)
    val proState by proViewModel.state.collectAsState()
    // Settings' « Effacer l'historique » row (#202).
    val historyClearViewModel: HistoryClearViewModel = hiltViewModel(activityViewModelOwner)
    val historyCount by historyClearViewModel.count.collectAsState()
    val hasSomethingToClear by historyClearViewModel.hasSomethingToDelete.collectAsState()
    // A clear refused because the voice note queue could not be written (#544): History's own error.
    val historyClearFailure by historyClearViewModel.failure.collectAsState()
    val historyClearContext = LocalContext.current
    LaunchedEffect(historyClearFailure) {
        if (historyClearFailure != null) {
            Toast.makeText(historyClearContext, historyClearContext.getString(R.string.history_error), Toast.LENGTH_SHORT).show()
            historyClearViewModel.consumeFailure()
        }
    }
    // What's new after an update, and the notes of Settings' « Nouveautés » row (#442). Both need
    // the debug switch: off, the view model reads and writes nothing.
    val whatsNewViewModel: WhatsNewViewModel = hiltViewModel(activityViewModelOwner)
    val whatsNewVisible by whatsNewViewModel.visible.collectAsState()
    val whatsNewSheet by whatsNewViewModel.sheet.collectAsState()
    val language = LocalConfiguration.current.locales[0].language
    val releaseNotes = remember(whatsNewVisible, language) {
        if (whatsNewVisible) whatsNewViewModel.notes(language) else null
    }

    ActiveDictationRedirect(
        dictationController = dictationController,
        onRecordingScreen = currentRoute == AppDestination.Recording.route,
    ) {
        navController.navigate(AppDestination.Recording.route) { launchSingleTop = true }
    }

    // Only the tabs show the bottom nav bar; the Recording screen gets full-screen immersion.
    val showBottomBar = showMainNavigation &&
        currentRoute != AppDestination.Recording.route &&
        currentRoute != AppDestination.History.route &&
        currentRoute != AppDestination.ProHub.route &&
        currentRoute != AppDestination.Paywall.route &&
        currentRoute != AppDestination.Licences.route &&
        currentRoute != AppDestination.WhatsNew.route &&
        currentRoute != AppDestination.DebugLogs.route &&
        currentRoute != AppDestination.Feedback.route &&
        currentRoute != AppDestination.FeedbackLog.route &&
        currentRoute != AppDestination.TranscriptionDebug.route &&
        currentRoute != AppDestination.SoundSettings.route &&
        currentRoute != AppDestination.Vocabulary.route &&
        currentRoute != AppDestination.VocabularySuggestions.route &&
        currentRoute != AppDestination.VoiceNoteSettings.route &&
        !currentRoute.startsWith("sound_picker")

    // What's new may take the screen over a tab only: no dictation, no pushed screen (#442).
    val whatsNewDisplayIsFree = showMainNavigation && currentRoute in WHATS_NEW_ROUTES
    WhatsNewActivation(
        viewModel = whatsNewViewModel,
        displayIsFree = whatsNewDisplayIsFree,
        openedByIntent = activationOpenedByIntent,
        language = language,
    )

    // The tab screens end above the bar, which is drawn over them.
    val barHeight = bottomNavBarHeight()

    // WHY the bar is not the Scaffold's bottomBar (#444): that slot sets the content's bottom
    // padding, so the NavHost changed height in the middle of every transition that showed or
    // hid the bar, and both screens jumped by its height. Drawn over the NavHost, the bar slides
    // away while the NavHost keeps one size.
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        // innerPadding holds the window insets only, which the bar's height already includes.
        val tabBottomPadding = if (showMainNavigation) {
            (barHeight - innerPadding.calculateBottomPadding()).coerceAtLeast(0.dp)
        } else {
            0.dp
        }
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            // Chosen per pair of routes (tab, pushed screen, sheet): see ScreenMotion.
            enterTransition = { screenEnter() },
            exitTransition = { screenExit() },
            popEnterTransition = { screenPopEnter() },
            popExitTransition = { screenPopExit() },
        ) {
            composable(AppDestination.Home.route) {
                TabBackHandler(navController, AppDestination.Home.route)
                val context = LocalContext.current
                val modelInstaller = remember(context) { ModelInstaller(context.applicationContext) }
                if (microphoneRequested) KeyboardMicRequest(onOpenAppSettings)
                // A microphone declined in the onboarding, or revoked since, is asked for when the
                // user starts a dictation (#220). After a refusal the toast says where to allow it.
                val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                    if (granted) {
                        navController.navigate(AppDestination.Recording.route)
                    } else {
                        Toast.makeText(context, R.string.home_mic_refused, Toast.LENGTH_LONG).show()
                    }
                }
                Box(Modifier.padding(bottom = tabBottomPadding)) {
                    HomeScreen(
                        dataStore = dataStore,
                        onNewDictation = {
                            val micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                                PackageManager.PERMISSION_GRANTED
                            if (micGranted) {
                                navController.navigate(AppDestination.Recording.route)
                            } else {
                                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        onOpenHistory = {
                            navController.navigate(AppDestination.History.route) { launchSingleTop = true }
                        },
                        installState = modelInstaller::state,
                        historyEnabled = proState.historyEntryPoint == HistoryEntryPoint.OPEN,
                        proCard = proState.homeCard,
                        onOpenProHub = { navController.navigate(AppDestination.ProHub.route) { launchSingleTop = true } },
                    )
                }
            }
            // History is a Pro feature (#202). Its route is reached from Home's hint, drawn only
            // for a user entitled to it, and from the Pro hub's card, reachable only with Pro
            // (#207). The route is always registered: a graph rebuilt on an entitlement change
            // would reset the back stack under the user.
            composable(AppDestination.History.route) {
                // Opened from the hub, the screen carries the History switch at its top (iOS
                // `HistoryView(isPushed: true)`); from Home it does not.
                val fromHub = navController.previousBackStackEntry?.destination?.route == AppDestination.ProHub.route
                val historyViewModel: HistoryViewModel = hiltViewModel()
                // The keyboard's « Ouvrir dans Dictus »: its note's card, in this entry only, once.
                DeliverVoiceNoteRequest(voiceNoteRequest, historyViewModel::openVoiceNote)
                HistoryRoute(
                    // Opened from the keyboard, the History is the graph's start: back then leads Home.
                    onBack = {
                        if (!navController.popBackStack()) {
                            navController.navigate(AppDestination.Home.route) {
                                popUpTo(AppDestination.History.route) { inclusive = true }
                            }
                        }
                    },
                    historySwitch = if (fromHub) proState.switches[ProFeature.HISTORY] ?: true else null,
                    onHistorySwitchChange = { proViewModel.setSwitch(ProFeature.HISTORY, it) },
                    viewModel = historyViewModel,
                )
            }
            composable(AppDestination.ProHub.route) {
                ProHubRoute(
                    onClose = { navController.popBackStack() },
                    onOpenFeature = { feature ->
                        when (feature) {
                            ProFeature.HISTORY ->
                                navController.navigate(AppDestination.History.route) { launchSingleTop = true }
                            ProFeature.VOCABULARY ->
                                navController.navigate(AppDestination.Vocabulary.route) { launchSingleTop = true }
                            ProFeature.VOICE_NOTES ->
                                navController.navigate(AppDestination.VoiceNoteSettings.route) { launchSingleTop = true }
                            // Not listed by the hub until it ships (`ProHub.listedFeatures`).
                            ProFeature.SMART_MODE -> Unit
                        }
                    },
                    viewModel = proViewModel,
                )
            }
            // Reached only while the flavor's channel sells (#5): playstore with its debug
            // switch on. Elsewhere no row leads here.
            composable(AppDestination.Paywall.route) {
                PaywallRoute(onClose = { navController.popBackStack() }, viewModel = hiltViewModel())
            }
            composable(AppDestination.Models.route) {
                TabBackHandler(navController, AppDestination.Models.route)
                Box(Modifier.padding(bottom = tabBottomPadding)) {
                    ModelsScreen(dictationController = dictationController)
                }
            }
            composable(AppDestination.Settings.route) {
                TabBackHandler(navController, AppDestination.Settings.route)
                // The debug log has no observer: read it again each time Settings is shown, the app
                // back in front included, as iOS refreshes `hasSomethingToClear` (#906).
                LifecycleResumeEffect(Unit) {
                    historyClearViewModel.refresh()
                    onPauseOrDispose {}
                }
                Box(Modifier.padding(bottom = tabBottomPadding)) {
                    SettingsScreen(
                        onNavigateToLicences = {
                            navController.navigate(AppDestination.Licences.route)
                        },
                        onNavigateToDebugLogs = {
                            navController.navigate(AppDestination.DebugLogs.route)
                        },
                        onNavigateToSoundSettings = {
                            navController.navigate(AppDestination.SoundSettings.route)
                        },
                        onNavigateToTranscriptionDebug = {
                            navController.navigate(AppDestination.TranscriptionDebug.route)
                        },
                        onNavigateToFeedback = {
                            navController.navigate(AppDestination.Feedback.route)
                        },
                        whatsNewRowVisible = releaseNotes != null,
                        onNavigateToWhatsNew = {
                            navController.navigate(AppDestination.WhatsNew.route) { launchSingleTop = true }
                        },
                        onClose = onCloseSettings,
                        clearHistoryVisible = HistoryAvailability.clearRowIsVisible(
                            isEntitled = proState.isAvailable(ProFeature.HISTORY),
                            hasSavedRecords = hasSomethingToClear,
                        ),
                        clearHistoryEnabled = hasSomethingToClear,
                        historyCount = historyCount,
                        onClearHistory = historyClearViewModel::clear,
                        proRowVisible = proState.settingsRowVisible,
                        isPro = proState.isPro,
                        onNavigateToProHub = {
                            // iOS opens the paywall for a user without Pro, the hub for Pro.
                            val route = if (proState.settingsRowOpensPaywall) {
                                AppDestination.Paywall.route
                            } else {
                                AppDestination.ProHub.route
                            }
                            navController.navigate(route) { launchSingleTop = true }
                        },
                    )
                }
            }
            // One FeedbackViewModel for the activity: the form and its log preview share the
            // snapshot, and what the user typed survives leaving the form (#373).
            composable(AppDestination.Feedback.route) {
                FeedbackScreen(
                    viewModel = hiltViewModel(activityViewModelOwner),
                    onBack = { navController.popBackStack() },
                    onSeeLog = { navController.navigate(AppDestination.FeedbackLog.route) },
                )
            }
            composable(AppDestination.FeedbackLog.route) {
                FeedbackLogScreen(
                    viewModel = hiltViewModel(activityViewModelOwner),
                    onBack = { navController.popBackStack() },
                )
            }
            composable(AppDestination.Licences.route) {
                LicencesScreen(
                    onBack = { navController.popBackStack() },
                )
            }
            composable(AppDestination.WhatsNew.route) {
                val notes = releaseNotes
                if (notes != null) {
                    ReleaseNotesScreen(notes = notes, onBack = { navController.popBackStack() })
                } else {
                    // The debug switch went off under the screen: nothing left to show.
                    LaunchedEffect(Unit) { navController.popBackStack() }
                }
            }
            composable(AppDestination.DebugLogs.route) {
                DebugLogsScreen(
                    onBack = { navController.popBackStack() },
                )
            }
            composable(AppDestination.TranscriptionDebug.route) {
                TranscriptionDebugScreen(
                    onBack = { navController.popBackStack() },
                )
            }
            composable(AppDestination.SoundSettings.route) {
                SoundSettingsScreen(
                    onBack = { navController.popBackStack() },
                    onNavigateToSoundPicker = { soundType ->
                        navController.navigate(AppDestination.SoundPicker.createRoute(soundType))
                    },
                )
            }
            composable(AppDestination.SoundPicker.route) { backStackEntry ->
                val soundType = backStackEntry.arguments?.getString("soundType") ?: "start"
                SoundPickerScreen(
                    soundType = soundType,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(AppDestination.Vocabulary.route) {
                VocabularyRoute(
                    onBack = { navController.popBackStack() },
                    onAnalyze = {
                        navController.navigate(AppDestination.VocabularySuggestions.route) { launchSingleTop = true }
                    },
                )
            }
            composable(AppDestination.VocabularySuggestions.route) {
                VocabularySuggestionsRoute(onBack = { navController.popBackStack() })
            }
            composable(AppDestination.VoiceNoteSettings.route) {
                VoiceNoteSettingsScreen(
                    switchOn = proState.switches[ProFeature.VOICE_NOTES] ?: true,
                    onSwitch = { proViewModel.setSwitch(ProFeature.VOICE_NOTES, it) },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(AppDestination.Recording.route) {
                RecordingScreen(
                    dictationController = dictationController,
                    dataStore = dataStore,
                    onBack = { navController.popBackStack() },
                )
            }
        }
        // After the NavHost, so drawn over it, at the bottom of the full-size content.
        AnimatedVisibility(
            visible = showBottomBar,
            modifier = Modifier
                .fillMaxSize()
                .wrapContentHeight(Alignment.Bottom),
            enter = slideInVertically(BarSlideSpring) { it } + fadeIn(BarFadeSpring),
            exit = slideOutVertically(BarSlideSpring) { it } + fadeOut(BarFadeSpring),
        ) {
            DictusBottomNavBar(
                currentRoute = currentRoute,
                onNavigate = { destination ->
                    navController.navigate(destination.route) {
                        // The graph's start, not Home: the Models launch starts elsewhere.
                        popUpTo(navController.graph.findStartDestination().id) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
            )
        }
        // Over the tabs only: a dictation redirected to Recording keeps the sheet for later.
        whatsNewSheet?.takeIf { whatsNewDisplayIsFree }?.let { notes ->
            WhatsNewSheet(
                notes = notes,
                onShown = whatsNewViewModel::sheetShown,
                onFinish = whatsNewViewModel::sheetFinished,
            )
        }
    }
}

/** The routes What's new may come up over: the three tabs. */
private val WHATS_NEW_ROUTES = setOf(
    AppDestination.Home.route,
    AppDestination.Models.route,
    AppDestination.Settings.route,
)

/**
 * Asks for What's new each time the app comes to the front (iOS `presentWhatsNewIfDue` on
 * activation, #442), and forgets the launch's intent once the app leaves the screen.
 *
 * WHY ON EVERY RESUME: an existing user's first launch of an update is often a dictation from the
 * keyboard, which What's new must not interrupt. It then waits for the next time the app comes to
 * the front on its own.
 */
@Composable
private fun WhatsNewActivation(
    viewModel: WhatsNewViewModel,
    displayIsFree: Boolean,
    openedByIntent: Boolean,
    language: String,
) {
    // A launch by intent defers What's new until the app has been in the background once.
    var deferredByIntent by rememberSaveable { mutableStateOf(openedByIntent) }
    val currentDisplayIsFree by rememberUpdatedState(displayIsFree)
    val currentLanguage by rememberUpdatedState(language)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.presentIfDue(
                    mayAppear = WhatsNew.mayAppear(currentDisplayIsFree, deferredByIntent),
                    language = currentLanguage,
                )
                Lifecycle.Event.ON_STOP -> deferredByIntent = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

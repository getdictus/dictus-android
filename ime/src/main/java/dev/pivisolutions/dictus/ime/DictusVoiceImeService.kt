package dev.pivisolutions.dictus.ime

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import dagger.hilt.android.EntryPointAccessors
import dev.pivisolutions.dictus.core.logging.DictationTrace
import dev.pivisolutions.dictus.core.logging.LogCategory
import dev.pivisolutions.dictus.core.logging.PrivacySafeLog
import dev.pivisolutions.dictus.core.navigation.AppLaunchContract
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.service.DictationController
import dev.pivisolutions.dictus.core.service.TranscriptionOutcome
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.core.theme.ThemeMode
import dev.pivisolutions.dictus.ime.di.DictusImeEntryPoint
import dev.pivisolutions.dictus.ime.haptics.HapticHelper
import dev.pivisolutions.dictus.ime.haptics.InsertHaptic
import dev.pivisolutions.dictus.ime.input.EditorEligibilityPolicy
import dev.pivisolutions.dictus.ime.ui.BoundedKeyboardWidth
import dev.pivisolutions.dictus.ime.ui.LocalKeyboardSizing
import dev.pivisolutions.dictus.ime.ui.LocalLightKeyboardIosColors
import dev.pivisolutions.dictus.ime.ui.VoiceImeOverlay
import dev.pivisolutions.dictus.ime.ui.rememberKeyboardSizing
import dev.pivisolutions.dictus.ime.voice.VoiceImeHost
import dev.pivisolutions.dictus.ime.voice.VoiceImeSessionController
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import timber.log.Timber
import kotlin.coroutines.resume

/**
 * Dedicated voice-only InputMethodService ("Dictus Voice", #572) so third-party keyboards
 * (FlorisBoard, HeliBoard, AOSP) can invoke Dictus directly from their microphone key without
 * modifying [DictusImeService] or its single-entry picker setup (#195).
 *
 * Binds to DictationService via the same [DictationController] contract as [DictusImeService],
 * renders only the dictation overlay (no letter keys), and automatically returns to the caller
 * keyboard after committing text or cancelling.
 */
class DictusVoiceImeService : LifecycleInputMethodService() {

    companion object {
        private const val DICTATION_SERVICE_CLASS =
            "dev.pivisolutions.dictus.service.DictationService"
    }

    private val entryPoint: DictusImeEntryPoint by lazy {
        EntryPointAccessors.fromApplication(
            applicationContext,
            DictusImeEntryPoint::class.java,
        )
    }

    private val bindingScope = MainScope()
    private var bindRequested = false
    private var isWindowVisible = false
    private var windowVisibleJob: Job? = null
    private var stateCollectionJob: Job? = null
    private var engineCollectionJob: Job? = null
    private var recordingInterruptionJob: Job? = null
    private var silenceStopJob: Job? = null

    private val insertHaptic = InsertHaptic {
        window?.window?.decorView?.let(HapticHelper::performInsertHaptic)
    }

    private val sessionController: VoiceImeSessionController by lazy {
        VoiceImeSessionController(
            host = object : VoiceImeHost {
                override fun isMicPermissionGranted(): Boolean =
                    checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED

                override fun commitText(text: String): Boolean {
                    val committed = currentInputConnection?.commitText(text, 1) == true
                    Timber.tag(LogCategory.INSERT.name).i(
                        PrivacySafeLog.dictationInserted(
                            text,
                            committed,
                            DictationTrace.lastId(),
                            DictationTrace.elapsedMs(),
                        ),
                    )
                    return committed
                }

                override fun onTextCommitted(committed: Boolean) {
                    insertHaptic.onInserted(committed)
                }

                override fun switchToPreviousInputMethod(): Boolean {
                    val switched = this@DictusVoiceImeService.switchToPreviousInputMethod()
                    Timber.d("Voice IME switchToPreviousInputMethod=%b", switched)
                    return switched
                }

                override fun requestHideSelf() {
                    Timber.d("Voice IME fallback requestHideSelf(0)")
                    this@DictusVoiceImeService.requestHideSelf(0)
                }
            },
            scope = bindingScope,
            onDictationTraceBegin = { DictationTrace.begin(source = "voice_ime") },
            onDictationTraceEnd = { DictationTrace.end() },
            onOutcomeLogged = { outcome ->
                when (outcome) {
                    TranscriptionOutcome.NoWordsDetected ->
                        Timber.i("No words detected notice shown: surface=voice_ime")
                    TranscriptionOutcome.Failed ->
                        Timber.w("Transcription failed, nothing inserted: surface=voice_ime")
                    is TranscriptionOutcome.Transcribed -> Unit
                }
            },
        )
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            try {
                val getServiceMethod = binder?.javaClass?.getMethod("getService")
                val service = getServiceMethod?.invoke(binder)
                if (service is DictationController) {
                    Timber.d("Voice IME bound to DictationService")
                    sessionController.onControllerBound(service)

                    stateCollectionJob?.cancel()
                    stateCollectionJob = bindingScope.launch {
                        service.state.collect { state ->
                            sessionController.onServiceStateChanged(state)
                        }
                    }
                    engineCollectionJob?.cancel()
                    engineCollectionJob = bindingScope.launch {
                        service.engineState.collect { state ->
                            sessionController.onEngineStateChanged(state)
                        }
                    }
                    recordingInterruptionJob?.cancel()
                    recordingInterruptionJob = bindingScope.launch {
                        service.recordingInterruptions.collect { source ->
                            sessionController.onRecordingInterruption(source)
                        }
                    }
                    silenceStopJob?.cancel()
                    silenceStopJob = bindingScope.launch {
                        service.silenceStops.collect { source ->
                            sessionController.onSilenceStop(source)
                        }
                    }
                } else {
                    Timber.w("DictationService binder does not implement DictationController")
                }
            } catch (e: Exception) {
                Timber.e(e, "Voice IME failed to bind to DictationService")
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            cancelServiceCollectors()
            sessionController.onControllerUnbound()
            Timber.d("Voice IME unbound from DictationService")
        }
    }

    override fun onCreate() {
        super.onCreate()
        Timber.d("DictusVoiceImeService created")
        bindDictationService()
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        sessionController.onStartInput(restarting = restarting)
        updateEditorPolicy(attribute)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && isInputViewShown && (event == null || event.repeatCount == 0)) {
            sessionController.onBackToKeyboard()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        updateEditorPolicy(info)
        Timber.d(
            "Voice IME shown: package=%s, restarting=%b, windowVisible=%b",
            info?.packageName ?: "unknown",
            restarting,
            isWindowVisible,
        )
        sessionController.onStartInputView(restarting = restarting, windowVisible = isWindowVisible)
    }

    override fun onWindowShown() {
        super.onWindowShown()
        // Wait for the IME window's first frames to commit to WindowManager so ActivityManager
        // marks our UID as UID_VISIBLE before DictationService starts its microphone FGS (API 34+).
        windowVisibleJob?.cancel()
        val decorView = window?.window?.decorView
        if (decorView != null) {
            windowVisibleJob = bindingScope.launch {
                awaitWindowVisible(decorView)
                isWindowVisible = true
                sessionController.onWindowShown()
            }
        } else {
            isWindowVisible = true
            sessionController.onWindowShown()
        }
    }

    override fun onWindowHidden() {
        windowVisibleJob?.cancel()
        windowVisibleJob = null
        isWindowVisible = false
        sessionController.onWindowHidden()
        super.onWindowHidden()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        Timber.d("Voice IME hidden: finishingInput=%b", finishingInput)
        windowVisibleJob?.cancel()
        windowVisibleJob = null
        isWindowVisible = false
        sessionController.onFinishInputView()
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        sessionController.onFinishInput()
        super.onFinishInput()
    }

    override fun onDestroy() {
        windowVisibleJob?.cancel()
        windowVisibleJob = null
        isWindowVisible = false
        sessionController.onDestroy()
        cancelServiceCollectors()
        if (bindRequested) {
            bindRequested = false
            try {
                unbindService(serviceConnection)
            } catch (error: IllegalArgumentException) {
                Timber.w(error, "Voice IME unbindService skipped")
            }
        }
        bindingScope.cancel()
        super.onDestroy()
    }

    @Composable
    override fun KeyboardContent() {
        val uiState by sessionController.uiState.collectAsState()
        val themeFlow = remember {
            entryPoint.dataStore().data.map { it[PreferenceKeys.THEME] ?: "dark" }
        }
        val themeKey by themeFlow.collectAsState(initial = "dark")
        val themeMode = when (themeKey) {
            "light" -> ThemeMode.LIGHT
            "auto" -> ThemeMode.AUTO
            else -> ThemeMode.DARK
        }

        val sizing = rememberKeyboardSizing(numberRow = false)
        val density = LocalDensity.current
        val labelDensity = remember(density, sizing.labelFontScale) {
            Density(density.density, sizing.labelFontScale)
        }

        CompositionLocalProvider(
            LocalKeyboardSizing provides sizing,
            LocalDensity provides labelDensity,
            LocalLightKeyboardIosColors provides false,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                BoundedKeyboardWidth(sizing.maxWidthDp, themeMode, iosLightKeyboard = false) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        DictusTheme(themeMode = themeMode, iosLightKeyboard = false) {
                            VoiceImeOverlay(
                                uiState = uiState,
                                onCancel = sessionController::onCancel,
                                onConfirm = sessionController::onConfirm,
                                onBackToKeyboard = sessionController::onBackToKeyboard,
                                onRetry = sessionController::onRetry,
                                onOpenDictusForMic = {
                                    openDictus(AppLaunchContract.ACTION_REQUEST_MICROPHONE)
                                    sessionController.onBackToKeyboard()
                                },
                                onOpenDictusForModels = {
                                    openDictus(AppLaunchContract.ACTION_OPEN_MODELS)
                                    sessionController.onBackToKeyboard()
                                },
                            )
                        }
                    }
                }
                DictusTheme(themeMode = themeMode, iosLightKeyboard = false) {
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.background)
                            .windowInsetsBottomHeight(WindowInsets.navigationBars.union(WindowInsets.captionBar)),
                    )
                }
            }
        }
    }

    private fun updateEditorPolicy(info: EditorInfo?) {
        val policy = EditorEligibilityPolicy.resolve(info?.inputType ?: 0, info?.imeOptions ?: 0)
        sessionController.onEditorPolicyUpdated(
            editorEligible = policy.suggestionEligible,
            personalizedLearningAllowed = policy.personalizedLearningAllowed,
        )
    }

    private fun bindDictationService() {
        val intent = Intent().apply {
            component = ComponentName(packageName, DICTATION_SERVICE_CLASS)
        }
        bindRequested = bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
        if (!bindRequested) {
            Timber.w("Voice IME bindService returned false")
        }
    }

    private fun cancelServiceCollectors() {
        stateCollectionJob?.cancel()
        stateCollectionJob = null
        engineCollectionJob?.cancel()
        engineCollectionJob = null
        recordingInterruptionJob?.cancel()
        recordingInterruptionJob = null
        silenceStopJob?.cancel()
        silenceStopJob = null
    }

    private suspend fun awaitWindowVisible(view: View) {
        repeat(2) {
            suspendCancellableCoroutine { cont ->
                val runnable = Runnable {
                    if (cont.isActive) cont.resume(Unit)
                }
                cont.invokeOnCancellation { view.removeCallbacks(runnable) }
                view.postOnAnimation(runnable)
            }
        }
    }

    private fun openDictus(action: String) {
        val intent = Intent(action).apply {
            component = ComponentName(packageName, AppLaunchContract.MAIN_ACTIVITY_CLASS)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        try {
            startActivity(intent)
            Timber.i("Opened Dictus from Voice IME: action=%s", action)
        } catch (error: RuntimeException) {
            Timber.e(error, "Unable to open Dictus from Voice IME: action=%s", action)
        }
    }
}

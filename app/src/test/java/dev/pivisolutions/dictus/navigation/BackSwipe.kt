package dev.pivisolutions.dictus.navigation

import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedDispatcher

/** Starts a back swipe from the left edge and holds the finger at [progress], as Android 13+ reports it. */
internal fun OnBackPressedDispatcher.startBackSwipe(progress: Float = 0.5f) {
    dispatchOnBackStarted(BackEventCompat(0f, 1000f, 0f, BackEventCompat.EDGE_LEFT))
    dispatchOnBackProgressed(BackEventCompat(500f * progress, 1000f, progress, BackEventCompat.EDGE_LEFT))
}

/** A whole back swipe: started, held half-way, then released ([cancel] false) or cancelled. */
internal fun OnBackPressedDispatcher.swipeBack(cancel: Boolean = false) {
    startBackSwipe()
    if (cancel) dispatchOnBackCancelled() else onBackPressed()
}

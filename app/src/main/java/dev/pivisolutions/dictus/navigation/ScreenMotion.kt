package dev.pivisolutions.dictus.navigation

/**
 * How the NavHost moves between two screens, chosen from the kind of route at each end.
 *
 * WHY a rule over the pair (not one transition per screen): what the user sees depends on both
 * screens. A screen declaring its own slide still sat over a neighbour running the NavHost's
 * 700 ms default fade, which is how two half-transparent screens ended up on top of each other.
 */
internal enum class ScreenMotion {
    /** Tab to tab: the old screen fades out, then the new one fades in. Never both at once. */
    FADE_THROUGH,

    /** A sheet rises over a screen that stays still, and goes down again to uncover it. */
    SHEET,

    /** A pushed screen slides in from the right over the one it covers, as on iOS. */
    PUSH,
}

private val TAB_ROUTES = setOf(
    AppDestination.Home.route,
    AppDestination.Models.route,
    AppDestination.Settings.route,
)

private val SHEET_ROUTES = setOf(
    AppDestination.History.route,
    AppDestination.ProHub.route,
    AppDestination.Paywall.route,
)

/**
 * The motion from [fromRoute] (the screen leaving) to [toRoute] (the screen shown next).
 * [popping] is true when [fromRoute] is being removed from the back stack.
 */
internal fun screenMotion(fromRoute: String?, toRoute: String?, popping: Boolean): ScreenMotion = when {
    // Tab switches pop the back stack to its start, so they reach the pop transitions too.
    fromRoute in TAB_ROUTES && toRoute in TAB_ROUTES -> ScreenMotion.FADE_THROUGH
    // Only the sheet moves: up when it opens, down when it closes.
    (if (popping) fromRoute else toRoute) in SHEET_ROUTES -> ScreenMotion.SHEET
    else -> ScreenMotion.PUSH
}

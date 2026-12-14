package dev.pivisolutions.dictus.core.ui

/**
 * Bounded width on tablets and open foldables (#365): no tablet layout, the phone layout kept to a
 * readable width in the middle of the screen. The app and the keyboard read their values here.
 *
 * A screen is large from a smallest width of 600 dp: Android's `sw600dp` tablet qualifier, and
 * Material 3's boundary between the compact and the medium window. Every phone stays under it in
 * both orientations (the smallest width ignores rotation: a 411x914 dp phone is 411 dp turned too),
 * so phones keep exactly the layout they had. The #339 audit profiles: the open foldable
 * (673x841 dp), the 8" tablet (800x1280 dp) and the 11" tablet (1280x800 dp) are large.
 *
 * iOS develop has no value to copy: the app is iPhone-only (`TARGETED_DEVICE_FAMILY = 1`,
 * Dictus.xcodeproj/project.pbxproj:2045), so iPadOS shows it in an iPhone-sized compatibility
 * window, and its keyboard spans the iPad's width (docs/agents/screens/ipad/README.md, items 1
 * and 2). The values below are ours.
 */
object LargeScreen {
    /** The smallest width, in dp, from which a screen is large. */
    const val MIN_SMALLEST_WIDTH_DP = 600

    /** The app's content at most this wide on a large screen, centred. */
    const val APP_MAX_WIDTH_DP = 600

    /** The keyboard's toolbar and keys at most this wide on a large screen, centred under the app. */
    const val KEYBOARD_MAX_WIDTH_DP = 600

    /**
     * A keyboard row at most this tall on a large screen: the row a 400 dp phone gets
     * (13.5 % of its width, KeyboardSizing), instead of the 64 dp the tablets reached.
     */
    const val KEYBOARD_MAX_ROW_HEIGHT_DP = 54f

    /** Whether a screen whose smallest width is [smallestScreenWidthDp] is large. */
    fun isLarge(smallestScreenWidthDp: Int): Boolean = smallestScreenWidthDp >= MIN_SMALLEST_WIDTH_DP

    /** The app's maximum width in dp, or null on a phone, where it takes the whole width. */
    fun appMaxWidthDp(smallestScreenWidthDp: Int): Int? =
        if (isLarge(smallestScreenWidthDp)) APP_MAX_WIDTH_DP else null

    /** The keyboard's maximum width in dp, or null on a phone, where it takes the whole width. */
    fun keyboardMaxWidthDp(smallestScreenWidthDp: Int): Int? =
        if (isLarge(smallestScreenWidthDp)) KEYBOARD_MAX_WIDTH_DP else null
}

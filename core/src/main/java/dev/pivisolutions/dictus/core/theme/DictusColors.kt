package dev.pivisolutions.dictus.core.theme

import androidx.compose.ui.graphics.Color

/**
 * Brand color tokens for the Dictus design system.
 *
 * These values are ported directly from the iOS Dictus app to ensure
 * visual consistency across platforms. Each color maps to a specific
 * role in the UI (background, accent, recording state, etc.).
 */
object DictusColors {
    // --- Core brand colors ---
    val Background = Color(0xFF0A1628)
    val Accent = Color(0xFF3D7EFF)
    val AccentHighlight = Color(0xFF6BA3FF)
    val AccentDark = Color(0xFF2563EB)
    val Surface = Color(0xFF161C2C)

    // --- Semantic state colors ---
    val Recording = Color(0xFFEF4444)
    val Destructive = Color(0xFFEF4444) // Semantic alias for Recording
    val Success = Color(0xFF22C55E)
    val SuccessDark = Color(0xFF16A34A)
    val SuccessSubtle = Color(0x3322C55E) // #22C55E at 20% opacity

    // --- Text colors ---
    val TextPrimary = Color(0xFFFAFAF9)
    val TextSecondary = Color(0xFF6B6B70)
    val OnBackground = Color.White
    val OnSurface = Color(0xFFE0E0E0)

    // --- Border / overlay colors ---
    val BorderSubtle = Color(0xFF2A2A2E)
    val GlassBorder = Color(0x26FFFFFF)    // White at ~15% opacity
    val InactiveDot = Color(0x4DFFFFFF)    // White at ~30% opacity

    // --- Component colors ---
    val IconBackground = Color(0xFF1E2A4A)
    val KeyBackground = Color(0xFF1E2538)
    val KeyText = Color.White
    val KeySpecialBackground = Color(0xFF2A3347)

    // --- Light palette (matches iOS DictusColors.swift light mode tokens) ---
    val LightBackground = Color(0xFFF2F2F7)       // iOS system background light
    val LightSurface = Color(0xFFFFFFFF)           // iOS secondary background light
    val LightOnBackground = Color(0xFF0A1628)      // Dark text on light background
    val LightOnSurface = Color(0xFF1C1C1E)         // Dark text on light surface
    val LightTextSecondary = Color(0xFF8E8E93)     // iOS secondary label light
    val LightBorderSubtle = Color(0xFFD1D1D6)      // iOS separator light
    val LightKeyBackground = Color(0xFFE8E8ED)     // Light key background
    val LightKeySpecialBackground = Color(0xFFD4D4DA) // Light special key background

    // --- Light keyboard of iOS (#498), behind DEBUG_LIGHT_KEYBOARD_IOS_COLORS ---
    // iOS DictusKeyboard/Vendored/Models/Theme.swift, light colours: white keys on a grey board,
    // the special keys darker than the board, 1.49:1 between a key and the board.
    val IosLightKeyboardBackground = Color(0xFFD1D4D9) // Theme.swift background, r 209 g 212 b 217
    val IosLightKeyBackground = Color.White // Theme.swift regularKey
    val IosLightKeySpecialBackground = Color(0xFFABB1BA) // Theme.swift specialKeyColor, r 171 g 177 b 186

    // The return key of a field that acts (send, go, search, done): Apple's systemBlue, as the
    // iOS key uses it rather than the Dictus accent (iOS #1023, KeyView.returnActionColor).
    val ReturnActionBlue = Color(0xFF0A84FF) // systemBlue, dark appearance
    val LightReturnActionBlue = Color(0xFF007AFF) // systemBlue, light appearance
}

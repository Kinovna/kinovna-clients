package cz.kinovna.core.ui

/**
 * Brand colors (dark "cinema" style like the web). ARGB so `:core` does not depend on Compose;
 * the apps build their own theme from them (Material 3 / Compose for TV).
 */
object Brand {
    const val BACKGROUND = 0xFF0B0B0FL
    const val SURFACE = 0xFF15151BL
    const val SURFACE_HIGH = 0xFF1E1E26L
    const val OUTLINE = 0xFF2C2C36L
    const val ACCENT = 0xFFF5B731L
    const val ON_ACCENT = 0xFF1A1300L
    const val TEXT = 0xFFF3F1EBL
    const val TEXT_MUTED = 0xFF9C9AA6L
    const val ERROR = 0xFFFF6B6BL
    const val SUCCESS = 0xFF4ADE80L
}

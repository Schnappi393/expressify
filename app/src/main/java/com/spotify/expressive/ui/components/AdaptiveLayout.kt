package com.spotify.expressive.ui.components

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Breite-Klassen für adaptive Layouts auf Smartphones, Foldables und Tablets
 * (analog zu Material 3 Window Size Classes, ohne zusätzliche Gradle-Abhängigkeit).
 */
enum class WindowWidthClass {
    COMPACT,
    MEDIUM,
    EXPANDED,
}

@Immutable
data class AdaptiveLayoutInfo(
    val widthClass: WindowWidthClass,
    val screenWidthDp: Int,
    val useNavigationRail: Boolean,
    val useTwoPaneDetail: Boolean,
    val libraryGridColumns: Int,
)

fun computeAdaptiveLayout(screenWidthDp: Int): AdaptiveLayoutInfo = when {
    screenWidthDp < 600 -> AdaptiveLayoutInfo(
        widthClass = WindowWidthClass.COMPACT,
        screenWidthDp = screenWidthDp,
        useNavigationRail = false,
        useTwoPaneDetail = false,
        libraryGridColumns = 2,
    )

    screenWidthDp < 840 -> AdaptiveLayoutInfo(
        widthClass = WindowWidthClass.MEDIUM,
        screenWidthDp = screenWidthDp,
        useNavigationRail = true,
        useTwoPaneDetail = screenWidthDp >= 720,
        libraryGridColumns = 3,
    )

    else -> AdaptiveLayoutInfo(
        widthClass = WindowWidthClass.EXPANDED,
        screenWidthDp = screenWidthDp,
        useNavigationRail = true,
        useTwoPaneDetail = true,
        libraryGridColumns = 4,
    )
}

val LocalAdaptiveLayout = staticCompositionLocalOf { computeAdaptiveLayout(412) }

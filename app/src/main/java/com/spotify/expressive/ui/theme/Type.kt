package com.spotify.expressive.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val Base = Typography()
private val Sans = FontFamily.SansSerif

private fun TextStyle.expressive(
    weight: FontWeight,
    letterSpacingSp: Float,
    sizeSp: Float? = null,
    lineHeightSp: Float? = null,
): TextStyle = copy(
    fontFamily = Sans,
    fontWeight = weight,
    letterSpacing = letterSpacingSp.sp,
    fontSize = sizeSp?.sp ?: fontSize,
    lineHeight = lineHeightSp?.sp ?: lineHeight,
)

/**
 * Kontrastreiche, expressive Typografie: schwere Display-/Headline-Schnitte mit engem
 * Letter-Spacing, ruhige Body-Texte und kräftige Labels.
 */
val ExpressiveTypography: Typography = Base.copy(
    displayLarge = Base.displayLarge.expressive(FontWeight.Black, -2.0f, 64f, 68f),
    displayMedium = Base.displayMedium.expressive(FontWeight.Black, -1.5f, 50f, 54f),
    displaySmall = Base.displaySmall.expressive(FontWeight.ExtraBold, -1.0f, 38f, 42f),
    headlineLarge = Base.headlineLarge.expressive(FontWeight.ExtraBold, -0.8f),
    headlineMedium = Base.headlineMedium.expressive(FontWeight.ExtraBold, -0.6f),
    headlineSmall = Base.headlineSmall.expressive(FontWeight.Bold, -0.4f),
    titleLarge = Base.titleLarge.expressive(FontWeight.ExtraBold, -0.3f),
    titleMedium = Base.titleMedium.expressive(FontWeight.Bold, -0.1f),
    titleSmall = Base.titleSmall.expressive(FontWeight.Bold, 0f),
    bodyLarge = Base.bodyLarge.expressive(FontWeight.Normal, 0.15f),
    bodyMedium = Base.bodyMedium.expressive(FontWeight.Normal, 0.2f),
    bodySmall = Base.bodySmall.expressive(FontWeight.Medium, 0.3f),
    labelLarge = Base.labelLarge.expressive(FontWeight.Bold, 0.2f),
    labelMedium = Base.labelMedium.expressive(FontWeight.Bold, 0.4f),
    labelSmall = Base.labelSmall.expressive(FontWeight.SemiBold, 0.5f),
    displayLargeEmphasized = Base.displayLargeEmphasized.expressive(FontWeight.Black, -2.5f, 72f, 74f),
    displayMediumEmphasized = Base.displayMediumEmphasized.expressive(FontWeight.Black, -2.0f, 56f, 60f),
    displaySmallEmphasized = Base.displaySmallEmphasized.expressive(FontWeight.Black, -1.2f, 42f, 46f),
    headlineLargeEmphasized = Base.headlineLargeEmphasized.expressive(FontWeight.Black, -1.0f),
    headlineMediumEmphasized = Base.headlineMediumEmphasized.expressive(FontWeight.Black, -0.8f),
    headlineSmallEmphasized = Base.headlineSmallEmphasized.expressive(FontWeight.ExtraBold, -0.5f),
    titleLargeEmphasized = Base.titleLargeEmphasized.expressive(FontWeight.Black, -0.4f),
    titleMediumEmphasized = Base.titleMediumEmphasized.expressive(FontWeight.ExtraBold, -0.2f),
    titleSmallEmphasized = Base.titleSmallEmphasized.expressive(FontWeight.ExtraBold, 0f),
    bodyLargeEmphasized = Base.bodyLargeEmphasized.expressive(FontWeight.SemiBold, 0.1f),
    bodyMediumEmphasized = Base.bodyMediumEmphasized.expressive(FontWeight.SemiBold, 0.15f),
    bodySmallEmphasized = Base.bodySmallEmphasized.expressive(FontWeight.SemiBold, 0.25f),
    labelLargeEmphasized = Base.labelLargeEmphasized.expressive(FontWeight.ExtraBold, 0.2f),
    labelMediumEmphasized = Base.labelMediumEmphasized.expressive(FontWeight.ExtraBold, 0.4f),
    labelSmallEmphasized = Base.labelSmallEmphasized.expressive(FontWeight.Bold, 0.5f),
)

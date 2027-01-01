package com.musicplayer.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.musicplayer.core.designsystem.R

/** Manrope (OFL), empacotada no app: títulos fortes, corpo confortável (visual aprovado em 01/01/2027). */
private val Manrope = FontFamily(
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold),
    Font(R.font.manrope_extrabold, FontWeight.ExtraBold),
)

private fun style(weight: FontWeight, size: Int, line: Int, tracking: Float = 0f) = TextStyle(
    fontFamily = Manrope, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = tracking.em,
)

internal val ArcticTypography = Typography(
    displaySmall = style(FontWeight.ExtraBold, 36, 44, -0.02f),
    headlineMedium = style(FontWeight.ExtraBold, 32, 40, -0.02f),
    headlineSmall = style(FontWeight.ExtraBold, 24, 30, -0.02f),
    titleLarge = style(FontWeight.ExtraBold, 20, 28, -0.01f),
    titleMedium = style(FontWeight.ExtraBold, 18, 24, -0.01f),
    titleSmall = style(FontWeight.Bold, 15, 20),
    bodyLarge = style(FontWeight.Bold, 16, 22),
    bodyMedium = style(FontWeight.Medium, 14, 20),
    bodySmall = style(FontWeight.Medium, 13, 18),
    labelLarge = style(FontWeight.Bold, 15, 20),
    labelMedium = style(FontWeight.SemiBold, 13, 18),
    labelSmall = style(FontWeight.SemiBold, 12, 16),
)

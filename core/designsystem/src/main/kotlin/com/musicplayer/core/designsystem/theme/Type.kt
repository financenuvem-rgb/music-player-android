package com.musicplayer.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.musicplayer.core.designsystem.R

/** Archivo (OFL), empacotada no app. Os pesos são instâncias fixas da fonte variável. */
private val Archivo = FontFamily(
    Font(R.font.archivo_regular, FontWeight.Normal),
    Font(R.font.archivo_medium, FontWeight.Medium),
    Font(R.font.archivo_semibold, FontWeight.SemiBold),
)

/** Corte mais largo, só para títulos de tela e números grandes. */
private val ArchivoWide = FontFamily(Font(R.font.archivo_display, FontWeight.SemiBold))

private fun wide(size: Int, line: Int) = TextStyle(
    fontFamily = ArchivoWide, fontWeight = FontWeight.SemiBold, fontSize = size.sp, lineHeight = line.sp, letterSpacing = (-0.025f).em,
)

private fun text(weight: FontWeight, size: Float, line: Int, tracking: Float = 0f) = TextStyle(
    fontFamily = Archivo, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = tracking.em,
)

internal val ArcticTypography = Typography(
    displaySmall = wide(34, 40),
    headlineMedium = wide(34, 40),
    headlineSmall = wide(24, 28),
    titleLarge = text(FontWeight.SemiBold, 20f, 26, -0.01f),
    titleMedium = text(FontWeight.SemiBold, 18f, 24),
    titleSmall = text(FontWeight.Medium, 15f, 20),
    bodyLarge = text(FontWeight.Medium, 16.5f, 22),
    bodyMedium = text(FontWeight.Normal, 14f, 20),
    bodySmall = text(FontWeight.Normal, 13.5f, 18),
    labelLarge = text(FontWeight.SemiBold, 15f, 20),
    labelMedium = text(FontWeight.Medium, 13f, 18),
    labelSmall = text(FontWeight.Medium, 11.5f, 16),
)

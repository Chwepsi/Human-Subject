package com.journal.bienetre.ui.theme

import androidx.compose.ui.graphics.Color

// Palette apaisante Bien-Etre (vert sauge, crème, ambre)
val SagePrimary = Color(0xFF2E6B56)
val SageOnPrimary = Color(0xFFFFFFFF)
val SagePrimaryContainer = Color(0xFFCDEEE0)
val SageOnPrimaryContainer = Color(0xFF0A3829)

val SageSecondary = Color(0xFF4F635A)
val SageOnSecondary = Color(0xFFFFFFFF)
val SageSecondaryContainer = Color(0xFFD4E8DD)
val SageOnSecondaryContainer = Color(0xFF1A2E25)

val WarmTertiary = Color(0xFF8C5B32)
val WarmOnTertiary = Color(0xFFFFFFFF)
val WarmTertiaryContainer = Color(0xFFFFDCC2)
val WarmOnTertiaryContainer = Color(0xFF331B06)

val CreamBackground = Color(0xFFF7F7F3)
val CreamOnBackground = Color(0xFF1A1D1B)
val CreamSurface = Color(0xFFFBFBF8)
val CreamSurfaceVariant = Color(0xFFE7ECE7)
val CreamOnSurfaceVariant = Color(0xFF434B46)
val SageOutline = Color(0xFF747D77)
val SageOutlineVariant = Color(0xFFC7D0CA)

val ErrorLight = Color(0xFFBA1A1A)
val ErrorContainerLight = Color(0xFFFFDAD6)
val OnErrorContainerLight = Color(0xFF410002)

// Dark mode
val SagePrimaryDark = Color(0xFF93D4B9)
val SageOnPrimaryDark = Color(0xFF003828)
val SagePrimaryContainerDark = Color(0xFF16513E)
val SageOnPrimaryContainerDark = Color(0xFFCDEEE0)

val SageSecondaryDark = Color(0xFFB7CCC0)
val SageOnSecondaryDark = Color(0xFF22352C)
val SageSecondaryContainerDark = Color(0xFF384B42)
val SageOnSecondaryContainerDark = Color(0xFFD4E8DD)

val WarmTertiaryDark = Color(0xFFF2BE92)
val WarmOnTertiaryDark = Color(0xFF4A280A)
val WarmTertiaryContainerDark = Color(0xFF6B411C)
val WarmOnTertiaryContainerDark = Color(0xFFFFDCC2)

val DarkBackground = Color(0xFF111412)
val DarkSurface = Color(0xFF181C19)
val DarkSurfaceVariant = Color(0xFF262D28)
val DarkOnSurface = Color(0xFFE3E7E3)
val DarkOnSurfaceVariant = Color(0xFFC2CBC5)
val SageOutlineDark = Color(0xFF8C9690)
val SageOutlineVariantDark = Color(0xFF3E4842)

val ErrorDark = Color(0xFFFFB4AB)
val OnErrorDark = Color(0xFF690005)
val ErrorContainerDark = Color(0xFF93000A)
val OnErrorContainerDark = Color(0xFFFFDAD6)

// Couleurs progressives pour les notes de 1 à 5
fun scoreContainerColor(score: Int): Color =
  when (score) {
    1 -> Color(0xFFC43E3A)
    2 -> Color(0xFFE07A38)
    3 -> Color(0xFFD9A226)
    4 -> Color(0xFF5FA36A)
    5 -> Color(0xFF2E6B56)
    else -> Color(0xFF4F635A)
  }

fun scoreOnContainerColor(score: Int): Color =
  when (score) {
    2, 3, 4 -> CreamOnBackground
    else -> Color.White
  }

fun scoreSoftBackgroundColor(score: Int, darkTheme: Boolean = false): Color =
  if (darkTheme) {
    when (score) {
      1 -> Color(0xFF421C1B)
      2 -> Color(0xFF422814)
      3 -> Color(0xFF3F3210)
      4 -> Color(0xFF1D3822)
      5 -> Color(0xFF14362B)
      else -> DarkSurfaceVariant
    }
  } else {
    when (score) {
      1 -> Color(0xFFFCE6E5)
      2 -> Color(0xFFFEECE0)
      3 -> Color(0xFFFEF5DC)
      4 -> Color(0xFFE5F3E7)
      5 -> Color(0xFFD8EFE5)
      else -> Color(0xFFE7ECE7)
    }
  }

fun scoreOnSoftBackgroundColor(score: Int, darkTheme: Boolean = false): Color =
  if (darkTheme) {
    when (score) {
      1 -> Color(0xFFFFB4AE)
      2 -> Color(0xFFFFC299)
      3 -> Color(0xFFFAD97A)
      4 -> Color(0xFFA8E2B2)
      5 -> Color(0xFF9CE0C6)
      else -> DarkOnSurface
    }
  } else {
    when (score) {
      1 -> Color(0xFF8A1F1C)
      2 -> Color(0xFF8F4310)
      3 -> Color(0xFF7A5600)
      4 -> Color(0xFF1E5C2A)
      5 -> Color(0xFF164B3A)
      else -> CreamOnBackground
    }
  }

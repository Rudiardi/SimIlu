package br.com.similu.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import br.com.similu.R

val SimIluFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold)
)

private fun style(size: androidx.compose.ui.unit.TextUnit, weight: FontWeight) = TextStyle(
    fontFamily = SimIluFontFamily,
    fontSize = size,
    fontWeight = weight
)

val SimIluTypography = Typography(
    displayLarge = style(22.sp, FontWeight.SemiBold),
    displayMedium = style(22.sp, FontWeight.SemiBold),
    displaySmall = style(22.sp, FontWeight.SemiBold),
    headlineLarge = style(22.sp, FontWeight.SemiBold),
    headlineMedium = style(22.sp, FontWeight.SemiBold),
    headlineSmall = style(22.sp, FontWeight.SemiBold),
    titleLarge = style(22.sp, FontWeight.SemiBold),
    titleMedium = style(16.sp, FontWeight.SemiBold),
    titleSmall = style(16.sp, FontWeight.SemiBold),
    bodyLarge = style(14.sp, FontWeight.Normal),
    bodyMedium = style(14.sp, FontWeight.Normal),
    bodySmall = style(12.sp, FontWeight.Normal),
    labelLarge = style(14.sp, FontWeight.Medium),
    labelMedium = style(12.sp, FontWeight.Medium),
    labelSmall = style(12.sp, FontWeight.Normal)
)

val SimIluNumericTextStyle = SimIluTypography.bodyMedium.copy(fontFeatureSettings = "tnum")

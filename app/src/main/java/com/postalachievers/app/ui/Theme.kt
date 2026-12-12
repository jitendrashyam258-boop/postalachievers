package com.postalachievers.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object Pa {
    val Indigo = Color(0xFF3B2FC9)
    val IndigoDark = Color(0xFF2A1FA8)
    val IndigoSoft = Color(0xFFF1EFFF)
    val Saffron = Color(0xFFFFB020)
    val SaffronSoft = Color(0xFFFFF5E0)
    val SaffronText = Color(0xFF8A5A00)
    val Coral = Color(0xFFFF5A5F)
    val CoralDark = Color(0xFFD63C41)
    val CoralSoft = Color(0xFFFFE4E5)
    val Teal = Color(0xFF0FA89A)
    val TealDark = Color(0xFF0B6E64)
    val TealSoft = Color(0xFFD7F5F1)
    val Amber = Color(0xFFE89400)
    val Ink = Color(0xFF15132B)
    val Muted = Color(0xFF5E5B7A)
    val Mist = Color(0xFFF3F2FC)
    val Line = Color(0xFFE6E4F7)
    val Soft = Color(0xFFEEEDF8)
    val subject = listOf(Indigo, Coral, Teal, Amber)
}

private val base = Typography()
val PaType = Typography(
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 21.sp),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 17.sp),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
    bodyLarge = base.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = base.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = base.bodySmall.copy(fontSize = 12.5.sp),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
    labelMedium = base.labelMedium.copy(fontWeight = FontWeight.Bold),
)

@Composable
fun PaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Pa.Indigo, onPrimary = Color.White, primaryContainer = Pa.IndigoSoft, onPrimaryContainer = Pa.Indigo,
            secondary = Pa.Saffron, onSecondary = Pa.Ink, tertiary = Pa.Teal, onTertiary = Color.White,
            background = Pa.Mist, onBackground = Pa.Ink, surface = Color.White, onSurface = Pa.Ink,
            surfaceVariant = Pa.Soft, onSurfaceVariant = Pa.Muted, outline = Pa.Line, outlineVariant = Pa.Line,
            error = Pa.CoralDark, onError = Color.White, surfaceContainer = Color.White, surfaceContainerHigh = Color.White,
            surfaceContainerLow = Color.White, surfaceContainerHighest = Pa.Soft,
        ),
        typography = PaType,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(22.dp), extraLarge = RoundedCornerShape(28.dp)
        ),
        content = content
    )
}

val CardTitle = TextStyle(fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Pa.Ink)

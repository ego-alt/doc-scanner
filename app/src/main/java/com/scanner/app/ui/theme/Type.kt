package com.scanner.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * One type scale for every screen. Use the roles, never a bare font size:
 * - titleLarge: a screen's title ("Settings", a recording's date)
 * - titleMedium: a section heading, a setting's name
 * - bodyLarge: reading text (a transcript line)
 * - bodyMedium: explanations under a heading or setting
 * - bodySmall: status lines (checking, connected, availability)
 * - labelLarge: buttons and tabs (Material's default)
 */
val ScannerTypography = Typography().run {
    copy(
        titleLarge = titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp),
        titleMedium = titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
        bodyLarge = bodyLarge.copy(fontSize = 17.sp, lineHeight = 25.sp),
        bodyMedium = bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
        bodySmall = bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp)
    )
}

/** Numbers that count (the recording clock, line times): monospaced so they don't jitter. */
object Mono {
    val clock = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 24.sp, lineHeight = 28.sp)
    val stamp = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 25.sp)
    val badge = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp)
}

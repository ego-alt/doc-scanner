package com.scanner.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize

private val CaptureColors = darkColorScheme(
    primary = Teal,
    onPrimary = OnTeal,
    secondary = Amber,
    background = Ink,
    onBackground = Paper,
    surface = Ink,
    onSurface = Paper,
    onSurfaceVariant = PaperDim,
    surfaceVariant = Raised,
    surfaceContainer = Raised,
    surfaceContainerHigh = Raised,
    outline = Rule,
    outlineVariant = Rule,
    error = Danger
)

/**
 * Always dark, whatever the phone's setting: the screens are drawn on black, and a light scheme
 * would put dark labels, fields and radio buttons on it. Content sits on a [Surface], so text and
 * icons take the right colour without saying so.
 */
@Composable
fun ScannerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = CaptureColors, typography = ScannerTypography) {
        Surface(modifier = Modifier.fillMaxSize(), color = Ink, content = content)
    }
}

package com.scanner.app.ui.theme

import androidx.compose.ui.graphics.Color

// Capture is always dark: it's a camera and a recorder, drawn on black. Every colour on screen comes
// from here, through the theme's colour scheme or these few named ones.

/** The accent: buttons, selection, the waveform (the home stack lists the app in it too). A
 *  lighter shade of the icon's teal, so it reads on black (about 7:1). */
val Teal = Color(0xFF2BA88C)
val OnTeal = Color(0xFF00201A)


val Ink = Color(0xFF000000)                       // the background
val Raised = Color(0xFF1C1C1C)                    // banners, wells, page previews
val Paper = Color(0xFFFFFFFF)                     // text
val PaperDim = Color(0xFFB4B4B4)                  // secondary text
val Rule = Color(0xFF4A4A4A)                      // outlines, dividers

val Amber = Color(0xFFFFC266)                     // something worth knowing (live text notes)
val Danger = Color(0xFFFF8A80)                    // something went wrong
val RecRed = Color(0xFFE5453A)                    // recording

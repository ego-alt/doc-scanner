package com.scanner.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.scanner.app.R
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.scanner.app.calendar.CalendarHealth
import com.scanner.app.record.Availability
import com.scanner.app.record.LanguageCheck
import com.scanner.app.record.Line
import com.scanner.app.record.LiveLanguage
import com.scanner.app.record.Recording
import com.scanner.app.ui.theme.ScannerTheme
import com.scanner.app.update.Release
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs
import kotlin.math.sin

/**
 * Every screen, drawn as on a phone, to look at rather than assert on: `./gradlew recordRoborazziDebug`
 * writes them to app/screenshots/ (CI attaches them to each run).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-xxhdpi")
class ScreenshotsTest {

    private fun shot(name: String, content: @Composable () -> Unit) =
        captureRoboImage("screenshots/$name.png") { ScannerTheme { content() } }

    private val calendar = CalendarUiState(
        enabled = true,
        baseUrl = "https://raspberrypi.example.ts.net:8443",
        token = "token",
        health = CalendarHealth.Up,
        uploadState = UploadState.Idle
    )

    private val checks = mapOf(
        LiveLanguage.English to LanguageCheck(Availability.OnPhone, "en-GB"),
        LiveLanguage.Cantonese to LanguageCheck(Availability.CanDownload, "yue-Hant-HK"),
        LiveLanguage.Mandarin to LanguageCheck(Availability.Online, "cmn-Hans-CN")
    )

    private val lines = listOf(
        Line(4_000, "So the flight lands at six, and then it's an hour to the hotel?"),
        Line(9_000, "More like forty minutes if we take the express, then a short walk."),
        Line(16_000, "Okay. And dinner on Friday, are we still doing the place by the harbour?"),
        Line(23_000, "I booked it for eight. They only had the table outside.")
    )

    private val levels = List(200) { i ->
        val speech = if (i % 37 > 31) 0.05f else 0.35f + 0.45f * abs(sin(i * 0.7f) * sin(i * 0.13f))
        speech
    }

    @Composable
    private fun Home(update: Release? = null, settingsOpen: Boolean = false) = ScanScreen(
        result = null, extracting = false, extractDatesEnabled = false, isoDate = "2026-12-11", isoTime = "0930",
        dateNote = null, calendar = calendar, onResult = {}, onSetExtractDates = {}, onCorrectDate = {},
        onCorrectTime = {}, onConnectCalendar = {}, onSaveCalendarConfig = { _, _ -> }, onUpload = {}, onClear = {},
        update = update, updateState = UpdateState.Idle, onUpdate = {}, onRecord = {},
        liveLanguage = LiveLanguage.English, languageChecks = checks, onSelectLanguage = {}, onDownloadLanguage = {},
        onOpenSettings = {}, settingsOpen = settingsOpen
    )

    @Composable
    private fun Settings(tab: SettingsTab) = SettingsScreen(
        extractDates = true, onToggleExtractDates = {}, calendar = calendar, onConnectCalendar = {},
        onSaveCalendarConfig = { _, _ -> }, liveLanguage = LiveLanguage.English, languageChecks = checks,
        onSelectLanguage = {}, onDownloadLanguage = {}, onClose = {}, initialTab = tab
    )

    /** The launcher icon as phones mask it (circle, rounded square), large and at home-screen size. */
    @Test fun icon() = shot("0-icon") {
        Row(Modifier.padding(24.dp)) {
            listOf(CircleShape to 160, RoundedCornerShape(36.dp) to 160, CircleShape to 56, RoundedCornerShape(14.dp) to 56).forEach { (shape, size) ->
                Box(Modifier.padding(8.dp).size(size.dp).clip(shape).background(colorResource(R.color.ic_launcher_background))) {
                    Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.size(size.dp))
                }
            }
        }
    }

    @Test fun home() = shot("1-home") { Home() }

    @Test fun homeWithUpdate() = shot("2-home-update") {
        Home(Release(versionCode = 11, versionName = "1.0.11", notes = "- small/split settings into tabs\n- tiny/tidy imports"))
    }

    @Test fun settingsScan() = shot("3-settings-scan") { Settings(SettingsTab.Scan) }

    /** Settings as the app shows it: over the home screen, which mustn't show through. */
    @Test fun settingsOverHome() = shot("3b-settings-over-home") { Home(settingsOpen = true) }

    @Test fun settingsRecord() = shot("4-settings-record") { Settings(SettingsTab.Record) }

    @Test fun settingsServer() = shot("5-settings-server") { Settings(SettingsTab.Server) }

    @Test fun recording() = shot("6-recording") {
        RecordScreen(
            RecordingUi(elapsedMs = 25_000, levels = levels, lines = lines, partial = "Outside is fine, as long as it doesn't rain like last", engine = "on this phone"),
            onPause = {}, onResume = {}, onStop = {}
        )
    }

    @Test fun recordingJustStarted() = shot("7-recording-start") {
        RecordScreen(RecordingUi(elapsedMs = 2_000, levels = levels.take(30), engine = "on this phone"), {}, {}, {})
    }

    @Test fun recordingPausedWithNote() = shot("8-recording-paused") {
        RecordScreen(
            RecordingUi(
                paused = true, elapsedMs = 61_000, levels = levels, lines = lines.take(2),
                note = "This language isn't on the phone: live text is using the online recogniser.", engine = "online"
            ),
            {}, {}, {}
        )
    }

    @Test fun recordingFinished() = shot("9-recording-result") {
        RecordingResultScreen(
            Recording(File("recording.m4a"), startedAt = 1_765_440_000_000, durationMs = 754_000, lines = lines, engine = "on this phone"),
            onClose = {}, onRecordAgain = {}
        )
    }

    @Test fun recordingFinishedWithoutText() = shot("10-recording-result-no-text") {
        RecordingResultScreen(
            Recording(File("recording.m4a"), startedAt = 1_765_440_000_000, durationMs = 45_000, lines = emptyList(), engine = null),
            onClose = {}, onRecordAgain = {}
        )
    }
}

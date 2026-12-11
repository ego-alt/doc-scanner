package com.scanner.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.scanner.app.record.RecState
import com.scanner.app.record.RecordingService
import com.scanner.app.record.RecordingSession
import com.scanner.app.update.install

/** Home (scan or record), a recording in progress, or the recording just made. */
@Composable
fun ScannerApp(viewModel: ScanViewModel = viewModel()) {
    val context = LocalContext.current
    val recState by RecordingSession.state.collectAsState()
    val finished by RecordingSession.finished.collectAsState()

    val askForMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        ) {
            RecordingService.start(context, viewModel.liveLanguageTag)
        } else {
            Toast.makeText(context, "Recording needs the microphone.", Toast.LENGTH_LONG).show()
        }
    }

    fun record() {
        val wanted = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)   // the "Recording" notification
        }
        val missing = wanted.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) RecordingService.start(context, viewModel.liveLanguageTag)
        else askForMic.launch(missing.toTypedArray())
    }

    val done = finished
    when {
        recState != RecState.Idle -> RecordScreen(
            ui = collectRecordingUi(),
            onPause = { RecordingService.send(context, RecordingService.ACTION_PAUSE) },
            onResume = { RecordingService.send(context, RecordingService.ACTION_RESUME) },
            onStop = { RecordingService.send(context, RecordingService.ACTION_STOP) }
        )
        done != null -> RecordingResultScreen(
            recording = done,
            onClose = { RecordingSession.discard() },
            onRecordAgain = {
                RecordingSession.discard()
                record()
            }
        )
        else -> ScanScreen(
            result = viewModel.result,
            extracting = viewModel.extracting,
            extractDatesEnabled = viewModel.extractDatesEnabled,
            isoDate = viewModel.effectiveIsoDate,
            isoTime = viewModel.effectiveIsoTime,
            dateNote = viewModel.dateNote,
            calendar = CalendarUiState(
                enabled = viewModel.calendarEnabled,
                baseUrl = viewModel.calendarBaseUrl,
                token = viewModel.calendarToken,
                health = viewModel.calendarHealth,
                uploadState = viewModel.uploadState
            ),
            onResult = viewModel::update,
            onSetExtractDates = viewModel::setExtractDates,
            onCorrectDate = viewModel::correctDate,
            onCorrectTime = viewModel::correctTime,
            onConnectCalendar = viewModel::connectCalendar,
            onSaveCalendarConfig = viewModel::saveCalendarConfig,
            onUpload = viewModel::uploadToCalendar,
            onClear = viewModel::clear,
            update = viewModel.availableUpdate,
            updateState = viewModel.updateState,
            onUpdate = { viewModel.downloadUpdate { apk -> install(context, apk) } },
            onRecord = { record() },
            liveLanguage = viewModel.liveLanguage,
            languageChecks = viewModel.languageChecks,
            onSelectLanguage = viewModel::chooseLiveLanguage,
            onDownloadLanguage = viewModel::downloadLanguage,
            onOpenSettings = viewModel::refreshSettings
        )
    }
}

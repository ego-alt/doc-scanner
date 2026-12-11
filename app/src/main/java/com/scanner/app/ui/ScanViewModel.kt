package com.scanner.app.ui

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.scanner.app.calendar.CalendarClient
import com.scanner.app.calendar.CalendarHealth
import com.scanner.app.calendar.UploadResult
import com.scanner.app.ocr.OcrResult
import com.scanner.app.ocr.OnDeviceOcrService
import com.scanner.app.record.LanguageCheck
import com.scanner.app.record.LanguageSupport
import com.scanner.app.record.LiveLanguage
import com.scanner.app.update.Release
import com.scanner.app.update.UpdateClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val OCR_MAX = 2000
private const val PREFS_NAME = "scanner_settings"
private const val KEY_EXTRACT_DATES = "extract_dates"
private const val KEY_CAL_ENABLED = "calendar_enabled"
private const val KEY_CAL_URL = "calendar_base_url"
private const val KEY_CAL_TOKEN = "calendar_token"
private const val KEY_LIVE_LANGUAGE = "live_language"
private const val DEFAULT_CAL_URL = ""

/** Progress of an upload to the calendar. */
sealed interface UploadState {
    data object Idle : UploadState
    data object Uploading : UploadState
    data object Done : UploadState
    data class Error(val message: String) : UploadState
}

/** A newer build from the home stack, and how fetching it is going. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Downloading : UpdateState
    data class Error(val message: String) : UpdateState
}

/** Snapshot of calendar-connection state passed to the UI. */
data class CalendarUiState(
    val enabled: Boolean,
    val baseUrl: String,
    val token: String,
    val health: CalendarHealth?,
    val uploadState: UploadState
)

/** The current scan: the per-page JPEGs plus the ML Kit-generated PDF (if any). */
data class ScanResult(
    val pages: List<File>,
    val pdf: File?,
    val createdAt: Long
) {
    val pageCount: Int get() = pages.size

    fun deleteFiles() {
        pages.forEach { it.delete() }
        pdf?.delete()
    }
}

/** Holds the latest scan result, its on-device date extraction, and the settings toggle. */
class ScanViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val ocr = OnDeviceOcrService()
    private var extractJob: Job? = null

    var result by mutableStateOf<ScanResult?>(null)
        private set

    var extracting by mutableStateOf(false)
        private set

    var ocrResult by mutableStateOf<OcrResult?>(null)
        private set

    var extractDatesEnabled by mutableStateOf(prefs.getBoolean(KEY_EXTRACT_DATES, false))
        private set

    private val calendar = CalendarClient()
    private var healthJob: Job? = null
    private var uploadJob: Job? = null

    var calendarEnabled by mutableStateOf(prefs.getBoolean(KEY_CAL_ENABLED, false))
        private set
    var calendarBaseUrl by mutableStateOf(prefs.getString(KEY_CAL_URL, DEFAULT_CAL_URL) ?: DEFAULT_CAL_URL)
        private set
    var calendarToken by mutableStateOf(prefs.getString(KEY_CAL_TOKEN, "") ?: "")
        private set

    /** Null while unknown/probing; set after a health check. */
    var calendarHealth by mutableStateOf<CalendarHealth?>(null)
        private set

    var uploadState by mutableStateOf<UploadState>(UploadState.Idle)
        private set

    private val updates = UpdateClient()
    private var updateJob: Job? = null

    /** A newer build waiting on the home stack, or null. */
    var availableUpdate by mutableStateOf<Release?>(null)
        private set
    var updateState by mutableStateOf<UpdateState>(UpdateState.Idle)
        private set

    /** The language live text listens for, and what this phone can do for each (asked, not assumed). */
    var liveLanguage by mutableStateOf(LiveLanguage.named(prefs.getString(KEY_LIVE_LANGUAGE, null)))
        private set
    var languageChecks by mutableStateOf<Map<LiveLanguage, LanguageCheck>>(emptyMap())
        private set

    /** The tag to ask the recogniser for: the one it says it has, else the usual one. */
    val liveLanguageTag: String get() = languageChecks[liveLanguage]?.tag ?: liveLanguage.tags.first()

    init {
        checkForUpdate()
        refreshLanguages()
    }

    fun chooseLiveLanguage(language: LiveLanguage) {
        prefs.edit().putString(KEY_LIVE_LANGUAGE, language.name).apply()
        liveLanguage = language
    }

    fun refreshLanguages() {
        LanguageSupport.check(getApplication()) { languageChecks = it }
    }

    /** Fetch a language for offline live text, then look again once it's had a moment. */
    fun downloadLanguage(language: LiveLanguage) {
        LanguageSupport.download(getApplication(), languageChecks[language]?.tag ?: language.tags.first())
        viewModelScope.launch {
            delay(4_000)
            refreshLanguages()
            delay(30_000)
            refreshLanguages()
        }
    }

    // User corrections take precedence over what was extracted (or the scan-time fallback).
    private var correctedIsoDate by mutableStateOf<String?>(null)
    private var correctedIsoTime by mutableStateOf<String?>(null)

    private val extractedIsoDate: String? get() = (ocrResult as? OcrResult.Success)?.fields?.isoDate
    private val extractedIsoTime: String? get() = (ocrResult as? OcrResult.Success)?.fields?.isoTime

    /** The date used for display and the export filename: correction → extracted → scan date. */
    val effectiveIsoDate: String
        get() = correctedIsoDate ?: extractedIsoDate ?: formatStamp("yyyy-MM-dd")

    /** The time used for display and the export filename: correction → extracted → scan time. */
    val effectiveIsoTime: String
        get() = correctedIsoTime ?: extractedIsoTime ?: formatStamp("HHmm")

    /** The time read off the document (or set by hand), for the calendar to match the scan to an
     *  entry: never the scan-time fallback, which says nothing about when it was spent. */
    private val receiptIsoTime: String? get() = correctedIsoTime ?: extractedIsoTime

    /** A hint shown when the date wasn't detected (and the user hasn't set one yet), else null. */
    val dateNote: String?
        get() {
            if (correctedIsoDate != null) return null
            return when (val r = ocrResult) {
                is OcrResult.Success -> if (r.fields.isoDate == null) "No date detected — tap to set it" else null
                is OcrResult.Failure -> "Couldn't read the date — tap to set it"
                else -> null
            }
        }

    private fun formatStamp(pattern: String): String =
        SimpleDateFormat(pattern, Locale.US).format(Date(result?.createdAt ?: System.currentTimeMillis()))

    fun correctDate(isoDate: String) { correctedIsoDate = isoDate }

    fun correctTime(isoTime: String) { correctedIsoTime = isoTime }

    fun update(newResult: ScanResult) {
        result?.deleteFiles()
        result = newResult
        resetExtraction()
        uploadState = UploadState.Idle
        if (extractDatesEnabled) extractFields()
        if (calendarEnabled) refreshCalendarHealth()
    }

    fun clear() {
        result?.deleteFiles()
        result = null
        resetExtraction()
        uploadState = UploadState.Idle
    }

    fun connectCalendar(enabled: Boolean) {
        if (enabled == calendarEnabled) return
        prefs.edit().putBoolean(KEY_CAL_ENABLED, enabled).apply()
        calendarEnabled = enabled
        if (enabled) refreshCalendarHealth()
    }

    fun saveCalendarConfig(baseUrl: String, token: String) {
        calendarBaseUrl = baseUrl.trim()
        calendarToken = token.trim()
        prefs.edit()
            .putString(KEY_CAL_URL, calendarBaseUrl)
            .putString(KEY_CAL_TOKEN, calendarToken)
            .apply()
        refreshCalendarHealth()
        checkForUpdate()
    }

    /** Settings opened: look again at what it shows (the server, and the languages). */
    fun refreshSettings() {
        refreshCalendarHealth()
        refreshLanguages()
    }

    /** Ask the home stack for a newer build (with the server and token from Settings). */
    fun checkForUpdate() {
        if (calendarBaseUrl.isBlank() || calendarToken.isBlank()) return
        viewModelScope.launch {
            availableUpdate = updates.check(getApplication(), calendarBaseUrl, calendarToken)
        }
    }

    /** Fetch the newer build, then hand it to [install] (Android's installer takes it from there). */
    fun downloadUpdate(install: (File) -> Unit) {
        if (updateState == UpdateState.Downloading) return
        updateState = UpdateState.Downloading
        updateJob = viewModelScope.launch {
            val apk = updates.download(getApplication(), calendarBaseUrl, calendarToken)
            if (apk == null) {
                updateState = UpdateState.Error("Couldn't download the update. Try again on your home network or Tailscale.")
            } else {
                updateState = UpdateState.Idle
                install(apk)
            }
        }
    }

    /** Probe whether the home server is reachable: Settings shows it, and upload is offered only then. */
    fun refreshCalendarHealth() {
        if (calendarBaseUrl.isBlank()) {
            calendarHealth = null
            return
        }
        healthJob?.cancel()
        calendarHealth = null
        healthJob = viewModelScope.launch {
            calendarHealth = calendar.checkHealth(calendarBaseUrl)
        }
    }

    fun uploadToCalendar() {
        val current = result ?: return
        if (calendarToken.isBlank()) {
            uploadState = UploadState.Error("Add an API token in Settings first.")
            return
        }
        // Single-page scans go up as a JPG; multi-page keeps the combined PDF so every page travels in one file.
        val pdf = current.pdf
        val useJpg = current.pages.size <= 1 || pdf == null
        val file = (if (useJpg) current.pages.firstOrNull() else pdf) ?: return
        val ext = if (useJpg) "jpg" else "pdf"
        val mime = if (useJpg) "image/jpeg" else "application/pdf"
        val fileName = "$effectiveIsoDate-$effectiveIsoTime.$ext"
        uploadJob?.cancel()
        uploadState = UploadState.Uploading
        uploadJob = viewModelScope.launch {
            uploadState = when (
                val r = calendar.upload(calendarBaseUrl, calendarToken, file, mime, fileName, effectiveIsoDate, receiptIsoTime)
            ) {
                is UploadResult.Success -> UploadState.Done
                is UploadResult.Failure -> UploadState.Error(r.message)
            }
        }
    }

    fun setExtractDates(enabled: Boolean) {
        if (enabled == extractDatesEnabled) return
        prefs.edit().putBoolean(KEY_EXTRACT_DATES, enabled).apply()
        extractDatesEnabled = enabled
        if (enabled) {
            if (result != null) extractFields()
        } else {
            resetExtraction()
        }
    }

    private fun extractFields() {
        val page = result?.pages?.firstOrNull() ?: return
        extractJob?.cancel()
        ocrResult = null
        extracting = true
        extractJob = viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) { PageImporter.decodeScaled(page, OCR_MAX) }
            ocrResult = if (bitmap != null) ocr.extract(bitmap)
            else OcrResult.Failure("Couldn't read the page image.")
            extracting = false
        }
    }

    private fun resetExtraction() {
        extractJob?.cancel()
        extractJob = null
        extracting = false
        ocrResult = null
        correctedIsoDate = null
        correctedIsoTime = null
    }

    override fun onCleared() {
        resetExtraction()
        healthJob?.cancel()
        uploadJob?.cancel()
        updateJob?.cancel()
        result?.deleteFiles()
        ocr.close()
        super.onCleared()
    }
}

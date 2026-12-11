package com.scanner.app.record

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat

/** The languages live text offers, each with the tags recognisers use for it (first match wins). */
enum class LiveLanguage(val label: String, val tags: List<String>) {
    English("English", listOf("en-GB", "en-US")),
    Cantonese("Cantonese", listOf("yue-Hant-HK", "yue-HK", "zh-HK")),
    Mandarin("Mandarin", listOf("cmn-Hans-CN", "zh-CN", "cmn-CN"));

    companion object {
        fun named(name: String?): LiveLanguage = entries.firstOrNull { it.name == name } ?: English
    }
}

enum class Availability(val text: String) {
    OnPhone("On this phone: works with no connection"),
    Downloading("Downloading to this phone…"),
    CanDownload("Can be downloaded to this phone"),
    Online("Needs a connection on this phone"),
    Missing("Not available on this phone"),
    Unanswered("The phone's recogniser didn't say: try a recording"),
    OldAndroid("Live text needs Android 13 or newer")
}

data class LanguageCheck(val availability: Availability, val tag: String)

/** What this phone's recognisers can do for each language: asked of them, not assumed. */
object LanguageSupport {

    fun check(context: Context, onResult: (Map<LiveLanguage, LanguageCheck>) -> Unit) {
        if (Build.VERSION.SDK_INT < 33) {
            onResult(LiveLanguage.entries.associateWith { LanguageCheck(Availability.OldAndroid, it.tags.first()) })
            return
        }
        query(context, onDevice = true) { device ->
            query(context, onDevice = false) { online ->
                onResult(LiveLanguage.entries.associateWith { judge(it, device, online) })
            }
        }
    }

    /** Ask the phone's recogniser to fetch a language for offline use (it downloads in the background). */
    fun download(context: Context, tag: String) {
        if (Build.VERSION.SDK_INT < 33 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) return
        val r = runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }.getOrNull() ?: return
        runCatching { r.triggerModelDownload(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)) }
        Handler(Looper.getMainLooper()).postDelayed({ runCatching { r.destroy() } }, 3_000)
    }

    @RequiresApi(33)
    private fun query(context: Context, onDevice: Boolean, done: (RecognitionSupport?) -> Unit) {
        val available = if (onDevice) SpeechRecognizer.isOnDeviceRecognitionAvailable(context) else SpeechRecognizer.isRecognitionAvailable(context)
        if (!available) return done(null)
        val r = runCatching {
            if (onDevice) SpeechRecognizer.createOnDeviceSpeechRecognizer(context) else SpeechRecognizer.createSpeechRecognizer(context)
        }.getOrNull() ?: return done(null)
        var answered = false
        val answer = { support: RecognitionSupport? ->
            if (!answered) {
                answered = true
                runCatching { r.destroy() }
                done(support)
            }
        }
        // Some recognisers never answer: don't wait forever.
        Handler(Looper.getMainLooper()).postDelayed({ answer(null) }, 4_000)
        runCatching {
            r.checkRecognitionSupport(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH),
                ContextCompat.getMainExecutor(context),
                object : RecognitionSupportCallback {
                    override fun onSupportResult(recognitionSupport: RecognitionSupport) = answer(recognitionSupport)
                    override fun onError(error: Int) = answer(null)
                }
            )
        }.onFailure { answer(null) }
    }

    @RequiresApi(33)
    private fun judge(language: LiveLanguage, device: RecognitionSupport?, online: RecognitionSupport?): LanguageCheck {
        fun first(list: List<String>?): String? = language.tags.firstOrNull { tag -> list.orEmpty().any { it.equals(tag, ignoreCase = true) } }
        first(device?.installedOnDeviceLanguages)?.let { return LanguageCheck(Availability.OnPhone, it) }
        first(device?.pendingOnDeviceLanguages)?.let { return LanguageCheck(Availability.Downloading, it) }
        first(device?.supportedOnDeviceLanguages)?.let { return LanguageCheck(Availability.CanDownload, it) }
        (first(online?.onlineLanguages) ?: first(device?.onlineLanguages))?.let { return LanguageCheck(Availability.Online, it) }
        // Recognisers that don't answer the question can still work: say so rather than "missing".
        val nobodyAnswered = device == null && online == null
        return LanguageCheck(if (nobodyAnswered) Availability.Unanswered else Availability.Missing, language.tags.first())
    }
}

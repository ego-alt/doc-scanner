package com.scanner.app.ui

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.scanner.app.record.Line
import com.scanner.app.record.RecState
import com.scanner.app.record.Recording
import com.scanner.app.record.RecordingSession
import com.scanner.app.record.clock
import com.scanner.app.record.duration
import com.scanner.app.ui.theme.Amber
import com.scanner.app.ui.theme.Mono
import com.scanner.app.ui.theme.Raised
import com.scanner.app.ui.theme.RecRed
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Everything the recording screen shows, as one value (so it can be drawn from anything, tests included). */
data class RecordingUi(
    val paused: Boolean = false,
    val elapsedMs: Long = 0,
    val levels: List<Float> = emptyList(),
    val lines: List<Line> = emptyList(),
    val partial: String = "",
    val note: String? = null,
    val engine: String? = null
)

/** The recording in progress, as the screen sees it. */
@Composable
fun collectRecordingUi(): RecordingUi {
    val state by RecordingSession.state.collectAsState()
    val elapsed by RecordingSession.elapsedMs.collectAsState()
    val levels by RecordingSession.levels.collectAsState()
    val lines by RecordingSession.lines.collectAsState()
    val partial by RecordingSession.partial.collectAsState()
    val note by RecordingSession.note.collectAsState()
    val engine by RecordingSession.engine.collectAsState()
    return RecordingUi(state == RecState.Paused, elapsed, levels, lines, partial, note, engine)
}

/** Recording: REC and the time, a waveform of the voice, and the live text under it. */
@Composable
fun RecordScreen(ui: RecordingUi, onPause: () -> Unit, onResume: () -> Unit, onStop: () -> Unit) {
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    val list = rememberLazyListState()
    val rows = ui.lines.size + if (ui.partial.isNotEmpty()) 1 else 0
    LaunchedEffect(rows, ui.partial.length / 40) {
        if (rows > 0) list.animateScrollToItem(rows - 1)
    }

    Column(modifier = Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp)) {
        Row(modifier = Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                val mark = if (ui.paused) dim else RecRed
                Box(Modifier.size(10.dp).clip(CircleShape).background(mark))
                Spacer(Modifier.width(8.dp))
                Text(if (ui.paused) "PAUSED" else "REC", style = Mono.badge, color = mark)
            }
            Text(clock(ui.elapsedMs), style = Mono.clock)
            Text(
                ui.engine?.let { "live text $it" } ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = dim,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
        }

        Waveform(ui.levels, ui.paused, Modifier.padding(top = 16.dp))

        ui.note?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = Amber, modifier = Modifier.padding(top = 10.dp))
        }

        LazyColumn(
            state = list,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (rows == 0) {
                item {
                    Text(
                        if (ui.engine != null) "Listening… words appear here as they're heard." else "Recording.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = dim
                    )
                }
            }
            items(ui.lines) { LineRow(it.atMs, it.text, settled = true) }
            if (ui.partial.isNotEmpty()) item { LineRow(null, ui.partial, settled = false) }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = if (ui.paused) onResume else onPause,
                modifier = Modifier.size(56.dp).clip(CircleShape).background(Raised)
            ) {
                Icon(
                    if (ui.paused) Icons.Filled.Mic else Icons.Filled.Pause,
                    contentDescription = if (ui.paused) "Resume recording" else "Pause recording"
                )
            }
            IconButton(onClick = onStop, modifier = Modifier.size(76.dp).clip(CircleShape).background(RecRed)) {
                Icon(Icons.Filled.Stop, contentDescription = "Stop recording", tint = Color.White, modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.size(56.dp))       // keeps Stop centred
        }
    }
}

/** The voice as bars, newest on the right, scrolling left as it records. */
@Composable
private fun Waveform(levels: List<Float>, paused: Boolean, modifier: Modifier = Modifier) {
    val color = if (paused) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Raised)
    ) {
        val bar = 3.dp.toPx()
        val step = bar + 2.dp.toPx()
        val fits = ((size.width - 12.dp.toPx()) / step).toInt()
        val recent = levels.takeLast(fits)
        val left = size.width - 6.dp.toPx() - recent.size * step
        recent.forEachIndexed { i, v ->
            val h = maxOf(2.dp.toPx(), v * size.height * 0.85f)
            drawRoundRect(
                color = color.copy(alpha = 0.35f + 0.65f * (i + 1) / recent.size),
                topLeft = Offset(left + i * step, (size.height - h) / 2),
                size = Size(bar, h),
                cornerRadius = CornerRadius(bar / 2)
            )
        }
    }
}

/** A line of text, with when it began; the line still being heard is dimmed. */
@Composable
private fun LineRow(atMs: Long?, text: String, settled: Boolean) {
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Row {
        Text(atMs?.let { clock(it) } ?: "", style = Mono.stamp, color = dim, modifier = Modifier.width(52.dp).alignByBaseline())
        Text(
            if (settled) text else "$text ▍",
            style = MaterialTheme.typography.bodyLarge,
            color = if (settled) MaterialTheme.colorScheme.onSurface else dim,
            modifier = Modifier.alignByBaseline()
        )
    }
}

/** A finished recording: its transcript, and ways to send it on. Nothing is kept past the next one. */
@Composable
fun RecordingResultScreen(recording: Recording, onClose: () -> Unit, onRecordAgain: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val started = Date(recording.startedAt)
    val stamp = SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(started)
    val title = SimpleDateFormat("EEE d MMM · HH:mm", Locale.getDefault()).format(started)
    val count = if (recording.lines.size == 1) "1 line" else "${recording.lines.size} lines"

    val transcribed = when {
        recording.lines.isNotEmpty() -> "$count transcribed"
        recording.engine == null -> "no live text"
        else -> "nothing transcribed"
    }

    // A hand-off, not a place to read it: what was made, and where to send it.
    Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
        IconButton(onClick = onClose, modifier = Modifier.padding(4.dp)) {
            Icon(Icons.Filled.Close, contentDescription = "Discard recording")
        }
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
        ) {
            Text("Recorded", style = MaterialTheme.typography.headlineSmall)
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                "${duration(recording.durationMs)} · $transcribed",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Send it where it belongs. Capture keeps it only until the next recording.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { ImageSaver.shareFile(context, recording.audio, "audio/mp4", "$stamp.m4a") },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Share audio") }
            if (recording.lines.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val file = File(context.cacheDir, "record/transcript.txt")
                            file.writeText(recording.transcriptDocument(title))
                            ImageSaver.shareFile(context, file, "text/plain", "$stamp.txt")
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Share transcript") }
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(recording.transcript()))
                            Toast.makeText(context, "Transcript copied", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Copy text") }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onRecordAgain, modifier = Modifier.weight(1f)) { Text("Record again") }
                TextButton(onClick = onClose, modifier = Modifier.weight(1f)) { Text("Done") }
            }
        }
    }
}

package com.scanner.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.RadioButton
import androidx.compose.material3.TextButton
import com.scanner.app.calendar.CalendarHealth
import com.scanner.app.record.Availability
import com.scanner.app.record.LanguageCheck
import com.scanner.app.record.LiveLanguage
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.runtime.saveable.rememberSaveable

@Composable
fun SettingsScreen(
    extractDates: Boolean,
    onToggleExtractDates: (Boolean) -> Unit,
    calendar: CalendarUiState,
    onConnectCalendar: (Boolean) -> Unit,
    onSaveCalendarConfig: (String, String) -> Unit,
    liveLanguage: LiveLanguage,
    languageChecks: Map<LiveLanguage, LanguageCheck>,
    onSelectLanguage: (LiveLanguage) -> Unit,
    onDownloadLanguage: (LiveLanguage) -> Unit,
    onClose: () -> Unit
) {
    // One tab per kind of capture, so each shows only its own settings.
    var tab by rememberSaveable { mutableStateOf(0) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .systemBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Text(text = "Settings", color = Color.White, fontSize = 20.sp)
        }

        TabRow(selectedTabIndex = tab, containerColor = Color.Black, contentColor = Color.White) {
            listOf("Scan", "Record").forEachIndexed { i, title ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(title) })
            }
        }

        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
            if (tab == 0) ScanSettings(extractDates, onToggleExtractDates, calendar, onConnectCalendar, onSaveCalendarConfig)
            else LiveTextSection(liveLanguage, languageChecks, onSelectLanguage, onDownloadLanguage)
        }
    }
}

@Composable
private fun ScanSettings(
    extractDates: Boolean,
    onToggleExtractDates: (Boolean) -> Unit,
    calendar: CalendarUiState,
    onConnectCalendar: (Boolean) -> Unit,
    onSaveCalendarConfig: (String, String) -> Unit
) {
    Column {
        SettingRow(
            title = "Extract Dates (Beta)",
            subtitle = "Automatically read the document's date on-device after each scan. " +
                "The first run downloads a small model.",
            checked = extractDates,
            onCheckedChange = onToggleExtractDates
        )

        SettingRow(
            title = "Connect to calendar (Beta)",
            subtitle = "Upload a scan to your home calendar on its date. Needs the home " +
                "server reachable and an API token (generate one in the dashboard).",
            checked = calendar.enabled,
            onCheckedChange = onConnectCalendar
        )

        if (calendar.enabled) {
            CalendarConfig(
                calendar = calendar,
                onSave = onSaveCalendarConfig
            )
        }
    }
}

/** Which language recordings are transcribed in, and whether this phone can do it offline. */
@Composable
private fun LiveTextSection(
    selected: LiveLanguage,
    checks: Map<LiveLanguage, LanguageCheck>,
    onSelect: (LiveLanguage) -> Unit,
    onDownload: (LiveLanguage) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Text(
            text = "Live text language",
            color = Color.White,
            fontSize = 16.sp,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Text(
            text = "Recordings are transcribed as they're made, by this phone's speech recogniser.",
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        LiveLanguage.entries.forEach { language ->
            val check = checks[language]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = language == selected, onClick = { onSelect(language) })
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = language == selected, onClick = { onSelect(language) })
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = language.label, color = Color.White, fontSize = 15.sp)
                    Text(
                        text = check?.availability?.text ?: "Checking…",
                        color = if (check?.availability == Availability.OnPhone) Color(0xFF00E0B0) else Color.White.copy(alpha = 0.6f),
                        fontSize = 12.sp
                    )
                }
                if (check?.availability == Availability.CanDownload) {
                    TextButton(onClick = { onDownload(language) }) { Text("Download") }
                }
            }
        }
    }
}

@Composable
private fun SettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = Color.White, fontSize = 16.sp)
            Text(
                text = subtitle,
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 13.sp
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun CalendarConfig(
    calendar: CalendarUiState,
    onSave: (String, String) -> Unit
) {
    var url by remember { mutableStateOf(calendar.baseUrl) }
    var token by remember { mutableStateOf(calendar.token) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("Server URL") },
            placeholder = { Text("https://pi.your-tailnet.ts.net") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = token,
            onValueChange = { token = it },
            label = { Text("API token") },
            singleLine = true,
            visualTransformation = if (token.isEmpty()) VisualTransformation.None else PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { onSave(url, token) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Save & check connection") }

        val (statusText, statusColor) = when (calendar.health) {
            CalendarHealth.Up -> "Connected" to Color(0xFF00E0B0)
            CalendarHealth.Down -> "Can't reach the server — check the URL and that it's running." to Color(0xFFFF8A80)
            null -> "Checking…" to Color.White.copy(alpha = 0.7f)
        }
        Text(text = statusText, color = statusColor, fontSize = 13.sp)
    }
}

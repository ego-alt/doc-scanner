package com.scanner.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.scanner.app.calendar.CalendarHealth
import com.scanner.app.record.Availability
import com.scanner.app.record.LanguageCheck
import com.scanner.app.record.LiveLanguage

/** The tabs: one per kind of capture, and the home server they all reach. */
enum class SettingsTab(val title: String) { Scan("Scan"), Record("Record"), Server("Server") }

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
    onClose: () -> Unit,
    initialTab: SettingsTab = SettingsTab.Scan
) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab.ordinal) }
    BackHandler(onBack = onClose)
    // Opaque: Settings is drawn over the home screen, not instead of it.
    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text("Settings", style = MaterialTheme.typography.titleLarge)
        }

        TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {
            SettingsTab.entries.forEach { t ->
                Tab(
                    selected = tab == t.ordinal,
                    onClick = { tab = t.ordinal },
                    text = { Text(t.title) },
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)
        ) {
            when (SettingsTab.entries[tab]) {
                SettingsTab.Scan -> ScanSettings(extractDates, onToggleExtractDates, calendar.enabled, onConnectCalendar)
                SettingsTab.Record -> RecordSettings(liveLanguage, languageChecks, onSelectLanguage, onDownloadLanguage)
                SettingsTab.Server -> ServerSettings(calendar, onSaveCalendarConfig)
            }
        }
    }
}

@Composable
private fun ScanSettings(
    extractDates: Boolean,
    onToggleExtractDates: (Boolean) -> Unit,
    calendarEnabled: Boolean,
    onConnectCalendar: (Boolean) -> Unit
) {
    SettingRow(
        title = "Extract dates",
        subtitle = "Read the document's date on the phone after each scan. The first run downloads a small model.",
        checked = extractDates,
        onCheckedChange = onToggleExtractDates
    )
    SettingRow(
        title = "Connect to calendar",
        subtitle = "Offer to upload a scan to your home calendar, on its date. Uses the server set under Server.",
        checked = calendarEnabled,
        onCheckedChange = onConnectCalendar
    )
}

/** Which language recordings are transcribed in, and whether this phone can do it offline. */
@Composable
private fun RecordSettings(
    selected: LiveLanguage,
    checks: Map<LiveLanguage, LanguageCheck>,
    onSelect: (LiveLanguage) -> Unit,
    onDownload: (LiveLanguage) -> Unit
) {
    Heading(
        title = "Live text language",
        subtitle = "Recordings are transcribed as they're made, by this phone's own speech recogniser."
    )
    LiveLanguage.entries.forEach { language ->
        val availability = checks[language]?.availability
        val isSelected = language == selected
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(language) })
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            RadioButton(selected = isSelected, onClick = null)   // the whole row selects
            Column(modifier = Modifier.weight(1f)) {
                Text(language.label, style = MaterialTheme.typography.titleMedium)
                Text(
                    availability?.text ?: "Checking…",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (availability == Availability.OnPhone) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (availability == Availability.CanDownload) {
                TextButton(onClick = { onDownload(language) }) { Text("Download") }
            }
        }
    }
}

@Composable
private fun Heading(title: String, subtitle: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SettingRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)   // the whole row toggles
    }
}

/** The home stack this phone talks to: for updates, calendar uploads and (later) recordings. */
@Composable
private fun ServerSettings(calendar: CalendarUiState, onSave: (String, String) -> Unit) {
    Heading(
        title = "Home server",
        subtitle = "Where updates come from, and where scans go. The token is a dashboard API token (Settings → API tokens)."
    )
    ServerConfig(calendar, onSave)
}

@Composable
private fun ServerConfig(calendar: CalendarUiState, onSave: (String, String) -> Unit) {
    var url by remember { mutableStateOf(calendar.baseUrl) }
    var token by remember { mutableStateOf(calendar.token) }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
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
        Button(onClick = { onSave(url, token) }, modifier = Modifier.fillMaxWidth()) { Text("Save and check connection") }

        val (status, color) = when {
            calendar.baseUrl.isBlank() -> "Not set" to MaterialTheme.colorScheme.onSurfaceVariant
            calendar.health == CalendarHealth.Up -> "Connected" to MaterialTheme.colorScheme.primary
            calendar.health == CalendarHealth.Down -> "Can't reach the server. Check the URL, and that it's running." to MaterialTheme.colorScheme.error
            else -> "Checking…" to MaterialTheme.colorScheme.onSurfaceVariant
        }
        Text(status, style = MaterialTheme.typography.bodySmall, color = color)
    }
}

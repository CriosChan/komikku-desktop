package komikku.desktop.ui.screens.browse

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import komikku.desktop.ui.components.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.preference.DialogPreference
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceScreen
import androidx.preference.TwoStatePreference
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.sourcePreferences
import komikku.desktop.AppContainer
import komikku.desktop.ui.components.BackButton
import komikku.desktop.ui.components.EmptyScreen
import komikku.desktop.ui.nav.LocalNavigator
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourcePreferencesScreen(sourceId: Long) {
    val navigator = LocalNavigator.current
    val source = AppContainer.sourceManager.get(sourceId) as? ConfigurableSource
    // bump to re-read values after a change
    var version by remember { mutableIntStateOf(0) }
    val screen =
        remember(sourceId) {
            source?.let { src ->
                runCatching {
                    PreferenceScreen(Injekt.get<android.app.Application>()).also {
                        it.sharedPreferences = src.sourcePreferences()
                        src.setupPreferenceScreen(it)
                    }
                }.getOrNull()
            }
        }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(source?.toString() ?: "Source") },
                navigationIcon = { BackButton { navigator.pop() } },
            )
        },
    ) { padding ->
        if (screen == null) {
            EmptyScreen("Cette source n'a pas de paramètres.", Modifier.padding(padding).fillMaxSize())
            return@Scaffold
        }
        androidx.compose.runtime.key(version) {
            LazyColumn(Modifier.padding(padding).fillMaxSize()) {
                items(screen.preferences.filter { it.visible }) { pref ->
                    PreferenceRow(pref) { version++ }
                }
            }
        }
    }
}

@Composable
private fun PreferenceRow(
    pref: Preference,
    onChanged: () -> Unit,
) {
    var dialog by remember { mutableStateOf(false) }
    val enabled = pref.isEnabled
    fun save(value: Any) {
        if (pref.callChangeListener(value)) {
            pref.saveNewValue(value)
            onChanged()
        }
    }
    val current = runCatching { pref.currentValue }.getOrNull()
    val summary =
        when (pref) {
            is TwoStatePreference -> pref.summary
            is ListPreference -> {
                val idx = pref.entryValues?.indexOfFirst { it.toString() == current?.toString() } ?: -1
                pref.summary?.toString()?.replace("%s", pref.entries?.getOrNull(idx)?.toString() ?: "")
                    ?: pref.entries?.getOrNull(idx)
            }
            else -> pref.summary
        }?.toString()

    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .clickable(enabled = enabled) {
                when (pref) {
                    is TwoStatePreference -> save(!(current as? Boolean ?: false))
                    is DialogPreference, is ListPreference -> dialog = true
                    else -> pref.onPreferenceClickListener?.onPreferenceClick(pref)
                }
            }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(pref.title?.toString().orEmpty(), style = MaterialTheme.typography.bodyLarge)
            if (!summary.isNullOrBlank()) {
                Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (pref is TwoStatePreference) {
            Switch(current as? Boolean ?: false, onCheckedChange = { save(it) }, enabled = enabled)
        }
    }

    if (!dialog) return
    when (pref) {
        is ListPreference -> {
            AlertDialog(
                onDismissRequest = { dialog = false },
                title = { Text(pref.title?.toString().orEmpty()) },
                confirmButton = { TextButton(onClick = { dialog = false }) { Text("Annuler") } },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        pref.entries.orEmpty().forEachIndexed { i, entry ->
                            val value = pref.entryValues[i].toString()
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    save(value)
                                    dialog = false
                                },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(current?.toString() == value, onClick = {
                                    save(value)
                                    dialog = false
                                })
                                Text(entry.toString())
                            }
                        }
                    }
                },
            )
        }
        is MultiSelectListPreference -> {
            @Suppress("UNCHECKED_CAST")
            var selected by remember { mutableStateOf((current as? Set<String>).orEmpty()) }
            AlertDialog(
                onDismissRequest = { dialog = false },
                title = { Text(pref.title?.toString().orEmpty()) },
                confirmButton = {
                    TextButton(onClick = {
                        save(selected)
                        dialog = false
                    }) { Text("OK") }
                },
                dismissButton = { TextButton(onClick = { dialog = false }) { Text("Annuler") } },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        pref.entries.orEmpty().forEachIndexed { i, entry ->
                            val value = pref.entryValues[i].toString()
                            Row(
                                Modifier.fillMaxWidth().clickable { selected = if (value in selected) selected - value else selected + value },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(value in selected, onCheckedChange = { selected = if (it) selected + value else selected - value })
                                Text(entry.toString())
                            }
                        }
                    }
                },
            )
        }
        is EditTextPreference -> {
            var text by remember { mutableStateOf(current?.toString().orEmpty()) }
            AlertDialog(
                onDismissRequest = { dialog = false },
                title = { Text(pref.dialogTitle?.toString() ?: pref.title?.toString().orEmpty()) },
                text = {
                    Column {
                        pref.dialogMessage?.let { Text(it.toString(), Modifier.padding(bottom = 8.dp)) }
                        OutlinedTextField(text, { text = it }, modifier = Modifier.fillMaxWidth())
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        save(text)
                        dialog = false
                    }) { Text("OK") }
                },
                dismissButton = { TextButton(onClick = { dialog = false }) { Text("Annuler") } },
            )
        }
        else -> dialog = false
    }
}

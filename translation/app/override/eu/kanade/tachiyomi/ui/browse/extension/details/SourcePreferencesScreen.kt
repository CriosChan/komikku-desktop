package eu.kanade.tachiyomi.ui.browse.extension.details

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.core.util.ifSourcesLoaded
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.Screen
import eu.kanade.presentation.util.formattedMessage
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.sourcePreferences
import eu.kanade.tachiyomi.util.system.toast
import exh.log.xLogE
import exh.source.EnhancedHttpSource
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.LoadingScreen
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

// Desktop version: the Android screen hosts a PreferenceFragmentCompat; here the extension's PreferenceScreen
// (android-compat's data-only androidx.preference) is rendered with Compose.
class SourcePreferencesScreen(val sourceId: Long) : Screen() {

    @Composable
    override fun Content() {
        if (!ifSourcesLoaded()) {
            LoadingScreen()
            return
        }

        val navigator = LocalNavigator.currentOrThrow
        val sourceManager = Injekt.get<SourceManager>()
        val source = remember(sourceId) {
            sourceManager.getOrStub(sourceId).let { source ->
                if (source is EnhancedHttpSource) {
                    if (source.enhancedSource is ConfigurableSource) source.source() else source.originalSource
                } else {
                    source
                }
            }
        }
        var version by remember { mutableIntStateOf(0) }
        val screen = remember(sourceId) {
            (source as? ConfigurableSource)?.let { src ->
                val context = Injekt.get<android.app.Application>()
                runCatching {
                    PreferenceScreen(context).also {
                        it.sharedPreferences = src.sourcePreferences()
                        src.setupPreferenceScreen(it)
                    }
                }.onFailure { e ->
                    // Like Komikku: an extension that fails to build its settings shows its error instead
                    xLogE("Failed to set up the settings of ${src.name} (${src.lang}, ${src.id})", e)
                    context.toast(with(context) { e.formattedMessage })
                }.getOrNull()
            }
        }

        Scaffold(
            topBar = {
                AppBar(
                    title = sourceManager.getOrStub(sourceId).toString(),
                    navigateUp = navigator::pop,
                    scrollBehavior = it,
                )
            },
        ) { contentPadding ->
            if (screen == null) {
                EmptyScreen(message = source.toString(), modifier = Modifier.padding(contentPadding))
                return@Scaffold
            }
            key(version) {
                LazyColumn(Modifier.padding(contentPadding).fillMaxSize()) {
                    items(screen.preferences.filter { it.visible }) { pref ->
                        PreferenceRow(pref) { version++ }
                    }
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
                confirmButton = { TextButton(onClick = { dialog = false }) { Text(stringResource(MR.strings.action_cancel)) } },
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
                    }) { Text(stringResource(MR.strings.action_ok)) }
                },
                dismissButton = { TextButton(onClick = { dialog = false }) { Text(stringResource(MR.strings.action_cancel)) } },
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
                    }) { Text(stringResource(MR.strings.action_ok)) }
                },
                dismissButton = { TextButton(onClick = { dialog = false }) { Text(stringResource(MR.strings.action_cancel)) } },
            )
        }
        else -> dialog = false
    }
}

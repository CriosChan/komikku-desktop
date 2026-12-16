package komikku.desktop.ui.screens.browse

import komikku.desktop.ui.components.textFieldNavigation
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.PushPin
import komikku.desktop.ui.components.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.ConfigurableSource
import komikku.desktop.AppContainer
import komikku.desktop.core.extension.AvailableExtension
import komikku.desktop.core.extension.InstallStep
import komikku.desktop.core.extension.InstalledExtension
import komikku.desktop.ui.components.AppMessages
import komikku.desktop.ui.components.Badge
import komikku.desktop.ui.components.EmptyScreen
import komikku.desktop.ui.components.LocalWindowActions
import komikku.desktop.ui.components.SectionHeader
import komikku.desktop.ui.components.SmallProgress
import komikku.desktop.ui.components.TooltipIconButton
import komikku.desktop.ui.nav.LocalNavigator
import komikku.desktop.ui.nav.Route
import kotlinx.coroutines.launch
import java.util.Locale

fun languageName(code: String): String =
    when (code) {
        "all" -> "Multilingue"
        "other" -> "Autre"
        "" -> "Autre"
        else -> Locale.forLanguageTag(code).getDisplayName(Locale.FRENCH).replaceFirstChar { it.uppercase() }.ifBlank { code }
    }

@Composable
fun ExtensionIcon(
    pkgName: String?,
    iconUrl: String?,
    modifier: Modifier = Modifier.size(40.dp),
) {
    val local = pkgName?.let { AppContainer.extensionManager.iconFile(it) }?.takeIf { it.exists() }
    val model: Any? = local ?: iconUrl
    Box(modifier.clip(RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
        if (model != null) {
            AsyncImage(model = model, contentDescription = null, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Icons.Outlined.Extension, null)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowseScreen() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val installed by AppContainer.extensionManager.installed.collectAsState()
    val updates = installed.count { it.hasUpdate }
    var showLanguages by remember { mutableStateOf(false) }
    val window = LocalWindowActions.current

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("Parcourir") },
                    actions = {
                        TooltipIconButton(Icons.Default.Translate, "Langues") { showLanguages = true }
                        if (tab == 1) {
                            TooltipIconButton(Icons.Default.FileOpen, "Installer depuis un fichier (.apk/.jar)") {
                                window.pickFile("Choisir une extension", listOf("apk", "jar")) {
                                    AppContainer.extensionManager.installFromFile(it)
                                    AppMessages.show("Installation de ${it.name}…")
                                }
                            }
                        }
                    },
                )
                PrimaryTabRow(selectedTabIndex = tab) {
                    Tab(tab == 0, onClick = { tab = 0 }, text = { Text("Sources") })
                    Tab(tab == 1, onClick = { tab = 1 }, text = { Text(if (updates > 0) "Extensions ($updates)" else "Extensions") })
                    Tab(tab == 2, onClick = { tab = 2 }, text = { Text("Dépôts") })
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                0 -> SourcesTab(onGoToExtensions = { tab = 1 })
                1 -> ExtensionsTab(onGoToRepos = { tab = 2 })
                else -> ReposTab()
            }
        }
    }
    if (showLanguages) LanguagesDialog { showLanguages = false }
}

@Composable
private fun SourcesTab(onGoToExtensions: () -> Unit) {
    val navigator = LocalNavigator.current
    val prefs = AppContainer.prefs
    val sources by AppContainer.sourceManager.catalogueSources.collectAsState()
    val ready by AppContainer.extensionManager.ready.collectAsState()
    val langs by prefs.enabledLanguages.flow.collectAsState()
    val pinned by prefs.pinnedSources.flow.collectAsState()
    val disabled by prefs.disabledSources.flow.collectAsState()
    val lastUsed by prefs.lastUsedSource.flow.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Recherche globale…") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true,
            modifier =
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).textFieldNavigation().onKeyEvent {
                    if (it.key == Key.Enter && query.isNotBlank()) {
                        navigator.push(Route.GlobalSearch(query.trim()))
                        true
                    } else {
                        false
                    }
                },
        )
        if (!ready) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        val visible = sources.filter { (it.lang in langs || it.lang.isEmpty()) && it.id.toString() !in disabled }
        if (visible.isEmpty() && ready) {
            EmptyScreen("Aucune source.\nInstallez des extensions depuis l'onglet Extensions.") {
                Button(onClick = onGoToExtensions) { Text("Extensions") }
            }
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize()) {
            val last = visible.find { it.id == lastUsed }
            if (last != null) {
                item { SectionHeader("Dernière utilisée") }
                item(key = "last-${last.id}") { SourceRow(last, pinned) }
            }
            val pinnedSources = visible.filter { it.id.toString() in pinned }
            if (pinnedSources.isNotEmpty()) {
                item { SectionHeader("Épinglées") }
                items(pinnedSources, key = { "pin-${it.id}" }) { SourceRow(it, pinned) }
            }
            visible.groupBy { it.lang }.toSortedMap(compareBy({ it != "all" }, { languageName(it) })).forEach { (lang, list) ->
                item(key = "lang-$lang") { SectionHeader(languageName(lang)) }
                items(list, key = { "src-${it.id}" }) { SourceRow(it, pinned) }
            }
        }
    }
}

@Composable
private fun SourceRow(
    source: CatalogueSource,
    pinned: Set<String>,
) {
    val navigator = LocalNavigator.current
    val prefs = AppContainer.prefs
    val pkg = AppContainer.sourceManager.packageOf(source.id)
    val isPinned = source.id.toString() in pinned
    Row(
        Modifier
            .fillMaxWidth()
            .clickable {
                prefs.lastUsedSource.set(source.id)
                navigator.push(Route.BrowseSource(source.id))
            }.padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ExtensionIcon(pkg, null)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(source.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(languageName(source.lang), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (source.supportsLatest) {
            TextButton(onClick = {
                prefs.lastUsedSource.set(source.id)
                navigator.push(Route.BrowseSource(source.id, Route.BrowseSource.Listing.Latest))
            }) { Text("Récents") }
        }
        if (source is ConfigurableSource) {
            TooltipIconButton(Icons.Default.Settings, "Paramètres de la source") { navigator.push(Route.SourcePreferences(source.id)) }
        }
        TooltipIconButton(if (isPinned) Icons.Default.PushPin else Icons.Outlined.PushPin, if (isPinned) "Désépingler" else "Épingler") {
            prefs.pinnedSources.set(if (isPinned) pinned - source.id.toString() else pinned + source.id.toString())
        }
    }
}

@Composable
private fun ExtensionsTab(onGoToRepos: () -> Unit) {
    val em = AppContainer.extensionManager
    val installed by em.installed.collectAsState()
    val untrusted by em.untrusted.collectAsState()
    val available by em.available.collectAsState()
    val steps by em.installSteps.collectAsState()
    val refreshing by em.isRefreshing.collectAsState()
    val stores by em.stores.collectAsState()
    val error by em.lastError.collectAsState()
    val langs by AppContainer.prefs.enabledLanguages.flow.collectAsState()
    val showNsfw by AppContainer.prefs.showNsfwSources.flow.collectAsState()
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(error) {
        error?.let {
            AppMessages.show(it)
            em.clearError()
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Filtrer les extensions…") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            TooltipIconButton(Icons.Default.Refresh, "Rafraîchir la liste", enabled = !refreshing) { scope.launch { em.refreshAvailable() } }
            if (installed.any { it.hasUpdate }) {
                FilledTonalButton(onClick = { em.updateAll() }) { Text("Tout mettre à jour") }
            }
        }
        if (refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (stores.isEmpty() && installed.isEmpty()) {
            EmptyScreen(
                "Aucun dépôt d'extensions.\nAjoutez un dépôt compatible Mihon (index.min.json) pour installer des extensions.",
            ) { Button(onClick = onGoToRepos) { Text("Ajouter un dépôt") } }
            return@Column
        }
        fun matches(
            name: String,
            pkg: String,
        ) = query.isBlank() || name.contains(query, true) || pkg.contains(query, true)

        val installedPkgs = installed.map { it.info.pkgName }.toSet() + untrusted.map { it.pkgName }
        LazyColumn(Modifier.fillMaxSize()) {
            if (untrusted.isNotEmpty()) {
                item { SectionHeader("Non fiables") }
                items(untrusted.filter { matches(it.name, it.pkgName) }, key = { "u-" + it.pkgName }) { info ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        ExtensionIcon(info.pkgName, info.iconUrl)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(info.name)
                            Text("${info.versionName} • signature inconnue", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        OutlinedButton(onClick = { em.uninstall(info.pkgName) }) { Text("Désinstaller") }
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { em.trust(info) }) { Text("Faire confiance") }
                    }
                }
            }
            val withUpdates = installed.filter { it.hasUpdate && matches(it.info.name, it.info.pkgName) }
            if (withUpdates.isNotEmpty()) {
                item { SectionHeader("Mises à jour disponibles") }
                items(withUpdates, key = { "up-" + it.info.pkgName }) { InstalledRow(it, steps[it.info.pkgName]) }
            }
            val inst = installed.filter { !it.hasUpdate && matches(it.info.name, it.info.pkgName) }
            if (inst.isNotEmpty()) {
                item { SectionHeader("Installées (${installed.size})") }
                items(inst, key = { "in-" + it.info.pkgName }) { InstalledRow(it, steps[it.info.pkgName]) }
            }
            val avail =
                available.filter {
                    it.pkgName !in installedPkgs &&
                        (it.lang in langs) &&
                        (showNsfw || !it.isNsfw) &&
                        matches(it.name, it.pkgName)
                }
            avail.groupBy { it.lang }.toSortedMap(compareBy({ it != "all" }, { languageName(it) })).forEach { (lang, list) ->
                item(key = "al-$lang") { SectionHeader(languageName(lang) + " (${list.size})") }
                items(list, key = { "av-" + it.pkgName }) { AvailableRow(it, steps[it.pkgName]) }
            }
        }
    }
}

@Composable
private fun InstalledRow(
    ext: InstalledExtension,
    step: InstallStep?,
) {
    val em = AppContainer.extensionManager
    val navigator = LocalNavigator.current
    var confirmUninstall by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        ExtensionIcon(ext.info.pkgName, ext.info.iconUrl)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(ext.info.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (ext.info.isNsfw) Badge("18+", MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError)
                if (ext.isObsolete) Badge("Obsolète", MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError)
            }
            Text(
                "${languageName(ext.info.lang)} • v${ext.info.versionName} • ${ext.sources.size} source(s)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (ext.loadError != null) {
                Text("Erreur de chargement : ${ext.loadError}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 2)
            }
        }
        if (step != null) {
            StepIndicator(step)
        } else {
            val configurable = ext.sources.filterIsInstance<ConfigurableSource>()
            if (configurable.isNotEmpty()) {
                TooltipIconButton(Icons.Default.Settings, "Paramètres") { navigator.push(Route.SourcePreferences(configurable.first().id)) }
            }
            if (ext.hasUpdate) {
                Button(onClick = { em.update(ext.info.pkgName) }) { Text("Mettre à jour") }
                Spacer(Modifier.width(8.dp))
            }
            TooltipIconButton(Icons.Default.Delete, "Désinstaller") { confirmUninstall = true }
        }
    }
    if (confirmUninstall) {
        AlertDialog(
            onDismissRequest = { confirmUninstall = false },
            title = { Text("Désinstaller ${ext.info.name} ?") },
            text = { Text("Les séries de votre bibliothèque provenant de cette extension restent enregistrées.") },
            confirmButton = {
                TextButton(onClick = {
                    em.uninstall(ext.info.pkgName)
                    confirmUninstall = false
                }) { Text("Désinstaller") }
            },
            dismissButton = { TextButton(onClick = { confirmUninstall = false }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun AvailableRow(
    ext: AvailableExtension,
    step: InstallStep?,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        ExtensionIcon(null, ext.iconUrl)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(ext.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (ext.isNsfw) Badge("18+", MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError)
            }
            Text(
                "${languageName(ext.lang)} • v${ext.versionName} • ${ext.storeName}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (step != null) {
            StepIndicator(step)
        } else {
            OutlinedButton(onClick = { AppContainer.extensionManager.install(ext) }) { Text("Installer") }
        }
    }
}

@Composable
private fun StepIndicator(step: InstallStep) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (step != InstallStep.Installed && step != InstallStep.Error) SmallProgress()
        Spacer(Modifier.width(8.dp))
        Text(
            when (step) {
                InstallStep.Pending -> "En attente"
                InstallStep.Downloading -> "Téléchargement"
                InstallStep.Converting -> "Conversion"
                InstallStep.Loading -> "Chargement"
                InstallStep.Installed -> "Installée"
                InstallStep.Error -> "Erreur"
            },
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun ReposTab() {
    val em = AppContainer.extensionManager
    val stores by em.stores.collectAsState()
    val error by em.lastError.collectAsState()
    var url by remember { mutableStateOf("") }
    LaunchedEffect(error) {
        error?.let {
            AppMessages.show(it)
            em.clearError()
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(
            "Les extensions Mihon/Tachiyomi sont distribuées par des dépôts tiers. Collez l'URL d'un dépôt " +
                "(fichier index.min.json, repo.json ou index.pb).",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.size(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                url,
                { url = it },
                placeholder = { Text("https://…/index.min.json") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = {
                if (url.isNotBlank()) {
                    em.addStore(url.trim())
                    url = ""
                    AppMessages.show("Ajout du dépôt…")
                }
            }) {
                Icon(Icons.Default.Add, null)
                Text("Ajouter")
            }
        }
        Spacer(Modifier.size(16.dp))
        if (stores.isEmpty()) {
            Text("Aucun dépôt configuré.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        stores.forEach { store ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(store.name, style = MaterialTheme.typography.titleSmall)
                    Text(store.indexUrl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Empreinte : ${store.signingKey.take(16)}…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TooltipIconButton(Icons.Default.Delete, "Supprimer le dépôt") { em.removeStore(store) }
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun LanguagesDialog(onDismiss: () -> Unit) {
    val prefs = AppContainer.prefs
    val enabled by prefs.enabledLanguages.flow.collectAsState()
    val available by AppContainer.extensionManager.available.collectAsState()
    val sources by AppContainer.sourceManager.catalogueSources.collectAsState()
    val all = (available.map { it.lang } + sources.map { it.lang } + enabled).filter { it.isNotBlank() }.toSortedSet(compareBy({ it != "all" }, { languageName(it) }))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Langues") },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val nsfw by prefs.showNsfwSources.flow.collectAsState()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(nsfw, onCheckedChange = { prefs.showNsfwSources.set(it) })
                    Text("Afficher les extensions 18+")
                }
                HorizontalDivider()
                all.forEach { lang ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            prefs.enabledLanguages.set(if (lang in enabled) enabled - lang else enabled + lang)
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(lang in enabled, onCheckedChange = { prefs.enabledLanguages.set(if (it) enabled + lang else enabled - lang) })
                        Text("${languageName(lang)} ($lang)")
                    }
                }
            }
        },
    )
}

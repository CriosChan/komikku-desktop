package komikku.desktop.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import komikku.desktop.ui.components.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import komikku.desktop.AppContainer
import komikku.desktop.data.Category
import komikku.desktop.prefs.AppTheme
import komikku.desktop.prefs.ImageScale
import komikku.desktop.prefs.Preference
import komikku.desktop.prefs.ReadingMode
import komikku.desktop.prefs.ThemeMode
import komikku.desktop.ui.components.AppMessages
import komikku.desktop.ui.components.BackButton
import komikku.desktop.ui.components.LocalWindowActions
import komikku.desktop.ui.components.SectionHeader
import komikku.desktop.ui.components.formatBytes
import komikku.desktop.ui.components.relativeDate
import komikku.desktop.ui.nav.LocalNavigator
import komikku.desktop.ui.nav.Route
import komikku.desktop.ui.nav.SettingsSection
import komikku.desktop.ui.screens.library.SwitchRow
import komikku.desktop.ui.screens.reader.EnumDropdown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(initial: SettingsSection?) {
    val navigator = LocalNavigator.current
    var section by remember { mutableStateOf(initial ?: SettingsSection.Appearance) }
    Scaffold(topBar = { TopAppBar(title = { Text("Paramètres") }, navigationIcon = { BackButton { navigator.pop() } }) }) { padding ->
        Row(Modifier.padding(padding).fillMaxSize()) {
            Column(Modifier.width(240.dp).fillMaxHeight().verticalScroll(rememberScrollState())) {
                SettingsSection.entries.forEach { s ->
                    val selected = s == section
                    Text(
                        s.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                .background(
                                    if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                                    MaterialTheme.shapes.extraLarge,
                                ).clickable { section = s }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
            VerticalDivider()
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 8.dp)
                    .widthIn(max = 760.dp),
            ) {
                when (section) {
                    SettingsSection.Appearance -> AppearanceSettings()
                    SettingsSection.Library -> LibrarySettings()
                    SettingsSection.Reader -> ReaderSettings()
                    SettingsSection.Downloads -> DownloadSettings()
                    SettingsSection.Browse -> BrowseSettings()
                    SettingsSection.Network -> NetworkSettings()
                    SettingsSection.Tracking -> komikku.desktop.ui.screens.track.TrackingSettings()
                    SettingsSection.Sync -> komikku.desktop.ui.screens.track.SyncSettings()
                    SettingsSection.Backup -> BackupSettings()
                    SettingsSection.Data -> DataSettings()
                }
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

// ---------------------------------------------------------------- helpers

@Composable
internal fun <T> ChoicePref(
    label: String,
    pref: Preference<T>,
    options: List<T>,
    name: (T) -> String,
) {
    val value by pref.flow.collectAsState()
    EnumDropdown(label, value, options, name, Modifier.fillMaxWidth()) { pref.set(it) }
}

@Composable
internal fun IntSliderPref(
    label: String,
    pref: Preference<Int>,
    range: IntRange,
    format: (Int) -> String = { it.toString() },
) {
    val value by pref.flow.collectAsState()
    Column(Modifier.padding(vertical = 6.dp)) {
        Text("$label : ${format(value)}", style = MaterialTheme.typography.bodyLarge)
        Slider(
            value = value.toFloat(),
            onValueChange = { pref.set(it.toInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first - 1).coerceAtLeast(0),
        )
    }
}

@Composable
internal fun TextPref(
    label: String,
    pref: Preference<String>,
    placeholder: String = "",
    onSaved: () -> Unit = {},
) {
    val value by pref.flow.collectAsState()
    var text by remember(value) { mutableStateOf(value) }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            text,
            { text = it },
            label = { Text(label) },
            placeholder = { Text(placeholder) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        if (text != value) {
            TextButton(onClick = {
                pref.set(text.trim())
                onSaved()
            }) { Text("Enregistrer") }
        }
    }
}

@Composable
internal fun ActionRow(
    title: String,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun intervalLabel(hours: Int): String =
    when (hours) {
        0 -> "Jamais"
        in 1..23 -> "Toutes les $hours h"
        24 -> "Tous les jours"
        48 -> "Tous les 2 jours"
        72 -> "Tous les 3 jours"
        168 -> "Toutes les semaines"
        else -> "$hours h"
    }

// ---------------------------------------------------------------- sections

@Composable
private fun ColumnScope.AppearanceSettings() {
    val prefs = AppContainer.prefs
    SectionHeader("Thème")
    ChoicePref("Mode", prefs.themeMode, ThemeMode.entries) {
        when (it) {
            ThemeMode.System -> "Suivre le système"
            ThemeMode.Light -> "Clair"
            ThemeMode.Dark -> "Sombre"
        }
    }
    ChoicePref("Palette", prefs.appTheme, AppTheme.entries) { it.label }
    SwitchRow("Noir pur (AMOLED)", prefs.amoled, "Fond noir en mode sombre")
    SectionHeader("Affichage")
    val scale by prefs.uiScale.flow.collectAsState()
    Text("Échelle de l'interface : ${(scale * 100).toInt()} %", style = MaterialTheme.typography.bodyLarge)
    Slider(scale, { prefs.uiScale.set((it * 20).toInt() / 20f) }, valueRange = 0.75f..2f, steps = 24)
    SwitchRow("Dates relatives", prefs.relativeTime, "« Aujourd'hui », « Hier »…")
    SectionHeader("Manette")
    SwitchRow(
        "Manette native",
        prefs.nativeGamepad,
        "Croix : naviguer, A : valider, B : retour, X : menu / sélection, LB / RB : page, LT / RT : chapitre. " +
            "À couper si Steam Input envoie déjà des touches clavier.",
    )
}

@Composable
private fun ColumnScope.LibrarySettings() {
    val prefs = AppContainer.prefs
    val navigator = LocalNavigator.current
    val categories by remember { AppContainer.categoryRepository.categoriesFlow() }.collectAsState(emptyList())
    val userCategories = categories.filter { it.id != Category.UNCATEGORIZED_ID }

    SectionHeader("Catégories")
    ActionRow("Modifier les catégories", "${userCategories.size} catégorie(s)") { navigator.push(Route.Categories) }
    ChoicePref(
        "Catégorie par défaut",
        prefs.defaultCategory,
        listOf(-1L, Category.UNCATEGORIZED_ID) + userCategories.map { it.id },
    ) { id ->
        when (id) {
            -1L -> "Toujours demander"
            Category.UNCATEGORIZED_ID -> "Par défaut"
            else -> userCategories.firstOrNull { it.id == id }?.name ?: "?"
        }
    }

    SectionHeader("Mises à jour globales")
    ChoicePref("Mise à jour automatique", prefs.libraryUpdateIntervalHours, listOf(0, 12, 24, 48, 72, 168), ::intervalLabel)
    SwitchRow("Ignorer les séries terminées", prefs.libraryUpdateOnlyCompleted)
    SwitchRow("Ignorer les séries non commencées", prefs.libraryUpdateOnlyStarted)
    SwitchRow("Ignorer les séries avec des chapitres non lus", prefs.libraryUpdateOnlyRead)
    SwitchRow("Mettre à jour les métadonnées", prefs.libraryUpdateRefreshMetadata, "Couverture et détails, en plus des chapitres")
    if (userCategories.isNotEmpty()) {
        val included by prefs.libraryUpdateCategoriesIncluded.flow.collectAsState()
        val excluded by prefs.libraryUpdateCategoriesExcluded.flow.collectAsState()
        Text("Catégories (clic : inclure → exclure → neutre)", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (listOf(Category(Category.UNCATEGORIZED_ID, "Par défaut", 0L, 0L, false)) + userCategories).forEach { c ->
                val key = c.id.toString()
                val state =
                    when (key) {
                        in included -> "+"
                        in excluded -> "−"
                        else -> ""
                    }
                FilterChip(
                    selected = state.isNotEmpty(),
                    onClick = {
                        when (state) {
                            "" -> prefs.libraryUpdateCategoriesIncluded.set(included + key)
                            "+" -> {
                                prefs.libraryUpdateCategoriesIncluded.set(included - key)
                                prefs.libraryUpdateCategoriesExcluded.set(excluded + key)
                            }
                            else -> prefs.libraryUpdateCategoriesExcluded.set(excluded - key)
                        }
                    },
                    label = { Text("$state ${c.name}".trim()) },
                )
            }
        }
    }
    val last by prefs.libraryUpdateLastTimestamp.flow.collectAsState()
    if (last > 0) Text("Dernière mise à jour : ${relativeDate(last)}", style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun ColumnScope.ReaderSettings() {
    val prefs = AppContainer.prefs
    SectionHeader("Général")
    ChoicePref("Mode de lecture par défaut", prefs.readingMode, ReadingMode.entries) { it.label }
    ChoicePref("Échelle des pages", prefs.imageScale, ImageScale.entries) { it.label }
    ChoicePref("Couleur de fond", prefs.readerBackground, listOf(0, 1, 2)) { listOf("Blanc", "Gris", "Noir")[it] }
    SwitchRow("Plein écran", prefs.readerFullscreen)
    SwitchRow("Afficher le numéro de page", prefs.readerShowPageNumber)
    SwitchRow("Lissage des images", prefs.readerSmoothScaling)
    SwitchRow("Toujours afficher la transition de chapitre", prefs.readerAlwaysShowChapterTransition)
    IntSliderPref("Pages préchargées", prefs.readerPreloadPages, 1..12)
    SectionHeader("Mode paginé")
    SwitchRow("Double page", prefs.readerDualPage)
    SwitchRow("Inverser l'ordre des doubles pages", prefs.readerDualPageInvert)
    SwitchRow("Inverser les zones de clic", prefs.readerInvertClicks)
    SectionHeader("Webtoon")
    IntSliderPref("Marges latérales", prefs.readerWebtoonPadding, 0..40) { "$it %" }
    SwitchRow("Espace entre les pages", prefs.readerWebtoonGap)
    IntSliderPref("Défilement clavier", prefs.readerScrollAmount, 10..100) { "$it % de l'écran" }
    SectionHeader("Navigation")
    SwitchRow("Ignorer les chapitres lus", prefs.readerSkipRead)
    SwitchRow("Ignorer les chapitres en double", prefs.readerSkipDuplicate)
}

@Composable
private fun ColumnScope.DownloadSettings() {
    val prefs = AppContainer.prefs
    val window = LocalWindowActions.current
    val dir by prefs.downloadsDirectory.flow.collectAsState()
    SectionHeader("Emplacement")
    ActionRow("Dossier des téléchargements", dir.ifBlank { AppContainer.defaultDownloadsDir.absolutePath }) {
        window.pickDirectory("Dossier des téléchargements") { prefs.downloadsDirectory.set(it.absolutePath) }
    }
    if (dir.isNotBlank()) TextButton(onClick = { prefs.downloadsDirectory.set("") }) { Text("Revenir au dossier par défaut") }
    Text(
        "La structure des dossiers est compatible avec Mihon/Komikku : vous pouvez réutiliser un dossier de téléchargements Android.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    SectionHeader("Format")
    SwitchRow("Enregistrer en CBZ", prefs.downloadAsCbz, "Une archive par chapitre plutôt qu'un dossier d'images")
    IntSliderPref("Sources en parallèle", prefs.downloadParallelSources, 1..10)
    IntSliderPref("Pages en parallèle", prefs.downloadParallelPages, 1..8)
    SectionHeader("Automatisation")
    SwitchRow("Télécharger les nouveaux chapitres", prefs.downloadNewChapters, "Après une mise à jour de la bibliothèque")
    SwitchRow("Seulement si la série n'a pas de chapitre non lu", prefs.downloadNewChaptersOnlyUnread)
    ChoicePref("Télécharger en avance pendant la lecture", prefs.autoDownloadWhileReading, listOf(0, 2, 3, 5, 10)) {
        if (it == 0) "Désactivé" else "$it chapitres"
    }
    SwitchRow("Supprimer après lecture", prefs.removeAfterRead)
    SwitchRow("Supprimer aussi les chapitres avec marque-page", prefs.removeBookmarkedChapters)
}

@Composable
private fun ColumnScope.BrowseSettings() {
    val prefs = AppContainer.prefs
    val navigator = LocalNavigator.current
    SectionHeader("Sources")
    SwitchRow("Afficher les sources pour adultes", prefs.showNsfwSources)
    SwitchRow("Masquer les entrées déjà dans la bibliothèque", prefs.hideInLibraryItems)
    SwitchRow("Recherche globale : sources épinglées seulement", prefs.searchPinnedSourcesOnly)
    SectionHeader("Extensions")
    ActionRow("Dépôts et extensions", "Gérer les dépôts d'extensions, installer et mettre à jour") {
        navigator.selectTab(komikku.desktop.ui.nav.Tab.Browse)
    }
    Text(
        "Les extensions Mihon/Tachiyomi (APK) sont converties en JAR lors de l'installation. La plupart des sources HTTP " +
            "fonctionnent ; celles qui dépendent d'API Android spécifiques peuvent échouer.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ColumnScope.NetworkSettings() {
    val prefs = AppContainer.prefs
    val apply = { AppContainer.applyNetworkPrefs() }
    SectionHeader("Général")
    TextPref("User-Agent par défaut", prefs.userAgent, AppContainer.network.defaultUserAgentProvider(), onSaved = apply)
    ChoicePref(
        "DNS over HTTPS",
        prefs.dohProvider,
        (listOf(-1) + (1..12).toList()),
    ) {
        listOf(
            "Désactivé", "Cloudflare", "Google", "AdGuard", "Quad9", "AliDNS", "DNSPod", "360", "Quad 101", "Mullvad", "Control D",
            "Njalla", "Shecan",
        )[if (it < 0) 0 else it]
    }
    Text(
        "Le changement de DNS et de proxy est pris en compte au prochain démarrage.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val doh by prefs.dohProvider.flow.collectAsState()
    LaunchedEffect(doh) { apply() }
    ActionRow("Effacer les cookies", "Déconnecte de tous les sites") {
        AppContainer.network.cookieStore.removeAll()
        AppMessages.show("Cookies effacés")
    }

    SectionHeader("Cloudflare")
    SwitchRow("WebView intégrée (Chromium)", prefs.webViewEnabled, "Téléchargée à la première utilisation (~100 Mo)")
    SwitchRow("Utiliser FlareSolverr", prefs.flareSolverrEnabled, "Service externe pour résoudre les protections Cloudflare")
    TextPref("Adresse de FlareSolverr", prefs.flareSolverrUrl, "http://localhost:8191", onSaved = apply)
    val wv by prefs.webViewEnabled.flow.collectAsState()
    val fs by prefs.flareSolverrEnabled.flow.collectAsState()
    LaunchedEffect(wv, fs) { apply() }

    SectionHeader("Proxy SOCKS")
    SwitchRow("Activer le proxy", prefs.socksProxyEnabled)
    ChoicePref("Version", prefs.socksProxyVersion, listOf(4, 5)) { "SOCKS$it" }
    TextPref("Hôte", prefs.socksProxyHost, "127.0.0.1", onSaved = apply)
    TextPref("Port", prefs.socksProxyPort, "1080", onSaved = apply)
    val socks by prefs.socksProxyEnabled.flow.collectAsState()
    LaunchedEffect(socks) { apply() }
}

@Composable
private fun ColumnScope.BackupSettings() {
    val prefs = AppContainer.prefs
    val window = LocalWindowActions.current
    val scope = rememberCoroutineScope()
    val progress by AppContainer.backupManager.progress.collectAsState()
    var confirmRestore by remember { mutableStateOf<File?>(null) }

    SectionHeader("Sauvegarde manuelle")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = !progress.running, onClick = {
            window.pickDirectory("Dossier de la sauvegarde") { target ->
                scope.launch {
                    runCatching { AppContainer.backupManager.create(target) }
                        .onSuccess { AppMessages.show("Sauvegarde créée : ${it.name}") }
                        .onFailure { AppMessages.show("Échec de la sauvegarde : ${it.message}") }
                }
            }
        }) { Text("Créer une sauvegarde") }
        OutlinedButton(enabled = !progress.running, onClick = {
            window.pickFile("Restaurer une sauvegarde", listOf("tachibk", "proto.gz")) { confirmRestore = it }
        }) { Text("Restaurer une sauvegarde") }
    }
    Text(
        "Format .tachibk compatible avec Komikku/Mihon : bibliothèque, catégories, chapitres lus, historique, suivis et dépôts d'extensions.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
    if (progress.running || progress.message.isNotBlank()) {
        Spacer(Modifier.height(12.dp))
        Text(progress.message)
        if (progress.running) {
            LinearProgressIndicator(
                progress = { if (progress.total == 0) 0f else progress.current / progress.total.toFloat() },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        progress.errors.take(20).forEach { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }

    SectionHeader("Sauvegarde automatique")
    ChoicePref("Fréquence", prefs.backupIntervalHours, listOf(0, 6, 12, 24, 48, 168), ::intervalLabel)
    IntSliderPref("Nombre de sauvegardes conservées", prefs.backupMaxFiles, 1..10)
    val last by prefs.backupLastTimestamp.flow.collectAsState()
    Text(
        "Dossier : ${File(AppContainer.backupsDir, "auto").absolutePath}" + if (last > 0) "\nDernière : ${relativeDate(last)}" else "",
        style = MaterialTheme.typography.bodySmall,
    )

    confirmRestore?.let { file ->
        AlertDialog(
            onDismissRequest = { confirmRestore = null },
            title = { Text("Restaurer ${file.name} ?") },
            text = { Text("Les séries de la sauvegarde seront ajoutées ou fusionnées avec votre bibliothèque actuelle.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestore = null
                    scope.launch {
                        runCatching { AppContainer.backupManager.restore(file) }
                            .onSuccess { AppMessages.show("Restauration terminée") }
                            .onFailure { AppMessages.show("Échec de la restauration : ${it.message}") }
                    }
                }) { Text("Restaurer") }
            },
            dismissButton = { TextButton(onClick = { confirmRestore = null }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun ColumnScope.DataSettings() {
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var chapterCacheSize by remember { mutableStateOf(0L) }
    var coverCacheSize by remember { mutableStateOf(0L) }
    LaunchedEffect(refresh) {
        withContext(Dispatchers.IO) {
            chapterCacheSize = AppContainer.chapterCache.size()
            coverCacheSize = AppContainer.coverCache.size()
        }
    }
    SectionHeader("Stockage")
    Text("Données : ${AppContainer.dataDir.absolutePath}", style = MaterialTheme.typography.bodyMedium)
    ActionRow("Vider le cache des chapitres", "Utilisé : ${formatBytes(chapterCacheSize)}") {
        scope.launch {
            withContext(Dispatchers.IO) { AppContainer.chapterCache.clear() }
            AppMessages.show("Cache des chapitres vidé")
            refresh++
        }
    }
    ActionRow("Supprimer les couvertures inutilisées", "Utilisé : ${formatBytes(coverCacheSize)} (les couvertures de la bibliothèque sont conservées)") {
        scope.launch {
            val keep = AppContainer.mangaRepository.getFavorites().mapNotNull { it.thumbnailUrl }.toSet()
            val n = withContext(Dispatchers.IO) { AppContainer.coverCache.clear(keep) }
            AppMessages.show("$n fichier(s) supprimé(s)")
            refresh++
        }
    }
    var clearDb by remember { mutableStateOf(false) }
    ActionRow("Nettoyer la base de données", "Supprime les séries hors bibliothèque sans historique de lecture") { clearDb = true }
    if (clearDb) {
        var keepRead by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { clearDb = false },
            title = { Text("Nettoyer la base de données ?") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(keepRead, { keepRead = it })
                    Text("Conserver les séries avec des chapitres lus")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    clearDb = false
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            if (keepRead) {
                                AppContainer.db.mangasQueries.deleteNonFavoriteWithoutRead()
                            } else {
                                AppContainer.db.mangasQueries.deleteNonFavorite()
                            }
                        }
                        AppMessages.show("Base de données nettoyée")
                    }
                }) { Text("Nettoyer") }
            },
            dismissButton = { TextButton(onClick = { clearDb = false }) { Text("Annuler") } },
        )
    }
}

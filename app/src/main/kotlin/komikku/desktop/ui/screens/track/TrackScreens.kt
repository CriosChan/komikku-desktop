package komikku.desktop.ui.screens.track

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import komikku.desktop.ui.components.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import komikku.desktop.AppContainer
import komikku.desktop.track.Track
import komikku.desktop.track.TrackSearch
import komikku.desktop.track.Tracker
import komikku.desktop.ui.components.AppMessages
import komikku.desktop.ui.components.LocalWindowActions
import komikku.desktop.ui.components.SectionHeader
import komikku.desktop.ui.components.relativeDate
import komikku.desktop.ui.nav.LocalNavigator
import komikku.desktop.ui.nav.Route
import komikku.desktop.ui.screens.library.SwitchRow
import komikku.desktop.ui.screens.more.WebViewContent
import komikku.desktop.ui.screens.reader.EnumDropdown
import komikku.desktop.ui.screens.settings.ActionRow
import komikku.desktop.ui.screens.settings.ChoicePref
import komikku.desktop.ui.screens.settings.TextPref
import komikku.desktop.ui.webview.OffscreenBrowser
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

private fun isAuthRedirect(url: String) = url.startsWith("komikku://") || url.startsWith("mihon://")

// ---------------------------------------------------------------- login

/**
 * OAuth login in the embedded browser: the redirect to komikku://…-auth is intercepted before Chromium tries to
 * open it. If the embedded browser can't be used, the redirect URL can be pasted by hand.
 */
@Composable
fun TrackerLoginScreen(trackerId: Long) {
    val tracker = AppContainer.trackerManager.get(trackerId) ?: return
    val navigator = LocalNavigator.current
    val window = LocalWindowActions.current
    val scope = rememberCoroutineScope()
    val authUrl = remember { tracker.authUrl() }
    var browser by remember { mutableStateOf<OffscreenBrowser?>(null) }
    val holder = remember { arrayOfNulls<OffscreenBrowser>(1) }
    val handled = remember { AtomicBoolean(false) }
    var manualUrl by remember { mutableStateOf("") }

    fun handle(url: String): Boolean {
        if (!isAuthRedirect(url)) return false
        if (handled.compareAndSet(false, true)) {
            scope.launch {
                try {
                    tracker.handleRedirect(url)
                    AppMessages.show("Connecté à ${tracker.name}")
                    navigator.pop()
                } catch (e: Throwable) {
                    AppMessages.show("Échec de la connexion à ${tracker.name} : ${e.message}")
                    handled.set(false)
                }
            }
        }
        return true
    }

    DisposableEffect(Unit) { onDispose { holder[0]?.dispose() } }

    WebViewContent(
        initialUrl = authUrl,
        browser = browser,
        titleOverride = "Connexion à ${tracker.name}",
        create = {
            OffscreenBrowser.create(authUrl, ::handle).also {
                holder[0] = it
                browser = it
            }
        },
        footer = {
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Autre méthode : connectez-vous dans votre navigateur puis collez l'adresse komikku://… de la redirection.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = { window.openInBrowser(authUrl) }) { Text("Ouvrir dans le navigateur") }
                OutlinedTextField(manualUrl, { manualUrl = it }, singleLine = true, placeholder = { Text("komikku://…") }, modifier = Modifier.width(260.dp))
                Button(enabled = isAuthRedirect(manualUrl.trim()), onClick = { handle(manualUrl.trim()) }) { Text("Valider") }
            }
        },
    )
}

// ---------------------------------------------------------------- settings

@Composable
fun TrackingSettings() {
    val prefs = AppContainer.prefs
    val navigator = LocalNavigator.current
    SectionHeader("Services")
    AppContainer.trackerManager.trackers.forEach { tracker ->
        val loggedIn by tracker.isLoggedIn.collectAsState()
        val username by tracker.username.collectAsState()
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tracker.name, style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (loggedIn) "Connecté" + if (username.isNotBlank()) " : $username" else "" else "Non connecté",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (loggedIn) {
                OutlinedButton(onClick = { tracker.logout() }) { Text("Se déconnecter") }
            } else {
                Button(onClick = { navigator.push(Route.TrackerLogin(tracker.id)) }) { Text("Se connecter") }
            }
        }
    }
    val scoreType by prefs.anilistScoreType.flow.collectAsState()
    Text(
        "Format de note AniList : $scoreType (défini dans votre profil AniList).",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    SectionHeader("Comportement")
    SwitchRow("Mettre à jour après la lecture", prefs.trackAutoUpdate, "Envoie la progression quand un chapitre est lu")
}

@Composable
fun SyncSettings() {
    val prefs = AppContainer.prefs
    val sync = AppContainer.syncManager
    val state by sync.state.collectAsState()
    val scope = rememberCoroutineScope()
    val enabled by prefs.syncEnabled.flow.collectAsState()
    val last by prefs.syncLastTimestamp.flow.collectAsState()

    SectionHeader("SyncYomi")
    SwitchRow("Activer la synchronisation", prefs.syncEnabled, "Bibliothèque, chapitres lus, historique, catégories et suivis")
    TextPref("Adresse du serveur", prefs.syncHost, "https://sync.tachiyomi.org")
    TextPref("Clé d'API", prefs.syncApiKey, "")
    Text(
        "Utilisez la même adresse et la même clé que dans Komikku sur Android (Paramètres → Données et stockage → Synchronisation).",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    SectionHeader("Déclencheurs")
    ChoicePref("Synchronisation automatique", prefs.syncIntervalMinutes, listOf(0, 15, 30, 60, 180, 360, 720, 1440)) {
        when {
            it == 0 -> "Désactivée"
            it < 60 -> "Toutes les $it min"
            it == 1440 -> "Tous les jours"
            else -> "Toutes les ${it / 60} h"
        }
    }
    SwitchRow("Au démarrage de l'application", prefs.syncOnStart)
    SwitchRow("En quittant le lecteur", prefs.syncAfterReading, "Si au moins un chapitre a été lu")

    SectionHeader("Actions")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(enabled = enabled && !state.running, onClick = { scope.launch { sync.sync() } }) { Text("Synchroniser maintenant") }
        OutlinedButton(enabled = !state.running, onClick = {
            sync.resetSyncState()
            AppMessages.show("La prochaine synchronisation téléchargera toutes les données distantes")
        }) { Text("Réinitialiser l'état") }
    }
    if (state.running) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
    if (state.message.isNotBlank()) Text(state.message, modifier = Modifier.padding(top = 8.dp))
    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
    if (last > 0) Text("Dernière synchronisation : ${relativeDate(last)}", style = MaterialTheme.typography.bodySmall)
    ActionRow("Identifiant de cet appareil", sync.deviceId()) {}
}

// ---------------------------------------------------------------- manga tracking

private val dateFormat get() = SimpleDateFormat("yyyy-MM-dd", Locale.US)

/** Tracking of one manga: link, status, progress, score and dates for each tracker. */
@Composable
fun TrackDialog(
    mangaId: Long,
    mangaTitle: String,
    onDismiss: () -> Unit,
) {
    val manager = AppContainer.trackerManager
    val tracks by remember(mangaId) { manager.tracksFlow(mangaId) }.collectAsState(emptyList())
    val navigator = LocalNavigator.current
    var searchFor by remember { mutableStateOf<Tracker?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Suivi") },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } },
        text = {
            Column(Modifier.width(560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                manager.trackers.forEach { tracker ->
                    val loggedIn by tracker.isLoggedIn.collectAsState()
                    val track = tracks.firstOrNull { it.trackerId == tracker.id }
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(tracker.name, style = MaterialTheme.typography.titleMedium)
                            when {
                                !loggedIn ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("Non connecté", Modifier.weight(1f))
                                        TextButton(onClick = {
                                            onDismiss()
                                            navigator.push(Route.TrackerLogin(tracker.id))
                                        }) { Text("Se connecter") }
                                    }
                                track == null ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("Non suivi", Modifier.weight(1f))
                                        Button(onClick = { searchFor = tracker }) { Text("Ajouter") }
                                    }
                                else -> TrackEditor(tracker, track) { searchFor = tracker }
                            }
                        }
                    }
                }
            }
        },
    )

    searchFor?.let { tracker ->
        TrackSearchDialog(tracker, mangaTitle, onDismiss = { searchFor = null }) { result ->
            searchFor = null
            AppContainer.appScope.launch {
                runCatching { manager.register(mangaId, tracker, result) }
                    .onSuccess { AppMessages.show("Suivi ${tracker.name} ajouté") }
                    .onFailure { AppMessages.show("${tracker.name} : ${it.message}") }
            }
        }
    }
}

@Composable
private fun TrackEditor(
    tracker: Tracker,
    track: Track,
    onChangeEntry: () -> Unit,
) {
    val window = LocalWindowActions.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }

    fun save(change: Track.() -> Unit) {
        val edited = track.copy().apply(change)
        busy = true
        scope.launch {
            runCatching { AppContainer.trackerManager.update(edited) }
                .onFailure { AppMessages.show("${tracker.name} : ${it.message}") }
            busy = false
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                track.title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f).clickable { if (track.remoteUrl.isNotBlank()) window.openInBrowser(track.remoteUrl) },
            )
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EnumDropdown("Statut", track.status, tracker.statuses.map { it.first }, { tracker.statusName(it) }, Modifier.weight(1f)) {
                save { status = it }
            }
            EnumDropdown(
                "Note",
                tracker.scoreToIndex(track.score),
                tracker.scoreList().indices.toList(),
                { tracker.scoreList()[it] },
                Modifier.weight(1f),
            ) { index -> save { score = tracker.indexToScore(index) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            var chapters by remember(track.lastChapterRead) { mutableStateOf(track.lastChapterRead.toInt().toString()) }
            OutlinedTextField(
                chapters,
                { chapters = it.filter(Char::isDigit) },
                singleLine = true,
                label = { Text("Chapitres" + if (track.totalChapters > 0) " / ${track.totalChapters}" else "") },
                modifier = Modifier.weight(1f),
            )
            if (chapters.toIntOrNull() != track.lastChapterRead.toInt()) {
                TextButton(onClick = { chapters.toIntOrNull()?.let { n -> save { lastChapterRead = n.toDouble() } } }) { Text("OK") }
            }
            DateField("Début", track.startDate, Modifier.weight(1f)) { save { startDate = it } }
            DateField("Fin", track.finishDate, Modifier.weight(1f)) { save { finishDate = it } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = {
                busy = true
                scope.launch {
                    runCatching { AppContainer.trackerManager.refresh(track.copy()) }
                        .onFailure { AppMessages.show("${tracker.name} : ${it.message}") }
                    busy = false
                }
            }) { Text("Actualiser") }
            TextButton(onClick = onChangeEntry) { Text("Changer d'entrée") }
            TextButton(onClick = { confirmRemove = true }) { Text("Retirer", color = MaterialTheme.colorScheme.error) }
        }
    }

    if (confirmRemove) {
        var alsoRemote by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Retirer le suivi ${tracker.name} ?") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(alsoRemote, { alsoRemote = it })
                    Text("Supprimer aussi l'entrée de ma liste ${tracker.name}")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    AppContainer.appScope.launch {
                        runCatching { AppContainer.trackerManager.remove(track, alsoRemote) }
                            .onFailure { AppMessages.show("${tracker.name} : ${it.message}") }
                    }
                }) { Text("Retirer") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun DateField(
    label: String,
    value: Long,
    modifier: Modifier,
    onChange: (Long) -> Unit,
) {
    val initial = if (value > 0) dateFormat.format(value) else ""
    var text by remember(value) { mutableStateOf(initial) }
    val parsed = if (text.isBlank()) 0L else runCatching { dateFormat.parse(text)?.time }.getOrNull()
    OutlinedTextField(
        text,
        { text = it },
        singleLine = true,
        label = { Text(label) },
        placeholder = { Text("aaaa-mm-jj") },
        isError = parsed == null,
        trailingIcon = {
            if (text != initial && parsed != null) TextButton(onClick = { onChange(parsed) }) { Text("OK") }
        },
        modifier = modifier,
    )
}

@Composable
private fun TrackSearchDialog(
    tracker: Tracker,
    initialQuery: String,
    onDismiss: () -> Unit,
    onSelect: (TrackSearch) -> Unit,
) {
    var query by remember { mutableStateOf(initialQuery) }
    var results by remember { mutableStateOf<List<TrackSearch>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<TrackSearch?>(null) }
    var searchKey by remember { mutableStateOf(0) }

    LaunchedEffect(searchKey) {
        results = null
        error = null
        runCatching { tracker.search(query.trim()) }
            .onSuccess { results = it }
            .onFailure {
                results = emptyList()
                error = it.message
            }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rechercher sur ${tracker.name}") },
        confirmButton = {
            TextButton(enabled = selected != null, onClick = { selected?.let(onSelect) }) { Text("Suivre") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
        text = {
            Column(Modifier.width(620.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        query,
                        { query = it },
                        singleLine = true,
                        label = { Text("Titre (ou id:12345)") },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { searchKey++ }) { Text("Rechercher") }
                }
                Spacer(Modifier.height(8.dp))
                val list = results
                when {
                    list == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    error != null -> Text(error!!, color = MaterialTheme.colorScheme.error)
                    list.isEmpty() -> Text("Aucun résultat")
                    else ->
                        LazyColumn(Modifier.heightIn(max = 460.dp)) {
                            items(list, key = { it.remoteId }) { r ->
                                val isSelected = selected?.remoteId == r.remoteId
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                                        .clickable { selected = r }
                                        .padding(8.dp),
                                ) {
                                    AsyncImage(
                                        model = r.coverUrl,
                                        contentDescription = null,
                                        imageLoader = AppContainer.imageLoader,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(56.dp, 80.dp).clip(RoundedCornerShape(4.dp)),
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(r.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                                        Text(
                                            listOfNotNull(
                                                r.publishingType.ifBlank { null },
                                                r.publishingStatus.ifBlank { null },
                                                r.startDate.ifBlank { null },
                                                if (r.totalChapters > 0) "${r.totalChapters} ch." else null,
                                            ).joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        if (r.authors.isNotEmpty()) Text(r.authors.joinToString(), style = MaterialTheme.typography.bodySmall)
                                        Text(r.summary, style = MaterialTheme.typography.bodySmall, maxLines = 3)
                                    }
                                }
                                HorizontalDivider()
                            }
                        }
                }
            }
        },
    )
}

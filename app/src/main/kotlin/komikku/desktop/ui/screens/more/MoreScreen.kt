package komikku.desktop.ui.screens.more

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.GetApp
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import komikku.desktop.AppContainer
import komikku.desktop.ui.components.BackButton
import komikku.desktop.ui.components.LoadingScreen
import komikku.desktop.ui.components.LocalWindowActions
import komikku.desktop.ui.components.SectionHeader
import komikku.desktop.ui.components.formatBytes
import komikku.desktop.ui.nav.LocalNavigator
import komikku.desktop.ui.nav.Route
import komikku.desktop.ui.nav.SettingsSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreScreen() {
    val navigator = LocalNavigator.current
    val prefs = AppContainer.prefs
    val incognito by prefs.incognito.flow.collectAsState()
    val queue by AppContainer.downloadManager.queue.collectAsState()
    val running by AppContainer.downloadManager.running.collectAsState()

    Scaffold(topBar = { TopAppBar(title = { Text("Plus") }) }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalArrangement = Arrangement.Center) {
                Image(painterResource("icon.png"), null, Modifier.size(96.dp))
            }
            HorizontalDivider()
            MoreItem(Icons.Outlined.VisibilityOff, "Mode incognito", "Met en pause l'historique de lecture") {
                Switch(incognito, { prefs.incognito.set(it) })
            }
            HorizontalDivider()
            MoreItem(
                Icons.Default.GetApp,
                "File de téléchargement",
                if (queue.isEmpty()) null else "${queue.size} restant(s)" + if (running) "" else " · en pause",
                onClick = { navigator.push(Route.Downloads) },
            )
            MoreItem(Icons.AutoMirrored.Filled.Label, "Catégories", onClick = { navigator.push(Route.Categories) })
            MoreItem(Icons.Default.QueryStats, "Statistiques", onClick = { navigator.push(Route.Statistics) })
            MoreItem(
                Icons.Default.SettingsBackupRestore,
                "Sauvegarde et restauration",
                onClick = { navigator.push(Route.Settings(SettingsSection.Backup)) },
            )
            HorizontalDivider()
            MoreItem(Icons.Default.Settings, "Paramètres", onClick = { navigator.push(Route.Settings()) })
            MoreItem(Icons.Default.Info, "À propos", onClick = { navigator.push(Route.About) })
        }
    }
}

@Composable
fun MoreItem(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(24.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing?.invoke()
    }
}

data class Stats(
    val libraryCount: Int,
    val completed: Int,
    val tracked: Int,
    val chapters: Int,
    val readChapters: Int,
    val downloadedChapters: Int,
    val readTimeMs: Long,
    val sources: Int,
    val categories: Int,
    val downloadsSize: Long,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StatisticsScreen() {
    val navigator = LocalNavigator.current
    var stats by remember { mutableStateOf<Stats?>(null) }
    LaunchedEffect(Unit) {
        stats =
            withContext(Dispatchers.IO) {
                val library = AppContainer.mangaRepository.libraryFlow().first()
                val mangas = library.map { it.manga }.distinctBy { it.id }
                var chapters = 0
                var read = 0
                var downloaded = 0
                var time = 0L
                mangas.forEach { m ->
                    val list = AppContainer.chapterRepository.getByMangaId(m.id)
                    chapters += list.size
                    read += list.count { it.read }
                    downloaded += AppContainer.downloadManager.downloadedCount(m)
                }
                time = AppContainer.db.historyQueries.totalReadTime().executeAsOne()
                Stats(
                    libraryCount = mangas.size,
                    completed = mangas.count { it.status == 2 },
                    tracked = AppContainer.db.manga_syncQueries.countTracked().executeAsOne().toInt(),
                    chapters = chapters,
                    readChapters = read,
                    downloadedChapters = downloaded,
                    readTimeMs = time,
                    sources = mangas.map { it.source }.distinct().size,
                    categories = AppContainer.categoryRepository.getAll().count { it.id != 0L },
                    downloadsSize = AppContainer.downloadsDir().walkBottomUp().filter { it.isFile }.sumOf { it.length() },
                )
            }
    }
    Scaffold(topBar = { TopAppBar(title = { Text("Statistiques") }, navigationIcon = { BackButton { navigator.pop() } }) }) { padding ->
        val s = stats
        if (s == null) {
            LoadingScreen(Modifier.padding(padding).fillMaxSize())
            return@Scaffold
        }
        Column(Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState())) {
            SectionHeader("Vue d'ensemble")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Dans la bibliothèque", s.libraryCount.toString())
                StatCard("Terminés", s.completed.toString())
                StatCard("Temps de lecture", formatDuration(s.readTimeMs))
                StatCard("Sources utilisées", s.sources.toString())
                StatCard("Catégories", s.categories.toString())
                StatCard("Suivis", s.tracked.toString())
            }
            Spacer(Modifier.height(16.dp))
            SectionHeader("Chapitres")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Total", s.chapters.toString())
                StatCard("Lus", s.readChapters.toString())
                StatCard("Non lus", (s.chapters - s.readChapters).toString())
                StatCard("Téléchargés", s.downloadedChapters.toString())
                StatCard("Espace utilisé", formatBytes(s.downloadsSize))
            }
        }
    }
}

@Composable
private fun StatCard(
    label: String,
    value: String,
) {
    Card(Modifier.width(180.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun formatDuration(ms: Long): String {
    val minutes = ms / 60_000
    val days = minutes / (60 * 24)
    val hours = (minutes / 60) % 24
    val mins = minutes % 60
    return buildList {
        if (days > 0) add("${days} j")
        if (hours > 0) add("${hours} h")
        add("${mins} min")
    }.joinToString(" ")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen() {
    val navigator = LocalNavigator.current
    val window = LocalWindowActions.current
    Scaffold(topBar = { TopAppBar(title = { Text("À propos") }, navigationIcon = { BackButton { navigator.pop() } }) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(painterResource("icon.png"), null, Modifier.size(96.dp))
            Spacer(Modifier.height(12.dp))
            Text("Komikku Desktop", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Version ${System.getProperty("komikku.version") ?: "dev"} · Java ${System.getProperty("java.version")} · " +
                    "${System.getProperty("os.name")} ${System.getProperty("os.arch")}",
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                "Portage bureau de Komikku (fork de Mihon / TachiyomiSY). Les extensions Mihon sont converties à la volée " +
                    "(dex → jar) et exécutées sur la JVM grâce à la couche de compatibilité Android de Suwayomi.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(16.dp))
            Text("Dossier de données : ${AppContainer.dataDir.absolutePath}", style = MaterialTheme.typography.bodySmall)
            Text("Téléchargements : ${AppContainer.downloadsDir().absolutePath}", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { window.openInBrowser("https://github.com/komikku-app/komikku") }) { Text("Komikku") }
                TextButton(onClick = { window.openInBrowser("https://github.com/mihonapp/mihon") }) { Text("Mihon") }
                TextButton(onClick = { window.openInBrowser("https://github.com/Suwayomi/Suwayomi-Server") }) { Text("Suwayomi") }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "Licences : Apache 2.0 (Komikku / Mihon), MPL 2.0 (couche AndroidCompat de Suwayomi).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

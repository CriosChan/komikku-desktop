package komikku.desktop.ui.screens.more

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import komikku.desktop.AppContainer
import komikku.desktop.download.DownloadItem
import komikku.desktop.ui.components.BackButton
import komikku.desktop.ui.components.EmptyScreen
import komikku.desktop.ui.components.SectionHeader
import komikku.desktop.ui.components.TooltipIconButton
import komikku.desktop.ui.nav.LocalNavigator

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen() {
    val navigator = LocalNavigator.current
    val dm = AppContainer.downloadManager
    val queue by dm.queue.collectAsState()
    val running by dm.running.collectAsState()

    fun moveTo(
        item: DownloadItem,
        index: Int,
    ) {
        val list = queue.toMutableList()
        list.remove(item)
        list.add(index.coerceIn(0, list.size), item)
        dm.reorder(list)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("File de téléchargement" + if (queue.isNotEmpty()) " (${queue.size})" else "") },
                navigationIcon = { BackButton { navigator.pop() } },
                actions = {
                    if (queue.any { it.status == DownloadItem.Status.Error }) {
                        TooltipIconButton(Icons.Default.Refresh, "Réessayer les erreurs") { dm.retryFailed() }
                    }
                    TooltipIconButton(Icons.Default.ClearAll, "Vider la file", enabled = queue.isNotEmpty()) { dm.clearQueue() }
                },
            )
        },
        floatingActionButton = {
            if (queue.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { if (running) dm.pause() else dm.start() },
                    icon = { Icon(if (running) Icons.Default.Pause else Icons.Default.PlayArrow, null) },
                    text = { Text(if (running) "Pause" else "Reprendre") },
                )
            }
        },
    ) { padding ->
        if (queue.isEmpty()) {
            EmptyScreen("Aucun téléchargement", Modifier.padding(padding).fillMaxSize())
            return@Scaffold
        }
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            queue.groupBy { it.manga.source }.forEach { (sourceId, items) ->
                item(key = "s$sourceId") {
                    SectionHeader("${AppContainer.sourceRepository.name(sourceId) ?: sourceId} (${items.size})")
                }
                items(items, key = { it.chapter.id }) { item ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(item.manga.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                            Text(item.chapter.name, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                            when (item.status) {
                                DownloadItem.Status.Downloading -> {
                                    LinearProgressIndicator(progress = { item.progress }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                                    Text(
                                        "${item.downloadedPages}/${item.totalPages}",
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                                DownloadItem.Status.Error ->
                                    Text(
                                        item.error ?: "Erreur",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                        maxLines = 2,
                                    )
                                DownloadItem.Status.Queued -> Text("En attente", style = MaterialTheme.typography.labelSmall)
                                DownloadItem.Status.Downloaded -> Text("Terminé", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        val index = queue.indexOf(item)
                        TooltipIconButton(Icons.Default.VerticalAlignTop, "Mettre en tête", enabled = index > 0) { moveTo(item, 0) }
                        TooltipIconButton(Icons.Default.ArrowUpward, "Monter", enabled = index > 0) { moveTo(item, index - 1) }
                        TooltipIconButton(Icons.Default.ArrowDownward, "Descendre", enabled = index < queue.lastIndex) { moveTo(item, index + 1) }
                        TooltipIconButton(Icons.Default.Close, "Annuler") { dm.remove(listOf(item.chapter.id)) }
                    }
                }
            }
        }
    }
}

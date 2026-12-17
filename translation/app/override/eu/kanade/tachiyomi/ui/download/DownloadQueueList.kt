package eu.kanade.tachiyomi.ui.download

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.data.download.model.Download
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun DownloadQueueList(
    groups: List<DownloadQueueGroup>,
    screenModel: DownloadQueueScreenModel,
    contentPadding: PaddingValues,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        groups.forEach { group ->
            item(key = "header-${group.id}") {
                Text(
                    "${group.name} (${group.downloads.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(group.downloads, key = { it.chapter.id }) { download ->
                DownloadRow(
                    download = download,
                    isFirst = group.downloads.firstOrNull() == download,
                    isLast = group.downloads.lastOrNull() == download,
                    screenModel = screenModel,
                )
            }
        }
    }
}

@Composable
private fun DownloadRow(
    download: Download,
    isFirst: Boolean,
    isLast: Boolean,
    screenModel: DownloadQueueScreenModel,
) {
    val status by download.statusFlow.collectAsState()
    val progress by download.progressFlow.collectAsState(0)
    val pages = download.pages
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(download.manga.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    download.chapter.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (pages != null) {
                    // status/progress are read so the row recomposes as the download advances
                    Text(
                        "${download.downloadedImages}/${pages.size}",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
            if (pages != null && status == Download.State.DOWNLOADING || status == Download.State.DOWNLOADED) {
                LinearProgressIndicator(
                    progress = { if (status == Download.State.DOWNLOADED) 1f else progress / 100f },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            } else {
                LinearProgressIndicator(progress = { 0f }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
            }
        }
        var menu by remember { mutableStateOf(false) }
        IconButton(onClick = { menu = true }) {
            Icon(Icons.Filled.MoreVert, null)
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                fun item(label: dev.icerock.moko.resources.StringResource, action: () -> Unit) = @Composable {
                    DropdownMenuItem(
                        text = { Text(stringResource(label)) },
                        onClick = {
                            menu = false
                            action()
                        },
                    )
                }
                if (!isFirst) item(MR.strings.action_move_to_top) { screenModel.moveToTop(download) }()
                item(MR.strings.action_move_to_top_all_for_series) { screenModel.moveSeries(download, true) }()
                if (!isLast) item(MR.strings.action_move_to_bottom) { screenModel.moveToBottom(download) }()
                item(MR.strings.action_move_to_bottom_all_for_series) { screenModel.moveSeries(download, false) }()
                item(MR.strings.action_cancel) { screenModel.cancel(listOf(download)) }()
                item(MR.strings.cancel_all_for_series) { screenModel.cancelSeries(download) }()
                // KMK -->
                item(MR.strings.action_show_manga) { screenModel.showManga(download.manga.id) }()
                // KMK <--
            }
        }
    }
}

package eu.kanade.tachiyomi.ui.manga.merged

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.GetApp
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.tachiyomi.ui.manga.MergedMangaData
import eu.kanade.tachiyomi.util.system.toast
import exh.source.MERGED_SOURCE_ID
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MergedMangaReference
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.i18n.MR
import tachiyomi.i18n.sy.SYMR
import tachiyomi.presentation.core.i18n.stringResource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

// Desktop version: Komikku builds this dialog from a RecyclerView (FlexibleAdapter with drag handles and spinners);
// here it is plain Compose, with up/down buttons to reorder by priority.

private class ConfirmAction(val title: StringResource, val message: StringResource, val onConfirm: () -> Unit)

@Composable
fun EditMergedSettingsDialog(
    onDismissRequest: () -> Unit,
    mergedData: MergedMangaData,
    onDeleteClick: (MergedMangaReference) -> Unit,
    onPositiveClick: (List<MergedMangaReference>) -> Unit,
    // KMK -->
    onOpenEntryClick: (MergedMangaReference) -> Unit,
    // KMK <--
) {
    val context = LocalContext.current
    val sourceManager = remember { Injekt.get<SourceManager>() }
    val references = mergedData.references
    if (references.size <= 1) {
        context.toast(SYMR.strings.merged_references_invalid)
        onDismissRequest()
        return
    }

    var mergeReference by remember {
        mutableStateOf(references.firstOrNull { it.mangaSourceId == MERGED_SOURCE_ID })
    }
    var mergedMangas by remember {
        mutableStateOf(
            references.filter { it.mangaSourceId != MERGED_SOURCE_ID }
                .map { reference -> mergedData.manga.values.firstOrNull { it.id == reference.mangaId } to reference }
                .sortedBy { it.second.chapterPriority },
        )
    }
    var confirm by remember { mutableStateOf<ConfirmAction?>(null) }

    val isPriorityOrder = mergeReference?.chapterSortMode == MergedMangaReference.CHAPTER_SORT_PRIORITY

    fun update(reference: MergedMangaReference, transform: (MergedMangaReference) -> MergedMangaReference) {
        mergedMangas = mergedMangas.map { (manga, ref) -> manga to if (ref.id == reference.id) transform(ref) else ref }
    }

    fun move(index: Int, by: Int) {
        val target = index + by
        if (target !in mergedMangas.indices) return
        val list = mergedMangas.toMutableList()
        list.add(target, list.removeAt(index))
        mergedMangas = list.mapIndexed { i, (manga, ref) -> manga to ref.copy(chapterPriority = i) }
    }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            TextButton(
                onClick = {
                    onPositiveClick(listOfNotNull(mergeReference) + mergedMangas.map { it.second })
                    onDismissRequest()
                },
            ) {
                Text(stringResource(MR.strings.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(MR.strings.action_cancel))
            }
        },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Header: deduplication and info entry
                val dedupe = mergeReference?.let { it.chapterSortMode != MergedMangaReference.CHAPTER_SORT_NONE } ?: false
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(SYMR.strings.allow_deduplication), Modifier.weight(1f))
                    Switch(
                        checked = dedupe,
                        onCheckedChange = { checked ->
                            mergeReference = mergeReference?.copy(
                                chapterSortMode = if (checked) {
                                    MergedMangaReference.CHAPTER_SORT_PRIORITY
                                } else {
                                    MergedMangaReference.CHAPTER_SORT_NONE
                                },
                            )
                        },
                    )
                }
                val dedupeModes = listOf(
                    MergedMangaReference.CHAPTER_SORT_PRIORITY to SYMR.strings.dedupe_priority,
                    MergedMangaReference.CHAPTER_SORT_MOST_CHAPTERS to SYMR.strings.dedupe_most_chapters,
                    MergedMangaReference.CHAPTER_SORT_HIGHEST_CHAPTER_NUMBER to SYMR.strings.dedupe_highest_chapter,
                )
                Text(stringResource(SYMR.strings.deduplication_mode), color = MaterialTheme.colorScheme.primary)
                Dropdown(
                    enabled = dedupe,
                    items = dedupeModes.map { stringResource(it.second) },
                    selected = dedupeModes.indexOfFirst { it.first == mergeReference?.chapterSortMode }.coerceAtLeast(0),
                    onSelect = { mergeReference = mergeReference?.copy(chapterSortMode = dedupeModes[it].first) },
                )
                Text(stringResource(SYMR.strings.deduplication_entry_info), color = MaterialTheme.colorScheme.primary)
                Dropdown(
                    enabled = true,
                    items = mergedMangas.map { (manga, ref) ->
                        sourceManager.getOrStub(ref.mangaSourceId).toString() + " " + manga?.title
                    },
                    selected = mergedMangas.indexOfFirst { it.second.isInfoManga }.coerceAtLeast(0),
                    onSelect = { index ->
                        val infoId = mergedMangas.getOrNull(index)?.second?.id
                        mergedMangas = mergedMangas.map { (manga, ref) -> manga to ref.copy(isInfoManga = ref.id == infoId) }
                    },
                )

                mergedMangas.forEachIndexed { index, (manga, reference) ->
                    MergedEntry(
                        manga = manga,
                        reference = reference,
                        sourceName = sourceManager.getOrStub(reference.mangaSourceId).toString(),
                        canMove = isPriorityOrder,
                        onMoveUp = { move(index, -1) },
                        onMoveDown = { move(index, 1) },
                        onOpen = { onOpenEntryClick(reference) },
                        onDelete = {
                            confirm = ConfirmAction(SYMR.strings.delete_merged_entry, SYMR.strings.delete_merged_entry_desc) {
                                onDeleteClick(reference)
                                onDismissRequest()
                            }
                        },
                        onToggleDownloads = {
                            confirm = ConfirmAction(
                                SYMR.strings.download_merged_entry,
                                SYMR.strings.download_merged_entry_desc,
                            ) { update(reference) { it.copy(downloadChapters = !it.downloadChapters) } }
                        },
                        onToggleUpdates = {
                            confirm = ConfirmAction(
                                SYMR.strings.chapter_updates_merged_entry,
                                SYMR.strings.chapter_updates_merged_entry_desc,
                            ) { update(reference) { it.copy(getChapterUpdates = !it.getChapterUpdates) } }
                        },
                    )
                }
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = true),
    )

    confirm?.let { action ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(action.title)) },
            text = { Text(stringResource(action.message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirm = null
                        action.onConfirm()
                    },
                ) { Text(stringResource(MR.strings.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = null }) { Text(stringResource(MR.strings.action_cancel)) }
            },
        )
    }
}

@Composable
private fun Dropdown(enabled: Boolean, items: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        OutlinedButton(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(items.getOrNull(selected).orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            items.forEachIndexed { index, item ->
                DropdownMenuItem(
                    text = { Text(item) },
                    onClick = {
                        expanded = false
                        onSelect(index)
                    },
                )
            }
        }
    }
}

@Composable
private fun MergedEntry(
    manga: Manga?,
    reference: MergedMangaReference,
    sourceName: String,
    canMove: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onToggleDownloads: () -> Unit,
    onToggleUpdates: () -> Unit,
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.alpha(if (canMove) 1f else 0.5f)) {
                IconButton(onClick = onMoveUp, enabled = canMove) { Icon(Icons.Outlined.ArrowUpward, null) }
                IconButton(onClick = onMoveDown, enabled = canMove) { Icon(Icons.Outlined.ArrowDownward, null) }
            }
            MangaCover.Book(
                data = manga,
                modifier = Modifier.height(72.dp).clickable(onClick = onOpen),
            )
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(sourceName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    manga?.title.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row {
                    IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, null) }
                    IconButton(onClick = onToggleDownloads) {
                        Icon(
                            Icons.Outlined.GetApp,
                            null,
                            tint = if (reference.downloadChapters) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                    IconButton(onClick = onToggleUpdates) {
                        Icon(
                            Icons.Outlined.Sync,
                            null,
                            tint = if (reference.getChapterUpdates) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                }
            }
        }
    }
}

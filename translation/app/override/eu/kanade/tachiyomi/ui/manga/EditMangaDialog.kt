package eu.kanade.tachiyomi.ui.manga

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.manga.components.RatioSwitchToPanorama
import eu.kanade.presentation.track.components.TrackLogoIcon
import eu.kanade.tachiyomi.data.track.EnhancedTracker
import eu.kanade.tachiyomi.data.track.Tracker
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.util.lang.chop
import eu.kanade.tachiyomi.util.system.toast
import exh.util.dropBlank
import exh.util.trimOrNull
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.track.interactor.GetTracks
import tachiyomi.domain.track.model.Track
import tachiyomi.i18n.MR
import tachiyomi.i18n.sy.SYMR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.source.local.isLocal
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

// Desktop version: Komikku inflates an Android layout (TextInputLayouts, Spinner, ChipGroup) in this dialog;
// the same fields, hints and actions are rebuilt with Compose here.

private val statusLabels = listOf(
    MR.strings.label_default,
    MR.strings.ongoing,
    MR.strings.completed,
    MR.strings.licensed,
    MR.strings.publishing_finished,
    MR.strings.cancelled,
    MR.strings.on_hiatus,
)

private fun statusIndex(status: Int) = when (status) {
    SManga.UNKNOWN -> 0
    SManga.ONGOING -> 1
    SManga.COMPLETED -> 2
    SManga.LICENSED -> 3
    SManga.PUBLISHING_FINISHED, 61 -> 4
    SManga.CANCELLED, 62 -> 5
    SManga.ON_HIATUS, 63 -> 6
    else -> 0
}

private fun statusValue(index: Int) = when (index) {
    1 -> SManga.ONGOING
    2 -> SManga.COMPLETED
    3 -> SManga.LICENSED
    4 -> SManga.PUBLISHING_FINISHED
    5 -> SManga.CANCELLED
    6 -> SManga.ON_HIATUS
    else -> null
}

@Composable
fun EditMangaDialog(
    manga: Manga,
    // KMK -->
    coverRatio: MutableFloatState,
    // KMK <--
    onDismissRequest: () -> Unit,
    onPositiveClick: (
        title: String?,
        author: String?,
        artist: String?,
        thumbnailUrl: String?,
        description: String?,
        tags: List<String>?,
        status: Long?,
    ) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val getTracks = remember { Injekt.get<GetTracks>() }
    val trackerManager = remember { Injekt.get<TrackerManager>() }
    var tracks by remember { mutableStateOf(emptyList<Pair<Track, Tracker>>()) }
    var showTrackerSelection by remember { mutableStateOf(false) }
    var showAddTags by remember { mutableStateOf(false) }

    val local = manga.isLocal()
    fun initial(value: String?, original: String?) = if (local || value != original) value.orEmpty() else ""

    var title by remember { mutableStateOf(if (local) manga.title.takeIf { it != manga.url }.orEmpty() else initial(manga.title, manga.ogTitle)) }
    var author by remember { mutableStateOf(initial(manga.author, manga.ogAuthor)) }
    var artist by remember { mutableStateOf(initial(manga.artist, manga.ogArtist)) }
    var thumbnailUrl by remember { mutableStateOf(initial(manga.thumbnailUrl, manga.ogThumbnailUrl)) }
    var description by remember { mutableStateOf(initial(manga.description, manga.ogDescription)) }
    var tags by remember { mutableStateOf(manga.genre.orEmpty().dropBlank()) }
    var status by remember { mutableStateOf(if (manga.status != manga.ogStatus) statusIndex(manga.status.toInt()) else 0) }

    fun resetTags() {
        tags = if (manga.genre.isNullOrEmpty() || local) emptyList() else manga.ogGenre.orEmpty()
    }

    fun autofill(track: Track, tracker: Tracker) {
        scope.launch {
            try {
                val metadata = tracker.getMangaMetadata(track)
                metadata.title?.takeIf { it.isNotBlank() }?.let { title = it }
                metadata.authors?.takeIf { it.isNotBlank() }?.let { author = it }
                metadata.artists?.takeIf { it.isNotBlank() }?.let { artist = it }
                metadata.thumbnailUrl?.takeIf { it.isNotBlank() }?.let { thumbnailUrl = it }
                metadata.description?.takeIf { it.isNotBlank() }?.let { description = it }
            } catch (e: Throwable) {
                tracker.logcat(LogPriority.ERROR, e)
                context.toast(context.stringResource(MR.strings.track_error, tracker.name, e.message ?: ""))
            }
        }
    }

    val titleHint = stringResource(SYMR.strings.title_hint, if (local) manga.url else manga.ogTitle)
    val authorHint = if (local) "" else stringResource(SYMR.strings.author_hint, manga.ogAuthor ?: "")
    val artistHint = if (local) "" else stringResource(SYMR.strings.artist_hint, manga.ogArtist ?: "")
    val descriptionHint = if (local) {
        ""
    } else {
        stringResource(
            SYMR.strings.description_hint,
            manga.ogDescription?.takeIf { it.isNotBlank() }?.replace("\n", " ")?.chop(20) ?: "",
        )
    }
    val thumbnailHint = if (local) {
        ""
    } else {
        stringResource(
            SYMR.strings.thumbnail_url_hint,
            listOfNotNull(
                manga.ogThumbnailUrl?.let {
                    it.chop(40) + if (it.length > 46) "." + it.substringAfterLast(".").chop(6) else ""
                },
                "file:///home/<user>/Pictures/Komikku/Cover.jpg",
            ).joinToString("\nor\n"),
        )
    }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            TextButton(
                onClick = {
                    onPositiveClick(title, author, artist, thumbnailUrl, description, tags, statusValue(status)?.toLong())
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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val panorama = remember {
                        Injekt.get<UiPreferences>().usePanoramaCoverAlways.get() &&
                            coverRatio.floatValue <= RatioSwitchToPanorama
                    }
                    if (panorama) {
                        MangaCover.Panorama(data = manga, modifier = Modifier.width(150.dp))
                    } else {
                        MangaCover.Book(data = manga, modifier = Modifier.height(150.dp))
                    }
                    StatusDropdown(status) { status = it }
                }
                Field(title, { title = it }, titleHint)
                Field(author, { author = it }, authorHint)
                Field(artist, { artist = it }, artistHint)
                Field(thumbnailUrl, { thumbnailUrl = it }, thumbnailHint)
                Field(description, { description = it }, descriptionHint, singleLine = false)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    tags.forEach { tag ->
                        InputChip(
                            selected = false,
                            onClick = { tags = tags - tag },
                            label = { Text(tag) },
                            trailingIcon = { Icon(Icons.Outlined.Close, null) },
                        )
                    }
                    InputChip(
                        selected = false,
                        onClick = { showAddTags = true },
                        label = { Text(stringResource(SYMR.strings.add_tags)) },
                        leadingIcon = { Icon(Icons.Outlined.Add, null) },
                    )
                }
                FilledTonalButton(
                    onClick = {
                        scope.launch {
                            tracks = getTracks.await(manga.id).mapNotNull { track ->
                                track to (trackerManager.get(track.trackerId) ?: return@mapNotNull null)
                            }.filterNot { (_, tracker) -> tracker is EnhancedTracker }
                            when {
                                tracks.isEmpty() -> context.toast(context.stringResource(SYMR.strings.entry_not_tracked))
                                tracks.size > 1 -> showTrackerSelection = true
                                else -> autofill(tracks.first().first, tracks.first().second)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(SYMR.strings.fill_from_tracker)) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = ::resetTags, modifier = Modifier.weight(1f)) {
                        Text(stringResource(SYMR.strings.reset_tags))
                    }
                    FilledTonalButton(
                        onClick = {
                            title = ""
                            author = ""
                            artist = ""
                            thumbnailUrl = ""
                            description = ""
                            resetTags()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(SYMR.strings.reset_info))
                    }
                }
            }
        },
    )

    if (showTrackerSelection) {
        TrackerSelectDialog(
            tracks = tracks,
            onDismissRequest = { showTrackerSelection = false },
            onTrackerSelect = { tracker, track -> autofill(track, tracker) },
        )
    }

    if (showAddTags) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddTags = false },
            title = { Text(stringResource(SYMR.strings.add_tags)) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text(stringResource(SYMR.strings.multi_tags_comma_separated)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showAddTags = false
                        text.trimOrNull()?.let { new -> tags = tags + new.split(",").mapNotNull { it.trimOrNull() } }
                    },
                ) { Text(stringResource(MR.strings.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showAddTags = false }) { Text(stringResource(MR.strings.action_cancel)) }
            },
        )
    }
}

@Composable
private fun Field(value: String, onValueChange: (String) -> Unit, hint: String, singleLine: Boolean = true) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(hint, maxLines = if (singleLine) 1 else 3) },
        singleLine = singleLine,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun StatusDropdown(selected: Int, onSelect: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        OutlinedButton(onClick = { expanded = true }) {
            Text(stringResource(statusLabels[selected]))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            statusLabels.forEachIndexed { index, label ->
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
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
private fun TrackerSelectDialog(
    tracks: List<Pair<Track, Tracker>>,
    onDismissRequest: () -> Unit,
    onTrackerSelect: (tracker: Tracker, track: Track) -> Unit,
) {
    AlertDialog(
        modifier = Modifier.fillMaxWidth(),
        onDismissRequest = onDismissRequest,
        confirmButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(MR.strings.action_cancel))
            }
        },
        title = {
            Text(stringResource(SYMR.strings.select_tracker))
        },
        text = {
            FlowRow(
                modifier = Modifier.padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                tracks.forEach { (track, tracker) ->
                    TrackLogoIcon(
                        tracker,
                        onClick = {
                            onTrackerSelect(tracker, track)
                            onDismissRequest()
                        },
                    )
                }
            }
        },
    )
}

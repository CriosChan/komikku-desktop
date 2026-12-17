package exh.ui.metadata.adapters

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import eu.kanade.tachiyomi.ui.manga.MangaScreenModel.State
import exh.metadata.metadata.MangaDexSearchMetadata
import exh.ui.metadata.adapters.MetadataUIUtil.getRatingString
import kotlin.math.round

// Desktop version (Compose instead of description_adapter_md.xml)
@Composable
fun MangaDexDescription(state: State.Success, openMetadataViewer: () -> Unit) {
    val context = LocalContext.current
    val meta = state.meta
    if (meta == null || meta !is MangaDexSearchMetadata) return

    val ratingFloat = meta.rating
    MetadataDescription(
        openMetadataViewer = openMetadataViewer,
        rating = ratingFloat?.div(2F),
        ratingText = ratingFloat?.let { (round(it * 100.0) / 100.0).toString() + " - " + getRatingString(context, it) },
    )
}

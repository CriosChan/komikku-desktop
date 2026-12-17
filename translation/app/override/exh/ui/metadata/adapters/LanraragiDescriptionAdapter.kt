package exh.ui.metadata.adapters

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import eu.kanade.tachiyomi.ui.manga.MangaScreenModel.State
import exh.metadata.metadata.LanraragiSearchMetadata
import tachiyomi.core.common.i18n.pluralStringResource
import tachiyomi.i18n.sy.SYMR

// Desktop version (Compose instead of description_adapter_la.xml)
@Composable
fun LanraragiDescription(state: State.Success, openMetadataViewer: () -> Unit) {
    val context = LocalContext.current
    val meta = state.meta
    if (meta == null || meta !is LanraragiSearchMetadata) return

    MetadataDescription(
        openMetadataViewer = openMetadataViewer,
        fields = listOf(
            MetadataField(
                context.pluralStringResource(SYMR.plurals.num_pages, meta.pageCount ?: 1, meta.pageCount ?: 1),
                PagesIcon,
            ),
            MetadataField(meta.extension?.uppercase().orEmpty()),
        ),
    )
}

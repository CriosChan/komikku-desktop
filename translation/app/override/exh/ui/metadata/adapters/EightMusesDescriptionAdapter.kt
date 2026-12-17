package exh.ui.metadata.adapters

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import eu.kanade.tachiyomi.ui.manga.MangaScreenModel.State
import exh.metadata.metadata.EightMusesSearchMetadata
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR

// Desktop version (Compose instead of description_adapter_8m.xml)
@Composable
fun EightMusesDescription(state: State.Success, openMetadataViewer: () -> Unit) {
    val context = LocalContext.current
    val meta = state.meta
    if (meta == null || meta !is EightMusesSearchMetadata) return

    MetadataDescription(
        openMetadataViewer = openMetadataViewer,
        title = meta.title ?: context.stringResource(MR.strings.unknown),
    )
}

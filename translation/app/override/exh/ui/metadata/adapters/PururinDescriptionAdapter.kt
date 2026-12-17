package exh.ui.metadata.adapters

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SdCard
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import eu.kanade.tachiyomi.ui.manga.MangaScreenModel.State
import exh.metadata.metadata.PururinSearchMetadata
import tachiyomi.core.common.i18n.pluralStringResource
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.i18n.sy.SYMR
import kotlin.math.round

// Desktop version (Compose instead of description_adapter_pu.xml)
@Composable
fun PururinDescription(state: State.Success, openMetadataViewer: () -> Unit) {
    val context = LocalContext.current
    val meta = state.meta
    if (meta == null || meta !is PururinSearchMetadata) return

    val tag = meta.tags.find { it.namespace == PururinSearchMetadata.TAG_NAMESPACE_CATEGORY }
    val genre = tag?.let { MetadataUIUtil.getGenreAndColour(context, it.name) }
        ?: (null to (tag?.name ?: context.stringResource(MR.strings.unknown)))
    val ratingFloat = meta.averageRating?.toFloat()

    MetadataDescription(
        openMetadataViewer = openMetadataViewer,
        genre = genre,
        rating = ratingFloat,
        ratingText = (round((ratingFloat ?: 0F) * 100.0) / 100.0).toString() + " - " +
            MetadataUIUtil.getRatingString(context, ratingFloat?.times(2)),
        fields = listOf(
            MetadataField(context.pluralStringResource(SYMR.plurals.num_pages, meta.pages ?: 0, meta.pages ?: 0), PagesIcon),
            MetadataField(meta.fileSize ?: context.stringResource(MR.strings.unknown), Icons.Outlined.SdCard),
            MetadataField(meta.uploaderDisp ?: meta.uploader.orEmpty()),
        ),
    )
}

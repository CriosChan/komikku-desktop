package exh.ui.metadata.adapters

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Book
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import eu.kanade.tachiyomi.ui.manga.MangaScreenModel.State
import exh.metadata.MetadataUtil
import exh.metadata.metadata.NHentaiSearchMetadata
import tachiyomi.core.common.i18n.pluralStringResource
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.i18n.sy.SYMR
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

// Desktop version (Compose instead of description_adapter_nh.xml)
@Composable
fun NHentaiDescription(state: State.Success, openMetadataViewer: () -> Unit) {
    val context = LocalContext.current
    val meta = state.meta
    if (meta == null || meta !is NHentaiSearchMetadata) return

    val categories = meta.tags.filter { it.namespace == NHentaiSearchMetadata.NHENTAI_CATEGORIES_NAMESPACE }
        .takeIf { it.isNotEmpty() }
        ?.joinToString(transform = { it.name })
    val genre = categories?.let { MetadataUIUtil.getGenreAndColour(context, it) }
        ?: (null to (categories ?: context.stringResource(MR.strings.unknown)))
    val pages = meta.pageImagePreviewUrls.size

    MetadataDescription(
        openMetadataViewer = openMetadataViewer,
        genre = genre,
        fields = listOfNotNull(
            meta.favoritesCount?.takeIf { it != 0L }?.let { MetadataField(it.toString(), Icons.Outlined.Book) },
            MetadataField(
                MetadataUtil.EX_DATE_FORMAT.format(
                    ZonedDateTime.ofInstant(Instant.ofEpochSecond(meta.uploadDate ?: 0), ZoneId.systemDefault()),
                ),
            ),
            MetadataField(context.pluralStringResource(SYMR.plurals.num_pages, pages, pages), PagesIcon),
            MetadataField("#" + (meta.nhId ?: 0)),
        ),
    )
}

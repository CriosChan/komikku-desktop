package exh.ui.metadata.adapters

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.SdCard
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import eu.kanade.tachiyomi.ui.manga.MangaScreenModel.State
import exh.metadata.MetadataUtil
import exh.metadata.metadata.EHentaiSearchMetadata
import exh.util.SourceTagsUtil
import tachiyomi.core.common.i18n.pluralStringResource
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.i18n.sy.SYMR
import tachiyomi.presentation.core.icons.FlagEmoji.Companion.getEmojiLangFlag

// Desktop version (Compose instead of description_adapter_eh.xml)
@Composable
fun EHentaiDescription(
    state: State.Success,
    openMetadataViewer: () -> Unit,
    search: (String) -> Unit,
) {
    val context = LocalContext.current
    val meta = state.meta
    if (meta == null || meta !is EHentaiSearchMetadata) return
    val unknown = context.stringResource(MR.strings.unknown)

    val genre = meta.genre?.let { MetadataUIUtil.getGenreAndColour(context, it) }
        ?: (null to (meta.genre ?: unknown))
    val language = (meta.language ?: unknown).let { lang ->
        getEmojiLangFlag(SourceTagsUtil.getLocaleSourceUtil(lang.lowercase())?.toLanguageTag().orEmpty()) + " " + lang
    }
    val length = meta.length ?: 0
    val ratingFloat = meta.averageRating?.toFloat()

    MetadataDescription(
        openMetadataViewer = openMetadataViewer,
        genre = genre,
        rating = ratingFloat,
        ratingText = (ratingFloat ?: 0F).toString() + " - " +
            MetadataUIUtil.getRatingString(context, ratingFloat?.times(2)),
        fields = listOf(
            MetadataField(
                if (meta.translated == true) context.stringResource(SYMR.strings.language_translated, language) else language,
            ),
            MetadataField(context.pluralStringResource(SYMR.plurals.num_pages, length, length), PagesIcon),
            MetadataField(MetadataUtil.humanReadableByteCount(meta.size ?: 0, true), Icons.Outlined.SdCard),
            MetadataField((meta.favorites ?: 0).toString(), Icons.Outlined.Book),
            MetadataField(meta.uploader ?: unknown) { meta.uploader?.let { search("uploader:\"$it\"") } },
            MetadataField(context.stringResource(SYMR.strings.is_visible, meta.visible ?: unknown)),
        ),
    )
}

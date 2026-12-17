package exh.ui.metadata.adapters

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.util.system.copyToClipboard
import exh.util.SourceTagsUtil
import exh.util.SourceTagsUtil.genreTextColor
import tachiyomi.i18n.sy.SYMR
import tachiyomi.presentation.core.i18n.stringResource
import kotlin.math.roundToInt

// Desktop rendering of the gallery-metadata blocks Komikku shows on the manga screen (description_adapter_*.xml there).

internal class MetadataField(
    val text: String,
    val icon: ImageVector? = null,
    val onClick: (() -> Unit)? = null,
)

internal val PagesIcon: ImageVector get() = Icons.AutoMirrored.Outlined.MenuBook

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CopyableText(field: MetadataField, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Row(
        modifier
            .combinedClickable(
                onClick = { field.onClick?.invoke() },
                onLongClick = { context.copyToClipboard(field.text, field.text) },
            )
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        field.icon?.let {
            Icon(it, null, Modifier.size(20.dp).padding(end = 4.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Text(field.text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun MetadataDescription(
    openMetadataViewer: () -> Unit,
    genre: Pair<SourceTagsUtil.GenreColor?, String>? = null,
    title: String? = null,
    rating: Float? = null,
    ratingText: String? = null,
    fields: List<MetadataField> = emptyList(),
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        title?.let {
            CopyableText(MetadataField(it))
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            genre?.let { (color, name) ->
                val background = color?.let { Color(it.color) } ?: MaterialTheme.colorScheme.secondaryContainer
                val foreground = color?.let { Color(genreTextColor(it)) } ?: MaterialTheme.colorScheme.onSecondaryContainer
                val context = LocalContext.current
                @OptIn(ExperimentalFoundationApi::class)
                Text(
                    name,
                    color = foreground,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .background(background, RoundedCornerShape(4.dp))
                        .combinedClickable(onClick = {}, onLongClick = { context.copyToClipboard(name, name) })
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            fields.forEach { CopyableText(it) }
        }
        if (ratingText != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RatingStars(rating ?: 0f)
                CopyableText(MetadataField(ratingText), Modifier.padding(start = 8.dp))
            }
        }
        CopyableText(
            MetadataField(stringResource(SYMR.strings.more_info), Icons.Outlined.Info, openMetadataViewer),
        )
    }
}

/** 5-star bar, [rating] in 0..5. */
@Composable
private fun RatingStars(rating: Float) {
    val filled = (rating.coerceIn(0f, 5f)).roundToInt()
    Row {
        repeat(5) { index ->
            Icon(
                if (index < filled) Icons.Filled.Star else Icons.Outlined.StarOutline,
                null,
                Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

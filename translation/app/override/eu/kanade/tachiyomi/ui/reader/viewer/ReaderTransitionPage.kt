package eu.kanade.tachiyomi.ui.reader.viewer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.reader.ChapterTransition
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.ui.reader.model.ChapterTransition
import tachiyomi.domain.manga.model.Manga
import tachiyomi.source.local.isLocal
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** Chapter transition page (ReaderTransitionView on Android). */
@Composable
fun ReaderTransitionPage(transition: ChapterTransition, manga: Manga?, modifier: Modifier = Modifier) {
    val downloadManager = remember { Injekt.get<DownloadManager>() }
    val goingToChapterDownloaded = remember(transition, manga) {
        manga != null && (
            manga.isLocal() ||
                transition.to?.chapter?.let { goingTo ->
                    downloadManager.isChapterDownloaded(
                        chapterName = goingTo.name,
                        chapterScanlator = goingTo.scanlator,
                        chapterUrl = goingTo.url,
                        mangaTitle = manga.ogTitle,
                        sourceId = manga.source,
                        skipCache = true,
                    )
                } ?: false
            )
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        CompositionLocalProvider(
            LocalTextStyle provides MaterialTheme.typography.bodySmall,
            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
        ) {
            Box(Modifier.widthIn(max = 560.dp).padding(24.dp)) {
                ChapterTransition(
                    transition = transition,
                    currChapterDownloaded = transition.from.pageLoader?.isLocal == true,
                    goingToChapterDownloaded = goingToChapterDownloaded,
                )
            }
        }
    }
}

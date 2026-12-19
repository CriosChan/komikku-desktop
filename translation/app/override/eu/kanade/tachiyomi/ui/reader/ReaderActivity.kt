package eu.kanade.tachiyomi.ui.reader

import android.content.Context
import android.content.Intent
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.core.util.ifSourcesLoaded
import eu.kanade.presentation.reader.ChapterListDialog
import eu.kanade.presentation.reader.OrientationSelectDialog
import eu.kanade.presentation.reader.ReaderContentOverlay
import eu.kanade.presentation.reader.ReaderPageActionsDialog
import eu.kanade.presentation.reader.ReaderPageIndicator
import eu.kanade.presentation.reader.ReadingModeSelectDialog
import eu.kanade.presentation.reader.appbars.NavBarType
import eu.kanade.presentation.reader.appbars.ReaderAppBars
import eu.kanade.presentation.reader.settings.ReaderSettingsDialog
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.model.ViewerChapters
import eu.kanade.tachiyomi.ui.reader.setting.ReaderOrientation
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import eu.kanade.tachiyomi.ui.reader.setting.ReaderSettingsScreenModel
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import eu.kanade.tachiyomi.ui.reader.viewer.ComposeViewer
import eu.kanade.tachiyomi.ui.reader.viewer.pager.PagerConfig
import eu.kanade.tachiyomi.ui.reader.viewer.pager.PagerViewer
import eu.kanade.tachiyomi.ui.reader.viewer.pager.R2LPagerViewer
import eu.kanade.tachiyomi.ui.reader.viewer.pager.VerticalPagerViewer
import eu.kanade.tachiyomi.ui.reader.viewer.webtoon.WebtoonViewer
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.util.lang.launchIO
import tachiyomi.core.common.util.lang.withUIContext
import tachiyomi.core.common.util.lang.launchNonCancellable
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import tachiyomi.i18n.sy.SYMR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * Desktop version of Komikku's reader host. On Android this is the Activity holding the View-based viewers and the
 * Compose overlay; here it holds the [ReaderViewModel] and the Compose viewers, and [ReaderScreen] renders it all.
 * The callbacks the viewers use (onPageSelected, requestPreloadChapter, toggleMenu…) keep their names.
 */
class ReaderActivity internal constructor(
    val context: Context,
    val viewModel: ReaderViewModel,
    val scope: CoroutineScope,
) {
    /** Placeholder for Viewer.getView() (Views aren't drawn on the desktop). */
    val view: View = View(context)

    var isScrollingThroughPages = false

    fun onPageSelected(page: ReaderPage, hasExtraPage: Boolean = false) {
        val currentPageText = if (hasExtraPage) "${page.number}-${page.number + 1}" else "${page.number}"
        viewModel.onPageSelected(page, currentPageText, hasExtraPage)
    }

    fun onPageLongTap(page: ReaderPage, extraPage: ReaderPage? = null) {
        viewModel.openPageDialog(page, extraPage)
    }

    fun requestPreloadChapter(chapter: ReaderChapter) {
        scope.launchIO {
            val wasLoaded = chapter.state is ReaderChapter.State.Loaded
            viewModel.preload(chapter)
            // The view model announces it with a trySend on a rendezvous channel, lost when the collector is busy
            // (a local chapter loads within the same frame as PageChanged): refresh the viewer ourselves.
            if (!wasLoaded && chapter.state is ReaderChapter.State.Loaded) {
                withUIContext {
                    viewModel.state.value.viewerChapters?.let { viewModel.state.value.viewer?.setChapters(it) }
                }
            }
        }
    }

    fun toggleMenu() = viewModel.showMenus(!viewModel.state.value.menuVisible)

    fun showMenu() {
        if (!viewModel.state.value.menuVisible) viewModel.showMenus(true)
    }

    fun hideMenu() {
        if (viewModel.state.value.menuVisible) viewModel.showMenus(false)
    }

    fun moveToPageIndex(index: Int) {
        val viewer = viewModel.state.value.viewer ?: return
        val page = viewModel.state.value.currentChapter?.pages?.getOrNull(index) ?: return
        viewer.moveToPage(page)
    }

    fun loadNextChapter() {
        scope.launch {
            viewModel.loadNextChapter()
            moveToPageIndex(0)
        }
    }

    fun loadPreviousChapter() {
        scope.launch {
            viewModel.loadPreviousChapter()
            moveToPageIndex(0)
        }
    }

    internal fun updateViewer() {
        val prevViewer = viewModel.state.value.viewer
        val newViewer = ReadingMode.toViewer(viewModel.getMangaReadingMode(), this, seedColor = null)
        if (prevViewer != null) {
            if (prevViewer.javaClass == newViewer.javaClass &&
                (prevViewer as? WebtoonViewer)?.isContinuous == (newViewer as? WebtoonViewer)?.isContinuous
            ) {
                return
            }
            prevViewer.destroy()
        }
        viewModel.onViewerLoaded(newViewer)
        viewModel.state.value.viewerChapters?.let(newViewer::setChapters)
    }

    companion object {
        fun newIntent(context: Context, mangaId: Long?, chapterId: Long?/* SY --> */, page: Int? = null/* SY <-- */): Intent {
            return Intent(context, ReaderActivity::class.java).apply {
                putExtra("manga", mangaId)
                putExtra("chapter", chapterId)
                // SY -->
                putExtra("page", page)
                // SY <--
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
        }
    }
}

/** The reader, as a screen of the main navigator. */
class ReaderScreen(
    private val mangaId: Long,
    private val chapterId: Long,
    private val page: Int? = null,
) : Screen() {

    override val key: ScreenKey = "reader-$mangaId-$chapterId-${page ?: -1}"

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = androidx.compose.ui.platform.LocalContext.current
        val readerPreferences = remember { Injekt.get<ReaderPreferences>() }

        val store = remember { ViewModelStore() }
        val viewModel = remember {
            ViewModelProvider.create(
                store,
                object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(
                        modelClass: kotlin.reflect.KClass<T>,
                        extras: androidx.lifecycle.viewmodel.CreationExtras,
                    ): T = ReaderViewModel(SavedStateHandle()) as T
                },
            )[ReaderViewModel::class]
        }
        val hostScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main) }
        val host = remember { ReaderActivity(context, viewModel, hostScope) }
        DisposableEffect(Unit) {
            onDispose {
                viewModel.state.value.viewer?.destroy()
                viewModel.onActivityFinish()
                hostScope.cancel()
                store.clear()
            }
        }

        LaunchedEffect(Unit) {
            hostScope.launchNonCancellable {
                val result = viewModel.init(mangaId, chapterId, page)
                if (!result.getOrDefault(false)) {
                    val error = result.exceptionOrNull() ?: IllegalStateException("Unknown err")
                    logcat(LogPriority.ERROR, error)
                    context.toast(error.message)
                    navigator.pop()
                }
            }
        }
        LaunchedEffect(Unit) {
            viewModel.state.map { it.manga }.distinctUntilChanged().filterNotNull().collect { host.updateViewer() }
        }
        LaunchedEffect(Unit) {
            viewModel.state.map { it.viewerChapters }.distinctUntilChanged().filterNotNull()
                .collect { chapters -> viewModel.state.value.viewer?.setChapters(chapters) }
        }
        LaunchedEffect(Unit) {
            viewModel.state.map { it.isLoadingAdjacentChapter }.distinctUntilChanged()
                .collect { if (it) viewModel.showLoadingDialog() else viewModel.closeDialog() }
        }
        LaunchedEffect(Unit) {
            viewModel.eventFlow.collect { event ->
                when (event) {
                    ReaderViewModel.Event.ReloadViewerChapters ->
                        viewModel.state.value.viewerChapters?.let { viewModel.state.value.viewer?.setChapters(it) }
                    is ReaderViewModel.Event.SavedImage -> when (val result = event.result) {
                        is ReaderViewModel.SaveImageResult.Success -> context.toast(MR.strings.picture_saved)
                        is ReaderViewModel.SaveImageResult.Error -> logcat(LogPriority.ERROR, result.error)
                    }
                    is ReaderViewModel.Event.SetCoverResult -> context.toast(
                        when (event.result) {
                            ReaderViewModel.SetAsCoverResult.Success -> MR.strings.cover_updated
                            ReaderViewModel.SetAsCoverResult.AddToLibraryFirst -> MR.strings.notification_first_add_to_library
                            ReaderViewModel.SetAsCoverResult.Error -> MR.strings.notification_cover_update_failed
                        },
                    )
                    else -> Unit
                }
            }
        }

        val state by viewModel.state.collectAsState()
        val readerTheme by readerPreferences.readerTheme.collectAsState()
        val background = when (readerTheme) {
            0 -> Color.White
            2 -> Color(0xFF202125)
            else -> Color.Black
        }
        val focusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) { focusRequester.requestFocus() }
        DisposableEffect(Unit) {
            val keys = { event: androidx.compose.ui.input.key.KeyEvent ->
                handleKey(event, host, viewModel) { navigator.pop() }
            }
            komikku.desktop.shell.KeyNav.screenKeys = keys
            onDispose { if (komikku.desktop.shell.KeyNav.screenKeys === keys) komikku.desktop.shell.KeyNav.screenKeys = null }
        }

        Box(
            Modifier
                .fillMaxSize()
                .background(background)
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { event -> handleKey(event, host, viewModel) { navigator.pop() } },
        ) {
            (state.viewer as? ComposeViewer)?.Content()
            Overlay(host, viewModel, state, readerPreferences, onBack = { navigator.pop() }) {
                viewModel.manga?.id?.let { id ->
                    navigator.pop()
                    navigator.push(MangaScreen(id))
                }
            }
        }
    }

    private fun handleKey(
        event: androidx.compose.ui.input.key.KeyEvent,
        host: ReaderActivity,
        viewModel: ReaderViewModel,
        onBack: () -> Unit,
    ): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        val viewer = viewModel.state.value.viewer as? ComposeViewer ?: return false
        val rtl = viewer is R2LPagerViewer
        val webtoon = viewer as? WebtoonViewer
        when (event.key) {
            Key.DirectionRight -> if (rtl) viewer.moveToPrevious() else viewer.moveToNext()
            Key.DirectionLeft -> if (rtl) viewer.moveToNext() else viewer.moveToPrevious()
            Key.DirectionDown -> webtoon?.scrollStep(true) ?: viewer.moveToNext()
            Key.DirectionUp -> webtoon?.scrollStep(false) ?: viewer.moveToPrevious()
            Key.PageDown, Key.Spacebar -> viewer.moveToNext()
            Key.PageUp -> viewer.moveToPrevious()
            Key.N -> host.loadNextChapter()
            Key.P -> host.loadPreviousChapter()
            Key.M, Key.Enter -> host.toggleMenu()
            Key.Escape, Key.Backspace -> {
                if (viewModel.state.value.dialog != null) viewModel.closeDialog() else onBack()
            }
            else -> return false
        }
        return true
    }

    @Composable
    private fun Overlay(
        host: ReaderActivity,
        viewModel: ReaderViewModel,
        state: ReaderViewModel.State,
        readerPreferences: ReaderPreferences,
        onBack: () -> Unit,
        onOpenManga: () -> Unit,
    ) {
        val context = androidx.compose.ui.platform.LocalContext.current
        val showPageNumber by readerPreferences.showPageNumber.collectAsState()
        val settingsScreenModel = remember {
            ReaderSettingsScreenModel(
                readerState = viewModel.state,
                onChangeReadingMode = viewModel::setMangaReadingMode,
                onChangeOrientation = viewModel::setMangaOrientationType,
            )
        }

        Box(modifier = Modifier.fillMaxSize()) {
            if (!state.menuVisible && showPageNumber) {
                ReaderPageIndicator(
                    currentPage = state.currentPageText,
                    totalPages = state.totalPages,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp),
                )
            }

            val colorOverlayEnabled by readerPreferences.colorFilter.collectAsState()
            val colorOverlay by readerPreferences.colorFilterValue.collectAsState()
            val colorOverlayMode by readerPreferences.colorFilterMode.collectAsState()
            ReaderContentOverlay(
                brightness = state.brightnessOverlayValue,
                color = colorOverlay.takeIf { colorOverlayEnabled },
                colorBlendMode = ReaderPreferences.ColorFilterMode.getOrNull(colorOverlayMode)?.second,
            )

            AppBars(host, viewModel, state, readerPreferences, onBack, onOpenManga)
        }

        val onDismissRequest = viewModel::closeDialog
        when (state.dialog) {
            is ReaderViewModel.Dialog.Loading -> AlertDialog(
                onDismissRequest = {},
                confirmButton = {},
                text = {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        Text(stringResource(MR.strings.loading))
                    }
                },
            )
            is ReaderViewModel.Dialog.Settings -> ReaderSettingsDialog(
                onDismissRequest = onDismissRequest,
                onShowMenus = { viewModel.showMenus(true) },
                onHideMenus = { viewModel.showMenus(false) },
                screenModel = settingsScreenModel,
            )
            is ReaderViewModel.Dialog.ReadingModeSelect -> ReadingModeSelectDialog(
                onDismissRequest = onDismissRequest,
                screenModel = settingsScreenModel,
                onChange = { stringRes -> context.toast(stringRes) },
            )
            is ReaderViewModel.Dialog.OrientationModeSelect -> OrientationSelectDialog(
                onDismissRequest = onDismissRequest,
                screenModel = settingsScreenModel,
                onChange = { stringRes -> context.toast(stringRes) },
            )
            is ReaderViewModel.Dialog.PageActions -> ReaderPageActionsDialog(
                onDismissRequest = onDismissRequest,
                onSetAsCover = viewModel::setAsCover,
                onShare = viewModel::shareImage,
                onSave = viewModel::saveImage,
                onShareCombined = viewModel::shareImages,
                onSaveCombined = viewModel::saveImages,
                hasExtraPage = (state.dialog as? ReaderViewModel.Dialog.PageActions)?.extraPage != null,
            )
            is ReaderViewModel.Dialog.ChapterList -> {
                var chapters by remember { mutableStateOf(viewModel.getChapters().toImmutableList()) }
                ChapterListDialog(
                    onDismissRequest = onDismissRequest,
                    screenModel = settingsScreenModel,
                    chapters = chapters,
                    onClickChapter = {
                        viewModel.loadNewChapterFromDialog(it)
                        onDismissRequest()
                    },
                    onBookmark = { chapter ->
                        viewModel.toggleBookmark(chapter.id, !chapter.bookmark)
                        chapters = chapters.map {
                            if (it.chapter.id == chapter.id) it.copy(chapter = chapter.copy(bookmark = !chapter.bookmark)) else it
                        }.toImmutableList()
                    },
                    state.dateRelativeTime,
                    onDownloadAction = { chapter, action -> viewModel.handleDownloadAction(chapter, action) },
                )
            }
            ReaderViewModel.Dialog.AutoScrollHelp -> HelpDialog(SYMR.strings.eh_autoscroll_help, SYMR.strings.eh_autoscroll_help_message, onDismissRequest)
            ReaderViewModel.Dialog.BoostPageHelp -> HelpDialog(SYMR.strings.eh_boost_page_help, SYMR.strings.eh_boost_page_help_message, onDismissRequest)
            ReaderViewModel.Dialog.RetryAllHelp -> HelpDialog(SYMR.strings.eh_retry_all_help, SYMR.strings.eh_retry_all_help_message, onDismissRequest)
            null -> {}
        }
    }

    @Composable
    private fun HelpDialog(
        title: dev.icerock.moko.resources.StringResource,
        message: dev.icerock.moko.resources.StringResource,
        onDismissRequest: () -> Unit,
    ) {
        AlertDialog(
            onDismissRequest = onDismissRequest,
            confirmButton = { TextButton(onClick = onDismissRequest) { Text(stringResource(MR.strings.action_ok)) } },
            title = { Text(stringResource(title)) },
            text = { Text(stringResource(message)) },
        )
    }

    @Composable
    private fun AppBars(
        host: ReaderActivity,
        viewModel: ReaderViewModel,
        state: ReaderViewModel.State,
        readerPreferences: ReaderPreferences,
        onBack: () -> Unit,
        onOpenManga: () -> Unit,
    ) {
        if (!ifSourcesLoaded()) return
        val source = viewModel.getSource()
        val isHttpSource = source is HttpSource

        val cropBorderPaged by readerPreferences.cropBorders.collectAsState()
        val cropBorderWebtoon by readerPreferences.cropBordersWebtoon.collectAsState()
        val cropBorderContinuousVertical by readerPreferences.cropBordersContinuousVertical.collectAsState()
        val readingMode = viewModel.getMangaReadingMode()
        val cropEnabled = when {
            ReadingMode.isPagerType(readingMode) -> cropBorderPaged
            ReadingMode.WEBTOON.flagValue == readingMode -> cropBorderWebtoon
            else -> cropBorderContinuousVertical
        }
        val readerBottomButtons by readerPreferences.readerBottomButtons.changes().map { it.toImmutableSet() }
            .collectAsState(persistentSetOf())
        val dualPageSplitPaged by readerPreferences.dualPageSplitPaged.collectAsState()
        val forceHorizontalSeekbar by readerPreferences.forceHorizontalSeekbar.collectAsState()
        val leftHandedVerticalSeekbar by readerPreferences.leftVerticalSeekbar.collectAsState()
        val viewerIsVertical = state.viewer is WebtoonViewer || state.viewer is VerticalPagerViewer
        val navBarType = when {
            forceHorizontalSeekbar || !viewerIsVertical -> NavBarType.Bottom
            leftHandedVerticalSeekbar -> NavBarType.VerticalLeft
            else -> NavBarType.VerticalRight
        }
        val chapterUrl by androidx.compose.runtime.produceState<String?>(null, state.currentChapter) {
            value = runCatching { viewModel.getChapterUrl() }.getOrNull()
        }
        val context = androidx.compose.ui.platform.LocalContext.current

        ReaderAppBars(
            visible = state.menuVisible,
            mangaTitle = state.manga?.title,
            chapterTitle = state.currentChapter?.chapter?.name,
            navigateUp = onBack,
            onClickTopAppBar = onOpenManga,
            bookmarked = state.bookmarked,
            onToggleBookmarked = viewModel::toggleChapterBookmark,
            onOpenInWebView = fun() {
                val url = chapterUrl ?: return
                context.startActivity(
                    eu.kanade.tachiyomi.ui.webview.WebViewActivity.newIntent(context, url, source?.id, state.manga?.title),
                )
            }.takeIf { isHttpSource },
            onOpenInBrowser = fun() {
                val url = chapterUrl ?: return
                context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
            }.takeIf { isHttpSource },
            onShare = fun() {
                val url = chapterUrl ?: return
                context.startActivity(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, url))
                context.toast(MR.strings.copied_to_clipboard)
            }.takeIf { isHttpSource },
            viewer = state.viewer,
            onNextChapter = host::loadNextChapter,
            enabledNext = state.viewerChapters?.nextChapter != null,
            onPreviousChapter = host::loadPreviousChapter,
            enabledPrevious = state.viewerChapters?.prevChapter != null,
            currentPage = state.currentPage,
            totalPages = state.totalPages,
            onPageIndexChange = {
                host.isScrollingThroughPages = true
                host.moveToPageIndex(it)
            },
            readingMode = ReadingMode.fromPreference(viewModel.getMangaReadingMode(resolveDefault = false)),
            onClickReadingMode = viewModel::openReadingModeSelectDialog,
            orientation = ReaderOrientation.fromPreference(viewModel.getMangaOrientation(resolveDefault = false)),
            onClickOrientation = viewModel::openOrientationModeSelectDialog,
            cropEnabled = cropEnabled,
            onClickCropBorder = {
                val enabled = viewModel.toggleCropBorders()
                context.toast(if (enabled) MR.strings.on else MR.strings.off)
            },
            onClickSettings = viewModel::openSettingsDialog,
            isExhToolsVisible = state.ehUtilsVisible,
            onSetExhUtilsVisibility = viewModel::showEhUtils,
            isAutoScroll = state.autoScroll,
            isAutoScrollEnabled = state.isAutoScrollEnabled,
            onToggleAutoscroll = viewModel::toggleAutoScroll,
            autoScrollFrequency = state.ehAutoscrollFreq,
            onSetAutoScrollFrequency = viewModel::setAutoScrollFrequency,
            onClickAutoScrollHelp = viewModel::openAutoScrollHelpDialog,
            onClickRetryAll = {
                viewModel.state.value.viewerChapters?.currChapter?.pages?.forEach { page ->
                    if (page.status is eu.kanade.tachiyomi.source.model.Page.State.Error) page.chapter.pageLoader?.retryPage(page)
                }
            },
            onClickRetryAllHelp = viewModel::openRetryAllHelp,
            onClickBoostPage = {},
            onClickBoostPageHelp = viewModel::openBoostPageHelp,
            currentPageText = state.currentPageText,
            navBarType = navBarType,
            enabledButtons = readerBottomButtons,
            currentReadingMode = ReadingMode.fromPreference(viewModel.getMangaReadingMode(resolveDefault = true)),
            dualPageSplitEnabled = dualPageSplitPaged,
            doublePages = state.doublePages,
            onClickChapterList = viewModel::openChapterListDialog,
            onClickPageLayout = {
                if (readerPreferences.pageLayout.get() == PagerConfig.PageLayout.AUTOMATIC) {
                    (state.viewer as? PagerViewer)?.let { it.reloadLayout(!it.config.doublePages, force = true) }
                } else {
                    readerPreferences.pageLayout.set(1 - readerPreferences.pageLayout.get())
                }
            },
            onClickShiftPage = { (state.viewer as? PagerViewer)?.shiftDoublePages() },
        )
    }
}

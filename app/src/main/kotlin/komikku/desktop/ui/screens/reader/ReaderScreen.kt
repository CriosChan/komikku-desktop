package komikku.desktop.ui.screens.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import komikku.desktop.ui.components.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import komikku.desktop.AppContainer
import komikku.desktop.download.ReaderPage
import komikku.desktop.prefs.ImageScale
import komikku.desktop.prefs.ReadingMode
import komikku.desktop.ui.components.LocalWindowActions
import komikku.desktop.ui.components.formatChapterNumber
import komikku.desktop.ui.nav.LocalNavigator
import komikku.desktop.ui.nav.rememberScreenModel
import komikku.desktop.ui.screens.library.SwitchRow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ReaderScreen(
    mangaId: Long,
    chapterId: Long,
) {
    val model = rememberScreenModel("reader-$chapterId") { ReaderModel(mangaId, chapterId) }
    val state by model.state.collectAsState()
    val navigator = LocalNavigator.current
    val window = LocalWindowActions.current
    val prefs = AppContainer.prefs
    val scale by prefs.imageScale.flow.collectAsState()
    val background by prefs.readerBackground.flow.collectAsState()
    val showPageNumber by prefs.readerShowPageNumber.flow.collectAsState()
    val invertClicks by prefs.readerInvertClicks.flow.collectAsState()
    var menuVisible by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var goToPageOpen by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    DisposableEffect(Unit) {
        val enteredFullscreen = prefs.readerFullscreen.get() && !window.isFullscreen
        if (enteredFullscreen) window.toggleFullscreen()
        onDispose { if (enteredFullscreen && window.isFullscreen) window.toggleFullscreen() }
    }
    LaunchedEffect(state.loading, settingsOpen, goToPageOpen) { runCatching { focus.requestFocus() } }

    val bg =
        when (background) {
            0 -> Color.White
            1 -> Color(0xFF303030)
            else -> Color.Black
        }
    val fg = if (background == 0) Color.Black else Color.White
    val rtl = state.mode == ReadingMode.RightToLeft
    // "Forward" step on the horizontal axis: with RTL, the left side goes forward.
    val horizontalSign = if (rtl) -1 else 1
    val dual by prefs.readerDualPage.flow.collectAsState()
    val step = if (dual && state.mode.isPaged) 2 else 1

    Box(
        Modifier
            .fillMaxSize()
            .background(bg)
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val webtoon = !state.mode.isPaged
                when (e.key) {
                    Key.DirectionRight -> if (!webtoon) model.move(step * horizontalSign).let { true } else false
                    Key.DirectionLeft -> if (!webtoon) model.move(-step * horizontalSign).let { true } else false
                    Key.DirectionDown, Key.PageDown, Key.J -> if (!webtoon) model.move(step).let { true } else false
                    Key.DirectionUp, Key.PageUp, Key.K -> if (!webtoon) model.move(-step).let { true } else false
                    Key.Spacebar -> if (!webtoon) model.move(if (e.isShiftPressed) -step else step).let { true } else false
                    Key.MoveHome -> model.goTo(0).let { true }
                    Key.MoveEnd -> model.goTo(state.pages.lastIndex).let { true }
                    Key.N, Key.RightBracket -> state.nextChapter?.let { model.openChapter(it.id, false) }.let { true }
                    Key.P, Key.LeftBracket -> state.previousChapter?.let { model.openChapter(it.id, false) }.let { true }
                    Key.M, Key.Enter -> (!menuVisible).also { menuVisible = it }.let { true }
                    Key.B -> model.toggleBookmark().let { true }
                    Key.G -> if (e.isCtrlPressed) goToPageOpen.also { goToPageOpen = true }.let { true } else false
                    Key.F, Key.F11 -> window.toggleFullscreen().let { true }
                    Key.Escape, Key.Backspace ->
                        if (menuVisible) {
                            menuVisible = false
                        } else {
                            navigator.pop()
                        }.let { true }
                    else -> false
                }
            },
    ) {
        when {
            state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            state.error != null && state.pages.isEmpty() ->
                ChapterMessage(
                    title = "Impossible de charger le chapitre",
                    message = state.error!!,
                    fg = fg,
                    onPrevious = state.previousChapter?.let { { model.openChapter(it.id, true) } },
                    onNext = state.nextChapter?.let { { model.openChapter(it.id, false) } },
                    onRetry = { state.chapter?.let { model.openChapter(it.id, false) } },
                    modifier = Modifier.align(Alignment.Center),
                )
            state.transition != null -> TransitionPage(state, fg, model, Modifier.fillMaxSize())
            state.mode.isPaged ->
                PagedViewer(
                    model = model,
                    state = state,
                    scale = scale,
                    dual = dual,
                    fg = fg,
                    onTap = { fraction ->
                        val third = when {
                            fraction < 0.33f -> -1
                            fraction > 0.66f -> 1
                            else -> 0
                        }
                        if (third == 0) {
                            menuVisible = !menuVisible
                        } else {
                            val dir = third * horizontalSign * if (invertClicks) -1 else 1
                            model.move(dir * step)
                        }
                    },
                )
            else -> WebtoonViewer(model, state, fg, onTap = { menuVisible = !menuVisible })
        }

        if (showPageNumber && state.pages.isNotEmpty() && !menuVisible && state.transition == null) {
            Text(
                "${state.currentPage + 1} / ${state.pages.size}",
                color = fg,
                style = MaterialTheme.typography.labelMedium,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 6.dp)
                        .background(bg.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }

        AnimatedVisibility(menuVisible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
            Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    komikku.desktop.ui.components.TooltipIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Retour") { navigator.pop() }
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text(state.manga?.title.orEmpty(), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        Text(state.chapter?.name.orEmpty(), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                    komikku.desktop.ui.components.TooltipIconButton(
                        if (state.chapter?.bookmark == true) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        "Marque-page (B)",
                    ) { model.toggleBookmark() }
                    komikku.desktop.ui.components.TooltipIconButton(
                        if (window.isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                        "Plein écran (F)",
                    ) { window.toggleFullscreen() }
                    komikku.desktop.ui.components.TooltipIconButton(Icons.Filled.Settings, "Paramètres du lecteur") { settingsOpen = true }
                }
            }
        }
        AnimatedVisibility(menuVisible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
            Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    komikku.desktop.ui.components.TooltipIconButton(
                        Icons.Filled.SkipPrevious,
                        "Chapitre précédent (P)",
                        enabled = state.previousChapter != null,
                    ) { state.previousChapter?.let { model.openChapter(it.id, false) } }
                    Text("${state.currentPage + 1}", modifier = Modifier.clickable { goToPageOpen = true }.padding(8.dp))
                    if (state.pages.size > 1) {
                        // Slider direction follows the reading direction.
                        val value = if (rtl) state.pages.lastIndex - state.currentPage else state.currentPage
                        Slider(
                            value = value.toFloat(),
                            onValueChange = {
                                val v = it.toInt()
                                model.goTo(if (rtl) state.pages.lastIndex - v else v)
                            },
                            valueRange = 0f..state.pages.lastIndex.toFloat(),
                            steps = (state.pages.size - 2).coerceAtLeast(0),
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    Text("${state.pages.size}", modifier = Modifier.padding(8.dp))
                    komikku.desktop.ui.components.TooltipIconButton(
                        Icons.Filled.SkipNext,
                        "Chapitre suivant (N)",
                        enabled = state.nextChapter != null,
                    ) { state.nextChapter?.let { model.openChapter(it.id, false) } }
                }
            }
        }
    }

    if (settingsOpen) ReaderSettingsDialog(model, state.mode) { settingsOpen = false }
    if (goToPageOpen) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { goToPageOpen = false },
            title = { Text("Aller à la page") },
            text = { OutlinedTextField(text, { text = it.filter(Char::isDigit) }, singleLine = true, label = { Text("1 – ${state.pages.size}") }) },
            confirmButton = {
                TextButton(onClick = {
                    text.toIntOrNull()?.let { model.goTo((it - 1).coerceIn(0, state.pages.lastIndex)) }
                    goToPageOpen = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { goToPageOpen = false }) { Text("Annuler") } },
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun PagedViewer(
    model: ReaderModel,
    state: ReaderState,
    scale: ImageScale,
    dual: Boolean,
    fg: Color,
    onTap: (Float) -> Unit,
) {
    val pages = state.pages
    val current = pages.getOrNull(state.currentPage) ?: return
    val currentState by model.pageState(current).collectAsState()
    val invertDual by AppContainer.prefs.readerDualPageInvert.flow.collectAsState()
    val smooth by AppContainer.prefs.readerSmoothScaling.flow.collectAsState()
    val second =
        if (dual && state.mode != ReadingMode.Vertical && (currentState as? PageState.Ready)?.isWide == false && state.currentPage > 0) {
            pages.getOrNull(state.currentPage + 1)
        } else {
            null
        }
    val secondState = second?.let { model.pageState(it).collectAsState().value }
    val showSecond = secondState !is PageState.Ready || !secondState.isWide
    var wheelAccumulator by remember { mutableStateOf(0f) }
    val scrollable = scale == ImageScale.FitWidth || scale == ImageScale.OriginalSize
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()
    LaunchedEffect(state.currentPage) {
        vScroll.scrollTo(0)
        hScroll.scrollTo(0)
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { onTap(it.x / size.width) } }
            .onPointerEvent(PointerEventType.Scroll) { e ->
                val dy = e.changes.first().scrollDelta.y
                if (scrollable && vScroll.maxValue > 0) {
                    val atEnd = dy > 0 && vScroll.value >= vScroll.maxValue
                    val atStart = dy < 0 && vScroll.value <= 0
                    if (!atEnd && !atStart) return@onPointerEvent
                }
                wheelAccumulator += dy
                if (wheelAccumulator >= 1f) {
                    model.move(if (second != null && showSecond) 2 else 1)
                    wheelAccumulator = 0f
                } else if (wheelAccumulator <= -1f) {
                    model.move(-1)
                    wheelAccumulator = 0f
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val quality = if (smooth) FilterQuality.High else FilterQuality.None
        val content: @Composable (ReaderPage, PageState, Modifier) -> Unit = { page, ps, mod ->
            when (ps) {
                PageState.Loading -> Box(mod.fillMaxHeight(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                is PageState.Error -> PageError(ps.message, fg, mod) { model.retry(page) }
                is PageState.Ready ->
                    when (scale) {
                        ImageScale.FitScreen -> Image(ps.image, null, mod.fillMaxHeight(), contentScale = ContentScale.Fit, filterQuality = quality)
                        ImageScale.FitHeight -> Image(ps.image, null, mod.fillMaxHeight(), contentScale = ContentScale.FillHeight, filterQuality = quality)
                        ImageScale.FitWidth ->
                            Image(
                                ps.image,
                                null,
                                mod.fillMaxWidth().aspectRatio(ps.image.width / ps.image.height.toFloat().coerceAtLeast(1f)),
                                contentScale = ContentScale.FillWidth,
                                filterQuality = quality,
                            )
                        ImageScale.OriginalSize -> Image(ps.image, null, mod, contentScale = ContentScale.None, filterQuality = quality)
                    }
            }
        }
        val viewportWidth = maxWidth
        val scrollMod =
            if (scrollable) {
                Modifier.verticalScroll(vScroll).horizontalScroll(hScroll)
            } else {
                Modifier
            }
        if (second != null && secondState != null && showSecond) {
            // Two pages side by side; order follows the reading direction (optionally inverted).
            val ltr = (state.mode == ReadingMode.LeftToRight) != invertDual
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                val left = if (ltr) current to currentState else second to secondState
                val right = if (ltr) second to secondState else current to currentState
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterEnd) {
                    content(left.first, left.second, Modifier)
                }
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                    content(right.first, right.second, Modifier)
                }
            }
        } else {
            Box(Modifier.fillMaxSize().then(scrollMod), contentAlignment = Alignment.Center) {
                content(current, currentState, if (scale == ImageScale.FitWidth) Modifier.width(viewportWidth) else Modifier)
            }
        }
    }
}

@Composable
private fun WebtoonViewer(
    model: ReaderModel,
    state: ReaderState,
    fg: Color,
    onTap: () -> Unit,
) {
    val prefs = AppContainer.prefs
    val padding by prefs.readerWebtoonPadding.flow.collectAsState()
    val gap by prefs.readerWebtoonGap.flow.collectAsState()
    val scrollAmount by prefs.readerScrollAmount.flow.collectAsState()
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = state.currentPage + 1)
    val scope = rememberCoroutineScope()
    val withGaps = gap || state.mode == ReadingMode.ContinuousVertical
    val focus = remember { FocusRequester() }

    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }.distinctUntilChanged().collect { idx ->
            val page = (idx - 1).coerceIn(0, state.pages.lastIndex)
            model.onScrolledTo(page)
        }
    }
    // Slider / "go to page" jumps.
    LaunchedEffect(state.currentPage) {
        val target = state.currentPage + 1
        if (listState.firstVisibleItemIndex != target && kotlin.math.abs(listState.firstVisibleItemIndex - target) > 1) {
            listState.scrollToItem(target)
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewport = maxHeight
        LazyColumn(
            state = listState,
            modifier =
                Modifier
                    .fillMaxSize()
                    .focusRequester(focus)
                    .focusable()
                    .onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val delta =
                            when (e.key) {
                                Key.DirectionDown, Key.PageDown, Key.Spacebar, Key.J -> if (e.isShiftPressed) -1 else 1
                                Key.DirectionUp, Key.PageUp, Key.K -> -1
                                else -> return@onPreviewKeyEvent false
                            }
                        scope.launch {
                            val px = listState.layoutInfo.viewportSize.height * scrollAmount / 100f
                            listState.animateScrollBy(delta * px)
                        }
                        true
                    }.pointerInput(Unit) { detectTapGestures { onTap() } },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item(key = "prev") {
                WebtoonTransition(
                    text = state.previousChapter?.let { "Précédent : ${it.name}" } ?: "Il n'y a pas de chapitre précédent",
                    fg = fg,
                    button = state.previousChapter?.let { { model.openChapter(it.id, true) } },
                )
            }
            itemsIndexed(state.pages, key = { _, p -> p.key }) { _, page ->
                val ps by model.pageState(page).collectAsState()
                Box(
                    Modifier
                        .fillMaxWidth(1f - padding.coerceIn(0, 40) / 100f)
                        .padding(bottom = if (withGaps) 12.dp else 0.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    when (val s = ps) {
                        PageState.Loading -> Box(Modifier.fillMaxWidth().height(viewport), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        is PageState.Error -> PageError(s.message, fg, Modifier.height(viewport / 2)) { model.retry(page) }
                        is PageState.Ready ->
                            Image(
                                s.image,
                                null,
                                Modifier.fillMaxWidth().aspectRatio(s.image.width / s.image.height.toFloat().coerceAtLeast(1f)),
                                contentScale = ContentScale.FillWidth,
                                filterQuality = FilterQuality.High,
                            )
                    }
                }
            }
            item(key = "next") {
                WebtoonTransition(
                    text = state.nextChapter?.let { "Suivant : ${it.name}" } ?: "Il n'y a pas de chapitre suivant",
                    fg = fg,
                    button = state.nextChapter?.let { { model.openChapter(it.id, false) } },
                )
            }
        }
    }
}

@Composable
private fun WebtoonTransition(
    text: String,
    fg: Color,
    button: (() -> Unit)?,
) {
    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, color = fg, textAlign = TextAlign.Center)
        if (button != null) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = button) { Text("Ouvrir") }
        }
    }
}

@Composable
private fun TransitionPage(
    state: ReaderState,
    fg: Color,
    model: ReaderModel,
    modifier: Modifier,
) {
    val atEnd = (state.transition ?: 0) >= state.pages.size
    val current = state.chapter
    val other = if (atEnd) state.nextChapter else state.previousChapter
    Box(modifier.pointerInput(atEnd) { detectTapGestures { model.move(if (atEnd) 1 else -1) } }, contentAlignment = Alignment.Center) {
        Column(Modifier.width(420.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (atEnd) "Terminé :" else "Actuel :", color = fg.copy(alpha = 0.7f))
            Text(current?.name.orEmpty(), color = fg, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            if (other == null) {
                Text(if (atEnd) "Il n'y a pas de chapitre suivant" else "Il n'y a pas de chapitre précédent", color = fg)
            } else {
                Text(if (atEnd) "Suivant :" else "Précédent :", color = fg.copy(alpha = 0.7f))
                Text(other.name, color = fg, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                val gap =
                    if (current != null && current.isRecognizedNumber && other.isRecognizedNumber) {
                        kotlin.math.abs(other.chapterNumber - current.chapterNumber) - 1
                    } else {
                        0.0
                    }
                if (gap >= 1) {
                    Text(
                        "⚠ ${formatChapterNumber(gap)} chapitre(s) manquant(s)",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                Spacer(Modifier.height(16.dp))
                Button(onClick = { model.openChapter(other.id, fromEnd = !atEnd) }) { Text("Ouvrir") }
            }
        }
    }
}

@Composable
private fun PageError(
    message: String,
    fg: Color,
    modifier: Modifier,
    onRetry: () -> Unit,
) {
    Column(modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("Erreur de chargement de la page", color = fg)
        Text(message, color = fg.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onRetry) { Text("Réessayer") }
    }
}

@Composable
private fun ChapterMessage(
    title: String,
    message: String,
    fg: Color,
    onPrevious: (() -> Unit)?,
    onNext: (() -> Unit)?,
    onRetry: () -> Unit,
    modifier: Modifier,
) {
    Column(modifier.width(480.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = fg, style = MaterialTheme.typography.titleMedium)
        Text(message, color = fg.copy(alpha = 0.7f), textAlign = TextAlign.Center, modifier = Modifier.padding(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onPrevious != null) OutlinedButton(onClick = onPrevious) { Text("Précédent") }
            Button(onClick = onRetry) { Text("Réessayer") }
            if (onNext != null) OutlinedButton(onClick = onNext) { Text("Suivant") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderSettingsDialog(
    model: ReaderModel,
    mode: ReadingMode,
    onDismiss: () -> Unit,
) {
    val prefs = AppContainer.prefs
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } },
        title = { Text("Paramètres du lecteur") },
        text = {
            Column(Modifier.width(460.dp).verticalScroll(rememberScrollState())) {
                EnumDropdown("Mode de lecture (cette série)", mode, ReadingMode.entries, { it.label }) { model.setMode(it) }
                TextButton(onClick = { model.resetModeToDefault() }) { Text("Utiliser le mode par défaut") }
                val scale by prefs.imageScale.flow.collectAsState()
                EnumDropdown("Échelle", scale, ImageScale.entries, { it.label }) { prefs.imageScale.set(it) }
                val bgValue by prefs.readerBackground.flow.collectAsState()
                EnumDropdown("Fond", bgValue, listOf(0, 1, 2), { listOf("Blanc", "Gris", "Noir")[it] }) { prefs.readerBackground.set(it) }
                SwitchRow("Afficher le numéro de page", prefs.readerShowPageNumber)
                SwitchRow("Plein écran à l'ouverture", prefs.readerFullscreen)
                SwitchRow("Double page", prefs.readerDualPage, "En mode paginé, affiche deux pages côte à côte")
                SwitchRow("Inverser l'ordre des doubles pages", prefs.readerDualPageInvert)
                SwitchRow("Inverser les zones de clic", prefs.readerInvertClicks)
                SwitchRow("Lissage des images", prefs.readerSmoothScaling)
                SwitchRow("Espace entre les pages (webtoon)", prefs.readerWebtoonGap)
                SwitchRow("Toujours afficher la transition de chapitre", prefs.readerAlwaysShowChapterTransition)
                SwitchRow("Ignorer les chapitres lus", prefs.readerSkipRead)
                SwitchRow("Ignorer les chapitres en double", prefs.readerSkipDuplicate)
                val pad by prefs.readerWebtoonPadding.flow.collectAsState()
                Text("Marges latérales webtoon : $pad %")
                Slider(pad.toFloat(), { prefs.readerWebtoonPadding.set(it.toInt()) }, valueRange = 0f..40f, steps = 7)
                Text(
                    "Raccourcis : ←/→ pages, ↑/↓ défilement, N/P chapitre suivant/précédent, M menu, B marque-page, F plein écran, Ctrl+G aller à la page, Échap retour.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> EnumDropdown(
    label: String,
    value: T,
    options: List<T>,
    name: (T) -> String,
    modifier: Modifier = Modifier,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded, { expanded = it }, modifier = modifier.padding(vertical = 4.dp)) {
        OutlinedTextField(
            value = name(value),
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded, { expanded = false }) {
            options.forEach { opt ->
                DropdownMenuItem(text = { Text(name(opt)) }, onClick = {
                    onSelect(opt)
                    expanded = false
                })
            }
        }
    }
}

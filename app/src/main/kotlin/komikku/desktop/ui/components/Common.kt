package komikku.desktop.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import komikku.desktop.image.MangaCover
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.TimeUnit

/** Global snackbar used to report errors and events. */
object AppMessages {
    val host = SnackbarHostState()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun show(message: String) {
        scope.launch {
            host.currentSnackbarData?.dismiss()
            host.showSnackbar(message)
        }
    }
}

val LocalWindowActions = compositionLocalOf<WindowActions> { error("no window") }

interface WindowActions {
    fun toggleFullscreen()

    val isFullscreen: Boolean

    /** Asks for a file; [onPicked] is not called if the user cancels. */
    fun pickFile(
        title: String,
        extensions: List<String>,
        onPicked: (java.io.File) -> Unit,
    )

    /** Asks for a folder; [onPicked] is not called if the user cancels. */
    fun pickDirectory(
        title: String,
        onPicked: (java.io.File) -> Unit,
    )

    fun openInBrowser(url: String)
}

@Composable
fun MangaCoverImage(
    cover: MangaCover,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    SubcomposeAsyncImage(
        model = cover,
        contentDescription = null,
        contentScale = contentScale,
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        loading = { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh)) },
        error = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.BrokenImage, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
            }
        },
    )
}

/** Manga card used by the library and browse grids. */
@Composable
fun MangaGridItem(
    title: String,
    cover: MangaCover,
    modifier: Modifier = Modifier,
    comfortable: Boolean = true,
    coverOnly: Boolean = false,
    dimmed: Boolean = false,
    selected: Boolean = false,
    badges: @Composable () -> Unit = {},
) {
    Column(modifier.padding(4.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(8.dp))
                .then(if (selected) Modifier.background(MaterialTheme.colorScheme.secondary) else Modifier),
        ) {
            MangaCoverImage(
                cover,
                Modifier
                    .fillMaxSize()
                    .then(if (selected) Modifier.padding(3.dp).clip(RoundedCornerShape(6.dp)) else Modifier),
            )
            if (dimmed) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
            Row(Modifier.align(Alignment.TopStart).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) { badges() }
            if (!comfortable && !coverOnly) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))
                        .padding(start = 6.dp, end = 6.dp, top = 24.dp, bottom = 6.dp),
                ) {
                    Text(
                        title,
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (comfortable && !coverOnly) {
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
fun Badge(
    text: String,
    color: Color = MaterialTheme.colorScheme.secondary,
    textColor: Color = MaterialTheme.colorScheme.onSecondary,
) {
    Surface(color = color, shape = RoundedCornerShape(4.dp)) {
        Text(
            text,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
        )
    }
}

@Composable
fun LoadingScreen(modifier: Modifier = Modifier.fillMaxSize()) {
    Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun EmptyScreen(
    message: String,
    modifier: Modifier = Modifier.fillMaxSize(),
    face: String = listOf("(･o･;)", "Σ(ಠ_ಠ)", "ಥ_ಥ", "(˘･_･˘)", "(；￣Д￣)", "(･Д･。").random(),
    action: (@Composable () -> Unit)? = null,
) {
    Column(modifier.padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(face, style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        Text(message, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            action()
        }
    }
}

@Composable
fun ErrorScreen(
    message: String,
    onRetry: (() -> Unit)? = null,
    extra: (@Composable () -> Unit)? = null,
) {
    EmptyScreen(message) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onRetry != null) Button(onClick = onRetry) { Text("Réessayer") }
            extra?.invoke()
        }
    }
}

@Composable
fun BackButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TooltipIconButton(
    icon: ImageVector,
    tooltip: String,
    enabled: Boolean = true,
    tint: Color? = null,
    onClick: () -> Unit,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(tooltip) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick, enabled = enabled) {
            if (tint != null) Icon(icon, tooltip, tint = tint) else Icon(icon, tooltip)
        }
    }
}

@Composable
fun SectionHeader(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
fun SmallProgress() = CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)

@Composable
fun HSpace(w: Int) = Spacer(Modifier.width(w.dp))

@Composable
fun VSpace(h: Int) = Spacer(Modifier.height(h.dp))

val gridContentPadding = PaddingValues(8.dp)

fun relativeDate(
    time: Long,
    relative: Boolean = true,
): String {
    if (time <= 0) return ""
    val now = System.currentTimeMillis()
    val diff = now - time
    if (!relative || diff < 0) return DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(time))
    val days = TimeUnit.MILLISECONDS.toDays(diff)
    return when {
        diff < TimeUnit.MINUTES.toMillis(1) -> "À l'instant"
        diff < TimeUnit.HOURS.toMillis(1) -> "Il y a ${TimeUnit.MILLISECONDS.toMinutes(diff)} min"
        days < 1 && isSameDay(now, time) -> "Aujourd'hui"
        days < 2 -> "Hier"
        days < 7 -> "Il y a $days jours"
        else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(time))
    }
}

fun timeOfDay(time: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(time))

private fun isSameDay(
    a: Long,
    b: Long,
): Boolean {
    val ca = java.util.Calendar.getInstance().apply { timeInMillis = a }
    val cb = java.util.Calendar.getInstance().apply { timeInMillis = b }
    return ca.get(java.util.Calendar.YEAR) == cb.get(java.util.Calendar.YEAR) &&
        ca.get(java.util.Calendar.DAY_OF_YEAR) == cb.get(java.util.Calendar.DAY_OF_YEAR)
}

fun formatChapterNumber(n: Double): String = if (n % 1.0 == 0.0) n.toLong().toString() else "%.1f".format(n).trimEnd('0').trimEnd('.', ',')

fun formatBytes(bytes: Long): String =
    when {
        bytes >= 1L shl 30 -> "%.1f Gio".format(bytes / (1L shl 30).toDouble())
        bytes >= 1L shl 20 -> "%.1f Mio".format(bytes / (1L shl 20).toDouble())
        bytes >= 1L shl 10 -> "%.0f Kio".format(bytes / (1L shl 10).toDouble())
        else -> "$bytes o"
    }

fun statusLabel(status: Int): String =
    when (status) {
        1 -> "En cours"
        2 -> "Terminé"
        3 -> "Licencié"
        4 -> "Publication terminée"
        5 -> "Annulé"
        6 -> "En pause"
        else -> "Statut inconnu"
    }

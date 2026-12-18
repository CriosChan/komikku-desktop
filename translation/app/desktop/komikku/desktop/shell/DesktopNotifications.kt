package komikku.desktop.shell

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import javax.swing.SwingUtilities

/**
 * Where Android's toasts and notifications go on desktop: toasts and running tasks (progress notifications) are
 * shown inside the window; finished events (library updates, completed downloads…) also go to the desktop's
 * notification daemon through notify-send when it exists.
 */
object DesktopNotifications {

    data class Shown(
        val key: String,
        val title: String,
        val text: String,
        val progress: Float?, // null: no progress, -1: indeterminate
        val ongoing: Boolean,
        val contentIntent: PendingIntent?,
        val actions: List<Pair<String, PendingIntent?>>,
    )

    internal val notifications = mutableStateListOf<Shown>()
    internal val toast = mutableStateOf<Pair<String, Long>?>(null)

    private val notifySend: String? by lazy {
        System.getenv("PATH").orEmpty().split(java.io.File.pathSeparator)
            .map { java.io.File(it, "notify-send") }
            .firstOrNull { it.canExecute() }?.path
    }

    fun install() {
        Toast.presenter = java.util.function.BiConsumer { text, duration ->
            ui { toast.value = text.toString() to (if (duration == Toast.LENGTH_LONG) 3500L else 2000L) }
        }
        NotificationManager.listener = object : NotificationManager.Listener {
            override fun onNotify(tag: String?, id: Int, notification: Notification) = show("$tag#$id", notification)
            override fun onCancel(tag: String?, id: Int) = ui { notifications.removeAll { it.key == "$tag#$id" } }
        }
    }

    private fun show(key: String, notification: Notification) {
        val extras = notification.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (
            extras?.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras?.getCharSequence(Notification.EXTRA_TEXT)
            )?.toString().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return
        val max = extras?.getInt(Notification.EXTRA_PROGRESS_MAX) ?: 0
        val indeterminate = extras?.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE) == true
        val progress = when {
            indeterminate -> -1f
            max > 0 -> (extras?.getInt(Notification.EXTRA_PROGRESS) ?: 0).toFloat() / max
            else -> null
        }
        val ongoing = notification.flags and Notification.FLAG_ONGOING_EVENT != 0 || progress != null
        val shown = Shown(
            key = key,
            title = title,
            text = text,
            progress = progress,
            ongoing = ongoing,
            contentIntent = notification.contentIntent,
            actions = notification.actions.orEmpty().map { it.title.toString() to it.actionIntent },
        )
        ui {
            val index = notifications.indexOfFirst { it.key == key }
            val isNew = index < 0
            if (isNew) notifications.add(shown) else notifications[index] = shown
            if (!ongoing && isNew) systemNotification(title, text)
        }
    }

    private fun systemNotification(title: String, text: String) {
        if (DesktopActivities.noExternal) return
        val command = notifySend ?: return
        runCatching { ProcessBuilder(command, "-a", "Komikku", title, text).start() }
            .onFailure { logcat(LogPriority.WARN, it) { "notify-send failed" } }
    }

    internal fun send(intent: PendingIntent?) {
        runCatching { intent?.send() }.onFailure { logcat(LogPriority.WARN, it) { "Notification action failed" } }
    }

    private fun ui(block: () -> Unit) = if (SwingUtilities.isEventDispatchThread()) block() else SwingUtilities.invokeLater(block)
}

/** Toasts at the bottom, notifications (running tasks, results) stacked at the bottom right. */
@Composable
fun BoxScope.DesktopNotificationsOverlay() {
    val toast = DesktopNotifications.toast.value
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(toast.second)
            if (DesktopNotifications.toast.value == toast) DesktopNotifications.toast.value = null
        }
    }
    AnimatedVisibility(
        visible = toast != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp),
    ) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            shadowElevation = 6.dp,
        ) {
            Text(
                text = toast?.first.orEmpty(),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp).widthIn(max = 560.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    Column(
        modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).widthIn(max = 380.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DesktopNotifications.notifications.takeLast(4).forEach { item ->
            NotificationCard(item)
        }
    }
}

@Composable
private fun NotificationCard(item: DesktopNotifications.Shown) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 3.dp,
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth().clickable {
            DesktopNotifications.send(item.contentIntent)
            if (!item.ongoing) DesktopNotifications.notifications.remove(item)
        },
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (item.title.isNotEmpty()) {
                Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (item.text.isNotEmpty()) {
                Text(item.text, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            when {
                item.progress == null -> Unit
                item.progress < 0f -> LinearProgressIndicator(Modifier.fillMaxWidth())
                else -> LinearProgressIndicator(progress = { item.progress }, modifier = Modifier.fillMaxWidth())
            }
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                item.actions.forEach { (label, intent) ->
                    TextButton(onClick = { DesktopNotifications.send(intent) }) { Text(label) }
                }
                if (!item.ongoing) {
                    TextButton(onClick = { DesktopNotifications.notifications.remove(item) }) { Text(tachiyomi.presentation.core.i18n.stringResource(tachiyomi.i18n.MR.strings.action_ok)) }
                }
            }
        }
    }
}

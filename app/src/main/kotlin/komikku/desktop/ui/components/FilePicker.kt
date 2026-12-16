package komikku.desktop.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File

/**
 * File / folder picker drawn inside the main window. Used instead of the native dialogs where separate windows
 * misbehave (gamescope on the Steam Deck / Steam Frame: no window manager, new windows open behind or unfocused).
 */
object FilePicker {
    class Request(
        val title: String,
        val directory: Boolean,
        val extensions: List<String>,
        val onPicked: (File) -> Unit,
    )

    var request by mutableStateOf<Request?>(null)
        internal set

    fun pickFile(
        title: String,
        extensions: List<String>,
        onPicked: (File) -> Unit,
    ) {
        request = Request(title, false, extensions, onPicked)
    }

    fun pickDirectory(
        title: String,
        onPicked: (File) -> Unit,
    ) {
        request = Request(title, true, emptyList(), onPicked)
    }
}

/** Shows the pending [FilePicker] request, if any. Place it once, inside the theme. */
@Composable
fun FilePickerHost() {
    val request = FilePicker.request ?: return
    FilePickerDialog(request) { FilePicker.request = null }
}

private val home = File(System.getProperty("user.home"))

private fun shortcuts(): List<Pair<String, File>> =
    listOf(
        "Dossier personnel" to home,
        "Téléchargements" to File(home, "Downloads"),
        "Documents" to File(home, "Documents"),
    ).filter { it.second.isDirectory }

@Composable
private fun FilePickerDialog(
    request: FilePicker.Request,
    onClose: () -> Unit,
) {
    var dir by remember { mutableStateOf(shortcuts().getOrNull(1)?.second ?: home) }
    val entries =
        remember(dir) {
            (dir.listFiles()?.toList() ?: emptyList())
                .filter { !it.isHidden }
                .filter { f ->
                    f.isDirectory ||
                        (!request.directory && (request.extensions.isEmpty() || request.extensions.any { f.name.endsWith(".$it", true) }))
                }.sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
        }

    fun pick(file: File) {
        onClose()
        request.onPicked(file)
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(request.title) },
        confirmButton = {
            if (request.directory) TextButton(onClick = { pick(dir) }) { Text("Choisir ce dossier") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Annuler") } },
        text = {
            Column(Modifier.width(640.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    shortcuts().forEach { (name, f) -> AssistChip(onClick = { dir = f }, label = { Text(name) }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(enabled = dir.parentFile != null, onClick = { dir.parentFile?.let { dir = it } }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Dossier parent")
                    }
                    Text(dir.absolutePath, maxLines = 1, overflow = TextOverflow.StartEllipsis, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(4.dp))
                if (entries.isEmpty()) {
                    Text(
                        if (request.extensions.isEmpty()) "Dossier vide" else "Aucun fichier ${request.extensions.joinToString { ".$it" }}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(entries, key = { it.absolutePath }) { f ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { if (f.isDirectory) dir = f else pick(f) }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (f.isDirectory) Icons.Default.Folder else Icons.Default.Description,
                                null,
                                Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
    )
}

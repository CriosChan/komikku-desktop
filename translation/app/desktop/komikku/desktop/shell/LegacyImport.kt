package komikku.desktop.shell

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import ca.gosyer.appdirs.AppDirs
import eu.kanade.tachiyomi.data.backup.restore.BackupRestoreJob
import eu.kanade.tachiyomi.data.backup.restore.RestoreOptions
import eu.kanade.tachiyomi.data.download.DownloadCache
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.storage.service.StorageManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * Data of the first desktop app (the former rewrite, "KomikkuDesktop" data folder): its backups are Komikku backups and its
 * downloads use Komikku's folder layout. Offered once: restore its latest backup and copy its downloads. The old
 * folder is only read. Its extensions (converted jars) aren't reusable: the restored library lists the missing
 * sources, to install from the extension stores.
 */
object LegacyImport {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** -Dkomikku.desktop.legacyDir: another old data folder (tests). */
    private val legacyDir: File by lazy {
        File(System.getProperty("komikku.desktop.legacyDir") ?: AppDirs { appName = "KomikkuDesktop" }.getUserDataDir())
    }

    private val done by lazy { Injekt.get<PreferenceStore>().getBoolean("desktop_legacy_import_done", false) }

    data class Found(val backup: File?, val downloads: File?)

    fun find(): Found? {
        if (done.get() || !legacyDir.isDirectory) return null
        val backup = File(legacyDir, "backups").walkTopDown()
            .filter { it.isFile && it.name.endsWith(".tachibk") && it.length() > 100 } // the empty first auto backup
            .maxByOrNull { it.lastModified() }
        val downloads = File(legacyDir, "downloads").takeIf { dir -> dir.listFiles()?.isNotEmpty() == true }
        return Found(backup, downloads).takeIf { it.backup != null || it.downloads != null }
    }

    fun dismiss() = done.set(true)

    fun import(found: Found) {
        done.set(true)
        found.backup?.let { BackupRestoreJob.start(app, Uri.fromFile(it), RestoreOptions()) }
        val downloads = found.downloads ?: return
        scope.launch {
            runCatching {
                val target = Injekt.get<StorageManager>().getDownloadsDirectory()?.filePath?.let(::File)
                    ?: error("No downloads folder")
                var copied = 0
                downloads.walkTopDown().filter { it.isFile }.forEach { file ->
                    val dest = File(target, file.relativeTo(downloads).path)
                    if (!dest.exists()) {
                        dest.parentFile.mkdirs()
                        file.copyTo(dest)
                        copied++
                    }
                }
                logcat { "Legacy import: $copied downloaded files copied to $target" }
                Injekt.get<DownloadCache>().invalidateCache()
            }.onFailure { e ->
                logcat(LogPriority.ERROR, e) { "Legacy import: downloads not copied" }
                app.toast(e.message)
            }
        }
    }
}

/** The offer, over the main window (after onboarding). */
@Composable
fun LegacyImportDialog() {
    var found by remember { mutableStateOf(runCatching { LegacyImport.find() }.getOrNull()) }
    val current = found ?: return
    val date = current.backup?.let { DateFormat.getDateTimeInstance().format(Date(it.lastModified())) }
    AlertDialog(
        onDismissRequest = { found = null },
        title = { Text("Previous Komikku Desktop data") },
        text = {
            Column {
                Text(
                    buildString {
                        append("Data from the previous version of Komikku Desktop was found.")
                        if (date != null) append("\n\n• Library, categories, history and tracking: its latest backup ($date)")
                        if (current.downloads != null) append("\n• Downloaded chapters: copied, the old folder is kept")
                        append("\n\nExtensions have to be installed again (Browse → Extensions).")
                        if (date != null) {
                            append(" For a more recent library, create a backup in the previous version first, then restart.")
                        }
                    },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                LegacyImport.import(current)
                found = null
            }) { Text("Import") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    LegacyImport.dismiss()
                    found = null
                }) { Text("Never") }
                TextButton(onClick = { found = null }) { Text("Later") }
            }
        },
    )
}

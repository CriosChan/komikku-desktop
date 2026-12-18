package androidx.activity.compose

import android.net.Uri
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.app.ActivityOptionsCompat
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import javax.swing.JFileChooser
import javax.swing.SwingUtilities

/**
 * Desktop version of rememberLauncherForActivityResult: the system pickers Komikku launches (open/create a file,
 * pick a folder) become the desktop's file dialogs (XDG portal, else AWT/Swing); permission requests are granted (nothing to ask on a desktop).
 */
@Composable
fun <I, O> rememberLauncherForActivityResult(
    contract: ActivityResultContract<I, O>,
    onResult: (O) -> Unit,
): ManagedActivityResultLauncher<I, O> {
    val currentOnResult = rememberUpdatedState(onResult)
    val launcher = remember(contract) { ManagedActivityResultLauncher(contract) { currentOnResult.value(it) } }
    SideEffect { launcher.onResult = { currentOnResult.value(it) } }
    return launcher
}

class ManagedActivityResultLauncher<I, O> internal constructor(
    private val activityContract: ActivityResultContract<I, O>,
    internal var onResult: (O) -> Unit,
) : ActivityResultLauncher<I>() {

    override val contract: ActivityResultContract<I, *> get() = activityContract

    override fun launch(input: I, options: ActivityOptionsCompat?) {
        SwingUtilities.invokeLater {
            @Suppress("UNCHECKED_CAST")
            onResult(DesktopPickers.run(activityContract, input) as O)
        }
    }

    override fun unregister() = Unit
}

object DesktopPickers {
    internal fun run(contract: ActivityResultContract<*, *>, input: Any?): Any? = when (contract) {
        is ActivityResultContracts.RequestPermission -> true
        is ActivityResultContracts.RequestMultiplePermissions ->
            (input as Array<*>).associate { it as String to true }
        is ActivityResultContracts.OpenDocument -> openFile(mimeTypes = (input as? Array<*>)?.map { it.toString() })
        is ActivityResultContracts.GetContent -> openFile(mimeTypes = listOfNotNull(input as? String))
        is ActivityResultContracts.CreateDocument -> saveFile(input as? String)
        is ActivityResultContracts.OpenDocumentTree -> pickFolder()
        is ActivityResultContracts.StartActivityForResult -> ActivityResult(android.app.Activity.RESULT_CANCELED, null)
        else -> null
    }

    private fun openFile(mimeTypes: List<String>?): Uri? {
        val extensions = mimeTypes.orEmpty().flatMap(::extensionsOf)
        when (val portal = XdgFileChooser.openFile("Komikku", extensions)) {
            is XdgFileChooser.Picked -> return Uri.fromFile(portal.files.first())
            XdgFileChooser.Cancelled -> return null
            XdgFileChooser.Unavailable -> Unit
        }
        val dialog = FileDialog(null as Frame?, null, FileDialog.LOAD)
        if (extensions.isNotEmpty()) dialog.setFilenameFilter { _, name -> extensions.any { name.endsWith(".$it", true) } }
        dialog.isVisible = true
        return dialog.file?.let { Uri.fromFile(File(dialog.directory, it)) }
    }

    // Like the system picker, CreateDocument creates the (empty) document
    private fun saveFile(suggestedName: String?): Uri? = saveAs(suggestedName)?.apply { createNewFile() }?.let(Uri::fromFile)

    /** "Save as" dialog: the chosen file (not created), or null if cancelled. */
    fun saveAs(suggestedName: String?): File? {
        when (val portal = XdgFileChooser.saveFile("Komikku", suggestedName)) {
            is XdgFileChooser.Picked -> return portal.files.first()
            XdgFileChooser.Cancelled -> return null
            XdgFileChooser.Unavailable -> Unit
        }
        val dialog = FileDialog(null as Frame?, null, FileDialog.SAVE)
        dialog.file = suggestedName
        dialog.isVisible = true
        return dialog.file?.let { File(dialog.directory, it) }
    }

    private fun pickFolder(): Uri? {
        when (val portal = XdgFileChooser.pickFolder("Komikku")) {
            is XdgFileChooser.Picked -> return Uri.fromFile(portal.files.first())
            XdgFileChooser.Cancelled -> return null
            XdgFileChooser.Unavailable -> Unit
        }
        val chooser = JFileChooser().apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY }
        return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) Uri.fromFile(chooser.selectedFile) else null
    }

    private fun extensionsOf(mime: String): List<String> = when {
        mime == "image/*" -> listOf("jpg", "jpeg", "png", "webp", "gif", "avif", "jxl", "heif", "heic", "bmp")
        mime.endsWith("/*") || mime == "*/*" -> emptyList()
        mime.contains("gzip") -> listOf("tachibk", "proto.gz", "gz")
        mime.contains("zip") -> listOf("zip", "cbz")
        mime.contains("json") -> listOf("json")
        mime.contains("epub") -> listOf("epub")
        mime == "image/jpeg" -> listOf("jpg", "jpeg")
        mime.startsWith("image/") -> listOf(mime.substringAfter('/'))
        mime.startsWith("text/") -> listOf("txt")
        else -> emptyList()
    }
}

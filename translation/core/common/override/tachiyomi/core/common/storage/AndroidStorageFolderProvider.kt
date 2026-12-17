package tachiyomi.core.common.storage

import android.content.Context
import androidx.core.net.toUri
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import java.io.File

/**
 * Desktop: the default storage folder (downloads, backups, local source) is `~/<app_name>`, or the
 * `komikku.desktop.storageDir` property; it is created so it is usable right away (no storage permission to get).
 */
class AndroidStorageFolderProvider(
    private val context: Context,
) : FolderProvider {

    override fun directory(): File {
        val dir = System.getProperty("komikku.desktop.storageDir")?.let(::File)
            ?: File(System.getProperty("user.home"), context.stringResource(MR.strings.app_name))
        return dir.apply { mkdirs() }
    }

    override fun path(): String {
        return directory().toUri().toString()
    }
}

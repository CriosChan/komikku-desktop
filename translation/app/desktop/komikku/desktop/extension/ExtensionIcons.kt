package komikku.desktop.extension

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.util.ExtensionLoader
import komikku.desktop.shell.app
import org.jetbrains.skia.Image
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.concurrent.ConcurrentHashMap

/** Extension icons, read from the installed APKs (Android draws them from the package's resources). */
object ExtensionIcons {
    private val cache = ConcurrentHashMap<String, Result<ImageBitmap>>()

    fun forPackage(pkgName: String): ImageBitmap? = cache.getOrPut(pkgName) {
        runCatching {
            val bytes = DesktopApk.iconBytes(ExtensionLoader.privateExtensionFile(app, pkgName))!!
            Image.makeFromEncoded(bytes).toComposeImageBitmap()
        }
    }.getOrNull()

    fun forSource(sourceId: Long): ImageBitmap? =
        Injekt.get<ExtensionManager>().getExtensionPackage(sourceId)?.let(::forPackage)

    fun forget(pkgName: String) {
        cache.remove(pkgName)
    }
}

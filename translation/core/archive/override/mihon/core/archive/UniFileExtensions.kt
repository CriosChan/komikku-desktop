package mihon.core.archive

import android.content.Context
import com.hippo.unifile.UniFile
import java.io.File

// Desktop version: archives are read from a java.io.File (UniFile on disk), no file descriptors / mmap.

fun UniFile.archiveReader(context: Context) = ArchiveReader(toLocalFile(context))

fun UniFile.epubReader(context: Context) = EpubReader(archiveReader(context))

internal fun UniFile.toLocalFile(context: Context): File {
    filePath?.let { return File(it) }
    // Not on disk (shouldn't happen on desktop): copy it to the cache.
    val copy = File.createTempFile("archive", ".tmp", context.cacheDir).apply { deleteOnExit() }
    openInputStream().use { input -> copy.outputStream().use { input.copyTo(it) } }
    return copy
}

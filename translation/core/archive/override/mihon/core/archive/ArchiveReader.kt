package mihon.core.archive

import com.github.junrar.Archive as RarArchive
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import org.apache.commons.compress.archivers.ArchiveStreamFactory
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.compressors.CompressorStreamFactory
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream

// Desktop version: Komikku reads archives with libarchive (native, Android only). Same API here, on top of
// zip4j (zip/cbz, including the AES/ZipCrypto encrypted ones), junrar (rar/cbr) and commons-compress (7z, tar…).
class ArchiveReader(private val file: File) : Closeable {
    val size = file.length()

    // SY -->
    var encrypted: Boolean = false
        private set
    var wrongPassword: Boolean? = null
        private set
    val archiveHashCode = file.absolutePath.hashCode()
    // SY <--

    private val backend: Backend = openBackend(file)

    init {
        checkEncryptionStatus()
    }

    inline fun <T> useEntries(block: (Sequence<ArchiveEntry>) -> T): T = block(entries().asSequence())

    fun entries(): List<ArchiveEntry> = backend.entries()

    fun getInputStream(entryName: String): InputStream? = backend.open(entryName)

    // SY -->
    private fun checkEncryptionStatus() {
        val entry = backend.entries().firstOrNull { it.isFile && it.isEncrypted } ?: return
        encrypted = true
        wrongPassword = try {
            backend.open(entry.name)?.use { it.read() }
            false
        } catch (e: IOException) {
            if (e.message == INCORRECT_PASSPHRASE) true else throw e
        }
    }
    // SY <--

    override fun close() = backend.close()

    private interface Backend : Closeable {
        fun entries(): List<ArchiveEntry>
        fun open(name: String): InputStream?
    }

    private class ZipBackend(file: File) : Backend {
        private val zip = ZipFile(file).apply { charset = Charsets.UTF_8 }
        private val headers = zip.fileHeaders

        init {
            if (headers.any { it.isEncrypted }) runCatching { zip.setPassword(password()) }
        }

        override fun entries() = headers.map { ArchiveEntry(it.fileName, !it.isDirectory, it.isEncrypted) }

        override fun open(name: String): InputStream? {
            val header = headers.firstOrNull { it.fileName == name } ?: return null
            return try {
                // Read fully: zip4j only checks the password/MAC while reading.
                ByteArrayInputStream(zip.getInputStream(header).use { it.readBytes() })
            } catch (e: ZipException) {
                if (e.type == ZipException.Type.WRONG_PASSWORD || e.type == ZipException.Type.CHECKSUM_MISMATCH) {
                    throw IOException(INCORRECT_PASSPHRASE, e)
                }
                throw e
            }
        }

        override fun close() = zip.close()
    }

    private class RarBackend(file: File) : Backend {
        private val rar = RarArchive(file)
        private val headers = rar.fileHeaders

        override fun entries() = headers.map { ArchiveEntry(it.fileName.replace('\\', '/'), !it.isDirectory, it.isEncrypted) }

        override fun open(name: String): InputStream? {
            val header = headers.firstOrNull { it.fileName.replace('\\', '/') == name } ?: return null
            return synchronized(rar) { ByteArrayInputStream(rar.getInputStream(header).use { it.readBytes() }) }
        }

        override fun close() = rar.close()
    }

    private class SevenZBackend(file: File) : Backend {
        private val sevenZ = SevenZFile.builder().setFile(file).get()
        private val all = sevenZ.entries.toList()

        override fun entries() = all.map { ArchiveEntry(it.name, !it.isDirectory, false) }

        override fun open(name: String): InputStream? {
            val entry = all.firstOrNull { it.name == name } ?: return null
            return synchronized(sevenZ) { ByteArrayInputStream(sevenZ.getInputStream(entry).use { it.readBytes() }) }
        }

        override fun close() = sevenZ.close()
    }

    /** tar, tar.gz, cpio, ar…: streamed archives, re-read from the start for each entry. */
    private class StreamBackend(private val file: File) : Backend {
        private fun stream(): org.apache.commons.compress.archivers.ArchiveInputStream<*> {
            var input: InputStream = BufferedInputStream(file.inputStream())
            runCatching { input = BufferedInputStream(CompressorStreamFactory().createCompressorInputStream(input)) }
            return ArchiveStreamFactory().createArchiveInputStream(input)
        }

        private val all = stream().use { s ->
            generateSequence { s.nextEntry }.map { ArchiveEntry(it.name, !it.isDirectory, false) }.toList()
        }

        override fun entries() = all

        override fun open(name: String): InputStream? = stream().use { s ->
            generateSequence { s.nextEntry }.firstOrNull { it.name == name }?.let { ByteArrayInputStream(s.readBytes()) }
        }

        override fun close() = Unit
    }

    private companion object {
        const val INCORRECT_PASSPHRASE = "Incorrect passphrase"

        fun password(): CharArray = CbzCrypto.getDecryptedPasswordCbz().decodeToString().toCharArray()

        fun openBackend(file: File): Backend {
            val magic = ByteArray(8)
            val read = file.inputStream().use { it.read(magic) }
            fun startsWith(vararg bytes: Int) = read >= bytes.size && bytes.indices.all { magic[it] == bytes[it].toByte() }
            return when {
                startsWith(0x50, 0x4B) -> ZipBackend(file)
                startsWith(0x52, 0x61, 0x72, 0x21) -> RarBackend(file)
                startsWith(0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C) -> SevenZBackend(file)
                else -> StreamBackend(file)
            }
        }
    }
}

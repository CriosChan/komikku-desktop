package mihon.core.archive

import android.content.Context
import com.hippo.unifile.UniFile
import net.lingala.zip4j.io.outputstream.ZipOutputStream
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import java.io.Closeable

// Desktop version: zip4j instead of libarchive. Same output: stored (uncompressed) entries, optionally encrypted
// with the algorithm chosen in the security settings (AES-256, AES-128 or ZipCrypto).
class ZipWriter(
    val context: Context,
    file: UniFile,
    // SY -->
    private val encrypt: Boolean = false,
    // SY <--
) : Closeable {
    private val output = ZipOutputStream(
        file.openOutputStream(),
        if (encrypt) CbzCrypto.getDecryptedPasswordCbz().decodeToString().toCharArray() else null,
        Charsets.UTF_8,
    )

    private val algorithm = if (encrypt) CbzCrypto.getPreferredEncryptionAlgo().decodeToString() else ""

    fun write(file: UniFile) {
        write(file.openInputStream().use { it.readBytes() }, file.name!!)
    }

    // SY -->
    fun write(fileData: ByteArray, fileName: String) {
        val parameters = ZipParameters().apply {
            this.fileNameInZip = fileName
            compressionMethod = CompressionMethod.STORE
            entrySize = fileData.size.toLong()
            if (encrypt) {
                isEncryptFiles = true
                when {
                    algorithm.endsWith("aes256") -> {
                        encryptionMethod = EncryptionMethod.AES
                        aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                    }
                    algorithm.endsWith("aes128") -> {
                        encryptionMethod = EncryptionMethod.AES
                        aesKeyStrength = AesKeyStrength.KEY_STRENGTH_128
                    }
                    else -> encryptionMethod = EncryptionMethod.ZIP_STANDARD
                }
            }
        }
        output.putNextEntry(parameters)
        output.write(fileData)
        output.closeEntry()
    }
    // SY <--

    override fun close() {
        output.close()
    }
}

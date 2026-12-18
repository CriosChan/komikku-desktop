package komikku.desktop.extension

import android.content.pm.ApplicationInfo
import android.content.pm.FeatureInfo
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.os.Bundle
import com.android.apksig.ApkVerifier
import com.googlecode.d2j.dex.Dex2jar
import com.googlecode.d2j.reader.MultiDexFileReader
import com.googlecode.dex2jar.tools.BaksmaliBaseDexExceptionHandler
import logcat.LogPriority
import net.dongliu.apk.parser.ApkFile
import net.dongliu.apk.parser.bean.Icon
import org.w3c.dom.Element
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.net.URLClassLoader
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * What Android does with an extension APK, done on the JVM: read its manifest and signing certificates
 * (getPackageArchiveInfo), turn its dex code into a jar (dex2jar, cached next to the APK) and load it.
 */
object DesktopApk {

    /** The APK's PackageInfo, as the Android package manager gives it (meta-data, features, signatures). */
    fun packageInfo(apk: File): PackageInfo? = try {
        ApkFile(apk).use { parsed ->
            val meta = parsed.apkMeta
            val doc = parsed.manifestXml.byteInputStream().use {
                DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it)
            }
            val metaData = Bundle()
            val nodes = doc.getElementsByTagName("meta-data")
            for (i in 0 until nodes.length) {
                val element = nodes.item(i) as Element
                if (element.parentNode?.nodeName != "application") continue
                val name = element.getAttribute("android:name").takeIf { it.isNotEmpty() } ?: continue
                val value = element.getAttribute("android:value")
                val typed = TYPED_VALUE.matchEntire(value)
                when {
                    // apk-parser leaves some typed values raw: {type:data}, like the resource table stores them
                    typed != null -> {
                        val data = typed.groupValues[2].toLong().toInt()
                        when (typed.groupValues[1].toInt()) {
                            TYPE_FLOAT -> metaData.putFloat(name, java.lang.Float.intBitsToFloat(data))
                            TYPE_INT_BOOLEAN -> metaData.putBoolean(name, data != 0)
                            in TYPE_FIRST_INT..TYPE_LAST_INT -> metaData.putInt(name, data)
                            else -> metaData.putString(name, value)
                        }
                    }
                    value.matches(Regex("-?\\d+")) -> metaData.putInt(name, value.toInt())
                    value.matches(Regex("-?\\d+\\.\\d+")) -> metaData.putFloat(name, value.toFloat())
                    else -> metaData.putString(name, value)
                }
            }
            PackageInfo().apply {
                packageName = meta.packageName
                versionName = meta.versionName
                @Suppress("DEPRECATION")
                versionCode = meta.versionCode?.toInt() ?: 0
                reqFeatures = meta.usesFeatures.map { FeatureInfo().apply { name = it.name } }.toTypedArray()
                @Suppress("DEPRECATION")
                signatures = signatures(apk)
                applicationInfo = ApplicationInfo().apply {
                    packageName = meta.packageName
                    sourceDir = apk.absolutePath
                    publicSourceDir = apk.absolutePath
                    nonLocalizedLabel = meta.label
                    this.metaData = metaData
                }
            }
        }
    } catch (e: Exception) {
        logcat(LogPriority.ERROR, e) { "Unreadable APK ${apk.name}" }
        null
    }

    private val TYPED_VALUE = Regex("\\{(\\d+):(-?\\d+)}")

    // android.util.TypedValue
    private const val TYPE_FLOAT = 0x04
    private const val TYPE_FIRST_INT = 0x10
    private const val TYPE_INT_BOOLEAN = 0x12
    private const val TYPE_LAST_INT = 0x1f

    /** Signing certificates (v1 to v3 schemes), like PackageInfo.signatures. */
    private fun signatures(apk: File): Array<Signature>? = try {
        val result = ApkVerifier.Builder(apk).build().verify()
        result.signerCertificates.map { Signature(it.encoded) }.toTypedArray().takeIf { it.isNotEmpty() }
    } catch (e: Exception) {
        logcat(LogPriority.WARN, e) { "Unable to read the signature of ${apk.name}" }
        null
    }

    private val loaders = ConcurrentHashMap<String, Pair<Long, URLClassLoader>>()

    /** A class loader over the APK's code, converted to a jar once per APK version. */
    fun classLoader(apk: File, parent: ClassLoader): ClassLoader {
        val stamp = apk.lastModified()
        loaders[apk.absolutePath]?.let { (cachedStamp, loader) ->
            if (cachedStamp == stamp) return loader
            loader.close()
        }
        val jar = jarOf(apk)
        val version = versionOf(jar)
        if (!jar.isFile || jar.lastModified() < stamp || version.readTextOrNull() != CONVERTER_VERSION) {
            convert(apk, jar)
            version.writeText(CONVERTER_VERSION)
        }
        val loader = ChildFirstURLClassLoader(arrayOf(jar.toURI().toURL()), parent)
        loaders[apk.absolutePath] = stamp to loader
        return loader
    }

    /** Forgets the extension's code (uninstall, update). */
    fun unload(apk: File) {
        loaders.remove(apk.absolutePath)?.second?.close()
        jarOf(apk).delete()
        versionOf(jarOf(apk)).delete()
    }

    /** Bumped when the conversion changes: jars converted before are converted again. */
    private const val CONVERTER_VERSION = "2" // 2: R8's removed constructors restored, frames recomputed

    private fun jarOf(apk: File) = File(apk.parentFile, apk.nameWithoutExtension + ".jar")

    private fun versionOf(jar: File) = File(jar.parentFile, jar.name + ".version")

    private fun File.readTextOrNull() = takeIf { it.isFile }?.readText()?.trim()

    private fun convert(apk: File, jar: File) {
        val tmp = File(jar.parentFile, jar.name + ".part")
        tmp.delete()
        val dex = apk.readBytes() // MultiDexFileReader reads every classes*.dex of the APK
        val handler = BaksmaliBaseDexExceptionHandler()
        val reader = R8ConstructorFixingReader(MultiDexFileReader.open(dex))
        Dex2jar.from(reader)
            .withExceptionHandler(handler)
            .reUseReg(false)
            .topoLogicalSort()
            .skipDebug(true)
            .optimizeSynchronized(false)
            .printIR(false)
            .noCode(false)
            .skipExceptions(false)
            .dontSanitizeNames(true)
            .computeFrames(true)
            .to(tmp.toPath())
        if (handler.hasException()) {
            handler.dump(File(jar.parentFile, apk.nameWithoutExtension + "-dex2jar-error.txt").toPath(), emptyArray())
            logcat(LogPriority.WARN) { "dex2jar reported errors for ${apk.name}" }
        }
        if (reader.fixedCalls > 0) logcat { "${apk.name}: ${reader.fixedCalls} constructor calls fixed (R8)" }
        BytecodeEditor.fixAndroidClasses(tmp.toPath())
        StackFrames.recompute(tmp.toPath(), DesktopApk::class.java.classLoader)
        addAssets(apk, tmp)
        jar.delete()
        check(tmp.renameTo(jar)) { "Unable to write ${jar.name}" }
    }

    /** Extensions may read their assets (scripts…) as class loader resources. */
    private fun addAssets(apk: File, jar: File) {
        val assets = ZipFile(apk).use { zip ->
            zip.entries().asSequence()
                .filter { !it.isDirectory && it.name.startsWith("assets/") }
                .map { it.name to zip.getInputStream(it).use { s -> s.readBytes() } }
                .toList()
        }
        if (assets.isEmpty()) return
        val withAssets = File(jar.parentFile, jar.name + ".assets")
        ZipFile(jar).use { input ->
            ZipOutputStream(withAssets.outputStream().buffered()).use { output ->
                input.entries().asSequence().filterNot { it.name.startsWith("META-INF/") }.forEach { entry ->
                    output.putNextEntry(ZipEntry(entry.name))
                    input.getInputStream(entry).use { it.copyTo(output) }
                    output.closeEntry()
                }
                assets.forEach { (name, bytes) ->
                    output.putNextEntry(ZipEntry(name))
                    output.write(bytes)
                    output.closeEntry()
                }
            }
        }
        jar.delete()
        withAssets.renameTo(jar)
    }

    /** The launcher icon with the highest density, encoded (PNG/WebP). */
    fun iconBytes(apk: File): ByteArray? = try {
        ApkFile(apk).use { parsed ->
            parsed.allIcons
                .filterIsInstance<Icon>()
                .mapNotNull { icon -> icon.data?.let { it to icon.density } }
                .maxByOrNull { it.second }
                ?.first
        }
    } catch (e: Exception) {
        logcat(LogPriority.WARN, e) { "No icon in ${apk.name}" }
        null
    }
}

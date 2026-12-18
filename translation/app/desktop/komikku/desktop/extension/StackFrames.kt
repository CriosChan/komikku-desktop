package komikku.desktop.extension

import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.isRegularFile
import kotlin.streams.asSequence

/**
 * Recomputes the stack map frames of a converted extension jar.
 *
 * dex registers are untyped; the JVM verifier checks each value against the frames, where a register holding
 * different subclasses on different paths must be declared as their common superclass. dex2jar's frames fall back
 * to java/lang/Object for some of those merges (minified extensions: `j`/`k`/`l` extending `z1`), and the class is
 * rejected ("Type 'java/lang/Object' is not assignable to 'z1'"). Here the hierarchy comes from the jar itself,
 * then from the app's classes (OkHttp, Kotlin…), loaded without being initialized.
 */
internal object StackFrames {
    fun recompute(jar: Path, host: ClassLoader) {
        FileSystems.newFileSystem(jar, null as ClassLoader?).use { fs ->
            val files = Files.walk(fs.getPath("/")).use { paths ->
                paths.asSequence().filter { it.isRegularFile() && it.extension == "class" }.toList()
            }
            val classes = files.associateWith { Files.readAllBytes(it) }
            val hierarchy = Hierarchy(host)
            classes.values.forEach { bytes ->
                val reader = ClassReader(bytes)
                hierarchy.parents[reader.className] = reader.superName
                if (reader.access and Opcodes.ACC_INTERFACE != 0) hierarchy.interfaces += reader.className
            }
            classes.forEach { (path, bytes) ->
                val reader = ClassReader(bytes)
                val writer = object : ClassWriter(COMPUTE_FRAMES) {
                    override fun getCommonSuperClass(type1: String, type2: String) = hierarchy.common(type1, type2)
                }
                reader.accept(writer, ClassReader.SKIP_FRAMES)
                Files.write(path, writer.toByteArray())
            }
        }
    }

    private class Hierarchy(private val host: ClassLoader) {
        val parents = HashMap<String, String?>()
        val interfaces = HashSet<String>()
        private val hostChains = HashMap<String, List<String>>()

        fun common(type1: String, type2: String): String {
            val chain1 = chain(type1)
            return chain(type2).firstOrNull { it in chain1 } ?: OBJECT
        }

        /** The type and its superclasses; interfaces count as Object, like for the verifier. */
        private fun chain(type: String): List<String> {
            val chain = ArrayList<String>()
            var current: String? = type
            while (current != null) {
                if (current in interfaces) return listOf(OBJECT)
                if (current in parents) {
                    chain += current
                    current = parents[current]
                } else {
                    val rest = hostChain(current) ?: return chain + OBJECT
                    if (rest.isEmpty()) return listOf(OBJECT) // host interface
                    return chain + rest
                }
            }
            return chain.also { if (OBJECT !in it) it += OBJECT }
        }

        /** Superclass chain of an app/JDK class (empty for an interface), null if unknown. */
        private fun hostChain(type: String): List<String>? = hostChains.getOrPut(type) {
            val clazz = try {
                Class.forName(type.replace('/', '.'), false, host)
            } catch (_: Throwable) {
                return null
            }
            if (clazz.isInterface) {
                emptyList()
            } else {
                generateSequence(clazz) { it.superclass }.map { it.name.replace('.', '/') }.toList()
            }
        }
    }

    private const val OBJECT = "java/lang/Object"
}

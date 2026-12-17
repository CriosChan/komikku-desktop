import com.github.difflib.DiffUtils
import com.github.difflib.UnifiedDiffUtils
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * translation/<module>/patches/<path>.patch: a unified diff applied to the Komikku source at <path> (relative to a
 * source root). For small desktop changes (an import, a call): the rest of the file stays upstream's.
 * A patch that no longer applies (the file changed upstream) fails the build.
 */
@CacheableTask
abstract class PatchKomikkuSources : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val patchesDir: DirectoryProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sourceRoots: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun apply() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        val patches = patchesDir.get().asFile
        patches.walkTopDown().filter { it.isFile && it.name.endsWith(".patch") }.forEach { patchFile ->
            val path = patchFile.relativeTo(patches).invariantSeparatorsPath.removeSuffix(".patch")
            val original = sourceRoots.files.map { it.resolve(path) }.firstOrNull { it.isFile }
                ?: throw GradleException("Patch $patchFile: no $path in ${sourceRoots.files}")
            val patch = UnifiedDiffUtils.parseUnifiedDiff(patchFile.readLines())
            val patched = try {
                DiffUtils.patch(original.readLines(), patch)
            } catch (e: Exception) {
                throw GradleException("Patch $patchFile doesn't apply to $original anymore (changed upstream?)", e)
            }
            out.resolve(path).apply { parentFile.mkdirs() }.writeText(patched.joinToString("\n", postfix = "\n"))
        }
    }
}

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.file.SourceDirectorySet
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import java.io.File

/**
 * A Komikku module (directory inside the komikku/ submodule) built for the JVM: the translation layer.
 *
 * - Sources are read from the submodule as is.
 * - translation/<module>/override/ holds desktop versions of Android-only files: a file there replaces the one
 *   at the same relative path in the module (same package, same API), so the rest compiles unchanged.
 * - translation/<module>/patches/<path>.patch is a unified diff applied to the original at <path> (small changes).
 * - [KomikkuModuleExtension.exclude] drops files that have no desktop equivalent at all.
 * - Outputs go to build/komikku/<module>, never inside the submodule.
 */
class KomikkuModulePlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val module = project.projectDir.relativeTo(project.rootDir.resolve("komikku")).invariantSeparatorsPath
        val translationDir = project.rootDir.resolve("translation/$module")
        val overrideDir = translationDir.resolve("override")
        val ext = project.extensions.create("komikkuModule", KomikkuModuleExtension::class.java)
        project.layout.buildDirectory.set(project.rootDir.resolve("build/komikku/$module"))

        /**
         * Adds [originals] (dirs of the submodule) plus [overrides] to this source set; a file in [overrides]
         * hides the original at the same relative path, and [KomikkuModuleExtension.exclude]d paths are dropped.
         */
        fun SourceDirectorySet.translate(
            overrides: File,
            vararg originals: String,
            patches: File? = null,
            addOverrides: Boolean = true,
            id: String = "main",
        ) {
            val patched: Set<String> =
                patches?.takeIf { it.isDirectory }?.walkTopDown()?.filter { it.isFile && it.name.endsWith(".patch") }
                    ?.map { it.relativeTo(patches).invariantSeparatorsPath.removeSuffix(".patch") }?.toSet().orEmpty()
            val overridden: Set<String> = patched +
                overrides.takeIf { it.isDirectory }?.walkTopDown()?.filter { it.isFile }
                    ?.map { it.relativeTo(overrides).invariantSeparatorsPath }?.toSet().orEmpty()
            val roots = originals.map { project.file(it) }.filter { it.isDirectory }
            roots.forEach { srcDir(it) }
            if (addOverrides && overrides.isDirectory) srcDir(overrides)
            var patchedDir: File? = null
            if (addOverrides && patched.isNotEmpty()) {
                val taskName = "patchKomikku" + id.replaceFirstChar(Char::uppercase)
                val output = project.layout.buildDirectory.dir("generated/patched/$id")
                patchedDir = output.get().asFile
                val task = project.tasks.register(taskName, PatchKomikkuSources::class.java) {
                    patchesDir.set(patches)
                    sourceRoots.from(roots)
                    outputDir.set(output)
                }
                srcDir(task.flatMap { it.outputDir })
            }
            exclude { element ->
                val path = element.relativePath.pathString
                !element.file.startsWith(overrides) && (patchedDir == null || !element.file.startsWith(patchedDir!!)) &&
                    (path in overridden || ext.excluded.any { path == it || path.startsWith("$it/") })
            }
        }

        val jdk =
            project.extensions.getByType(VersionCatalogsExtension::class.java).named("libs")
                .findVersion("jvmTarget").get().requiredVersion.toInt()

        project.pluginManager.apply(AndroidLibrariesPlugin::class.java)

        project.plugins.withId("org.jetbrains.kotlin.jvm") {
            val kotlin = project.extensions.getByType(KotlinJvmProjectExtension::class.java)
            kotlin.jvmToolchain(jdk)
            val patchesDir = translationDir.resolve("patches")
            kotlin.sourceSets.getByName("main").kotlin
                .translate(overrideDir, "src/main/java", "src/main/kotlin", patches = patchesDir)
            // Kotlin also compiles the .kt files of the Java source set (src/main/java): filter those the same way.
            project.extensions.getByType(org.gradle.api.plugins.JavaPluginExtension::class.java)
                .sourceSets.getByName("main").java.translate(overrideDir, patches = patchesDir, addOverrides = false)
        }
        project.plugins.withId("org.jetbrains.kotlin.multiplatform") {
            // KMP modules: overrides live in override/<sourceSet>/.
            val kmp = project.extensions.getByType(KotlinMultiplatformExtension::class.java)
            kmp.jvmToolchain(jdk)
            kmp.sourceSets.matching { it.name == "commonMain" }.configureEach {
                kotlin.translate(
                    overrideDir.resolve("commonMain"),
                    "src/commonMain/kotlin",
                    patches = translationDir.resolve("patches/commonMain"),
                    id = "commonMain",
                )
            }
            project.afterEvaluate {
                kmp.sourceSets.matching { it.name == "jvmMain" }.configureEach {
                    // Extra JVM actuals written for the desktop.
                    translationDir.resolve("jvmMain").takeIf { it.isDirectory }?.let { kotlin.srcDir(it) }
                    // androidMain is often plain JVM code (Context, UniFile…): reuse it, with overrides.
                    if (ext.reuseAndroidMain) {
                        kotlin.translate(
                            overrideDir.resolve("androidMain"),
                            "src/androidMain/kotlin",
                            patches = translationDir.resolve("patches/androidMain"),
                            id = "androidMain",
                        )
                    }
                }
            }
        }
    }
}

open class KomikkuModuleExtension {
    /** Paths (files or directories, relative to the source root) left out of the desktop build. */
    val excluded = mutableListOf<String>()

    fun exclude(vararg paths: String) {
        excluded += paths
    }

    /** KMP: compile src/androidMain as the JVM source set (overrides in override/androidMain). */
    var reuseAndroidMain = false
}

private fun File.startsWith(dir: File) = canonicalPath.startsWith(dir.canonicalPath + File.separator)

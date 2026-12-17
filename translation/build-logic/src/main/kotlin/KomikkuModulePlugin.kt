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
        fun SourceDirectorySet.translate(overrides: File, vararg originals: String, addOverrides: Boolean = true) {
            val overridden: Set<String> =
                overrides.takeIf { it.isDirectory }?.walkTopDown()?.filter { it.isFile }
                    ?.map { it.relativeTo(overrides).invariantSeparatorsPath }?.toSet().orEmpty()
            originals.map { project.file(it) }.filter { it.isDirectory }.forEach { srcDir(it) }
            if (addOverrides && overrides.isDirectory) srcDir(overrides)
            exclude { element ->
                val path = element.relativePath.pathString
                !element.file.startsWith(overrides) &&
                    (path in overridden || ext.excluded.any { path == it || path.startsWith("$it/") })
            }
        }

        val jdk =
            project.extensions.getByType(VersionCatalogsExtension::class.java).named("libs")
                .findVersion("jvmTarget").get().requiredVersion.toInt()

        // Android libraries (`group:name:version@aar`) are consumed through their classes.jar.
        val artifactType = org.gradle.api.artifacts.type.ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE
        project.dependencies.registerTransform(AarToJar::class.java) {
            from.attribute(artifactType, "aar")
            to.attribute(artifactType, "jar")
        }
        project.dependencies.attributesSchema.attribute(org.gradle.api.attributes.LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE) {
            compatibilityRules.add(AarIsClasses::class.java)
        }
        project.configurations.configureEach {
            if (isCanBeResolved && (name.endsWith("CompileClasspath") || name.endsWith("RuntimeClasspath") ||
                    name == "compileClasspath" || name == "runtimeClasspath")
            ) {
                attributes.attribute(artifactType, "jar")
            }
        }

        project.plugins.withId("org.jetbrains.kotlin.jvm") {
            val kotlin = project.extensions.getByType(KotlinJvmProjectExtension::class.java)
            kotlin.jvmToolchain(jdk)
            kotlin.sourceSets.getByName("main").kotlin.translate(overrideDir, "src/main/java", "src/main/kotlin")
            // Kotlin also compiles the .kt files of the Java source set (src/main/java): filter those the same way.
            project.extensions.getByType(org.gradle.api.plugins.JavaPluginExtension::class.java)
                .sourceSets.getByName("main").java.translate(overrideDir, addOverrides = false)
        }
        project.plugins.withId("org.jetbrains.kotlin.multiplatform") {
            // KMP modules: overrides live in override/<sourceSet>/.
            val kmp = project.extensions.getByType(KotlinMultiplatformExtension::class.java)
            kmp.jvmToolchain(jdk)
            kmp.sourceSets.matching { it.name == "commonMain" }.configureEach {
                kotlin.translate(overrideDir.resolve("commonMain"))
            }
            project.afterEvaluate {
                kmp.sourceSets.matching { it.name == "jvmMain" }.configureEach {
                    // Extra JVM actuals written for the desktop.
                    translationDir.resolve("jvmMain").takeIf { it.isDirectory }?.let { kotlin.srcDir(it) }
                    // androidMain is often plain JVM code (Context, UniFile…): reuse it, with overrides.
                    if (ext.reuseAndroidMain) kotlin.translate(overrideDir.resolve("androidMain"), "src/androidMain/kotlin")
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

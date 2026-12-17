import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.type.ArtifactTypeDefinition
import org.gradle.api.attributes.LibraryElements

/**
 * Lets a JVM project depend on Android libraries (AAR, `androidJvm`): they are used through their classes.jar,
 * the Android framework itself coming from android-compat.
 *
 * Compilation sees the whole, recent Android framework API (Robolectric's android-all, API 36) after
 * android-compat, instead of the old stub jar: Komikku's calls to recent APIs compile. Those are behind
 * `Build.VERSION.SDK_INT` checks and android-compat reports SDK 0, so at runtime the legacy paths run.
 */
class AndroidLibrariesPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val artifactType = ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE
        project.dependencies.registerTransform(AarToJar::class.java) {
            from.attribute(artifactType, "aar")
            to.attribute(artifactType, "jar")
        }
        project.dependencies.attributesSchema.attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE) {
            compatibilityRules.add(AarIsClasses::class.java)
        }
        project.plugins.withType(org.jetbrains.kotlin.gradle.plugin.KotlinBasePlugin::class.java) {
            project.dependencies.attributesSchema.attribute(org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType.attribute) {
                compatibilityRules.add(AndroidJvmIsJvm::class.java)
                disambiguationRules.add(PreferJvm::class.java)
            }
        }
        val androidFramework = project.configurations.create("androidFramework") {
            isCanBeConsumed = false
            isTransitive = false
        }
        project.dependencies.add(androidFramework.name, "org.robolectric:android-all:16-robolectric-13921718-2")
        project.tasks.withType(org.jetbrains.kotlin.gradle.tasks.KotlinCompile::class.java).configureEach {
            libraries.from(androidFramework) // last: android-compat's real classes come first
        }
        project.tasks.withType(org.gradle.api.tasks.compile.JavaCompile::class.java).configureEach {
            doFirst { classpath = (classpath ?: project.files()) + androidFramework }
        }
        project.configurations.configureEach {
            if (name.endsWith("ompileClasspath")) exclude(mapOf("group" to "com.github.Suwayomi", "module" to "android-jar"))
            // Komikku uses mihon's Injekt; android-compat's bundle brings Suwayomi's Koin-backed one (same packages).
            exclude(mapOf("group" to "com.github.null2264", "module" to "injekt-koin"))
            // Android's Main dispatcher (main Looper) would replace Swing's: Compose desktop needs Main = the EDT.
            exclude(mapOf("group" to "org.jetbrains.kotlinx", "module" to "kotlinx-coroutines-android"))
            if (isCanBeResolved && (name.endsWith("CompileClasspath") || name.endsWith("RuntimeClasspath") ||
                    name == "compileClasspath" || name == "runtimeClasspath")
            ) {
                attributes.attribute(artifactType, "jar")
            }
        }
    }
}

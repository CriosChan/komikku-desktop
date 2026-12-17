import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.type.ArtifactTypeDefinition
import org.gradle.api.attributes.LibraryElements

/**
 * Lets a JVM project depend on Android libraries (AAR, `androidJvm`): they are used through their classes.jar,
 * the Android framework itself coming from android-compat.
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
        project.configurations.configureEach {
            // Komikku uses mihon's Injekt; android-compat's bundle brings Suwayomi's Koin-backed one (same packages).
            exclude(mapOf("group" to "com.github.null2264", "module" to "injekt-koin"))
            if (isCanBeResolved && (name.endsWith("CompileClasspath") || name.endsWith("RuntimeClasspath") ||
                    name == "compileClasspath" || name == "runtimeClasspath")
            ) {
                attributes.attribute(artifactType, "jar")
            }
        }
    }
}

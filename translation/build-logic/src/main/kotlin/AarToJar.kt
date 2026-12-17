import org.gradle.api.artifacts.transform.InputArtifact
import org.gradle.api.artifacts.transform.TransformAction
import org.gradle.api.artifacts.transform.TransformOutputs
import org.gradle.api.artifacts.transform.TransformParameters
import org.gradle.api.file.FileSystemLocation
import org.gradle.api.provider.Provider
import java.util.zip.ZipFile

/**
 * Android libraries (.aar) used as plain JVM jars: their classes.jar is ordinary bytecode compiled against
 * android.jar, which android-compat provides on the desktop. Native libraries and resources are dropped.
 */
abstract class AarToJar : TransformAction<TransformParameters.None> {
    @get:InputArtifact
    abstract val aar: Provider<FileSystemLocation>

    override fun transform(outputs: TransformOutputs) {
        val input = aar.get().asFile
        ZipFile(input).use { zip ->
            val classes = zip.getEntry("classes.jar") ?: return
            val out = outputs.file(input.nameWithoutExtension + ".jar")
            zip.getInputStream(classes).use { src -> out.outputStream().use { src.copyTo(it) } }
        }
    }
}

/** Lets the JVM consume Android library variants (library elements "aar"), turned into jars by [AarToJar]. */
class AarIsClasses : org.gradle.api.attributes.AttributeCompatibilityRule<org.gradle.api.attributes.LibraryElements> {
    override fun execute(details: org.gradle.api.attributes.CompatibilityCheckDetails<org.gradle.api.attributes.LibraryElements>) {
        if (details.producerValue?.name == "aar") details.compatible()
    }
}

/** A JVM consumer may use an Android (androidJvm) library: its classes.jar is plain bytecode. */
abstract class AndroidJvmIsJvm : org.gradle.api.attributes.AttributeCompatibilityRule<org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType> {
    override fun execute(details: org.gradle.api.attributes.CompatibilityCheckDetails<org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType>) {
        if (details.consumerValue == org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType.jvm &&
            details.producerValue == org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType.androidJvm
        ) {
            details.compatible()
        }
    }
}

/** …but when a KMP library has both, take the JVM one. */
abstract class PreferJvm : org.gradle.api.attributes.AttributeDisambiguationRule<org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType> {
    override fun execute(details: org.gradle.api.attributes.MultipleCandidatesDetails<org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType>) {
        if (org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType.jvm in details.candidateValues) {
            details.closestMatch(org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType.jvm)
        }
    }
}

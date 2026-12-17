pluginManagement {
    includeBuild("translation/build-logic")
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
        maven("https://github.com/Suwayomi/Suwayomi-Server/raw/android-jar/")
        maven("https://jitpack.io")
        maven("https://packages.jetbrains.team/maven/p/ij/intellij-dependencies")
    }
}

rootProject.name = "KomikkuDesktop"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

include(":android-compat")
include(":compose-compat")
include(":core")
include(":app")

// ---- Translation layer: Komikku's own modules (submodule komikku/), built for the JVM.
// Each project's directory is the module inside the submodule (sources used as is); its build script and the
// desktop replacements of Android-only files live in translation/<module>/.
val komikkuModules = listOf("i18n", "i18n-sy", "i18n-kmk", "core/common", "core/archive", "core-metadata", "source-api", "domain", "data", "presentation-core", "telemetry", "source-local", "app")
komikkuModules.forEach { module ->
    val path = ":komikku-" + module.replace('/', '-')
    include(path)
    project(path).projectDir = file("komikku/$module")
    project(path).buildFileName = "../".repeat(module.count { it == '/' } + 2) + "translation/$module/build.gradle.kts"
}

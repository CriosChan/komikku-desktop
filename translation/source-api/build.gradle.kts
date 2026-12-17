// Komikku's source-api (the extension API), compiled for the JVM.
// The androidMain actuals are replaced by translation/source-api/jvmMain.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    id("komikku.module")
}

kotlin {
    jvm()
    sourceSets {
        commonMain.dependencies {
            api(libs.serialization.json)
            api(libs.komikku.injekt)
            api(libs.rxjava)
            api(libs.jsoup)
            implementation(libs.compose.runtime)
            api(projects.komikkuI18n)
            api(projects.komikkuI18nSy)
            api(libs.kotlin.reflect)
        }
        jvmMain.dependencies {
            implementation(projects.komikkuCoreCommon)
            api(projects.androidCompat)
        }
    }
    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }
}

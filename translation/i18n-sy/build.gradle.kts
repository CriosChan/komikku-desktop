// Komikku's i18n-sy (moko-resources strings), for the JVM.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.moko.resources)
    id("komikku.module")
}

kotlin {
    jvm()
    sourceSets {
        commonMain.dependencies {
            api(libs.moko.resources)
        }
    }
    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }
}

multiplatformResources {
    resourcesClassName.set("SYMR")
    resourcesPackage.set("tachiyomi.i18n.sy")
}

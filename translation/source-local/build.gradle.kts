// Komikku's local source (folders/archives on disk) for the JVM. androidMain is reused as is.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    id("komikku.module")
}

komikkuModule {
    reuseAndroidMain = true
}

kotlin {
    jvm()
    sourceSets {
        commonMain.dependencies {
            implementation(projects.komikkuSourceApi)
            api(projects.komikkuI18n)
            api(projects.komikkuI18nSy)
            implementation("com.github.komikku-app:UniFile:084a54140a")
        }
        jvmMain.dependencies {
            implementation(projects.komikkuCoreArchive)
            implementation(projects.komikkuCoreCommon)
            implementation(projects.komikkuCoreMetadata)
            implementation(projects.komikkuDomain)
            implementation(libs.serialization.json)
            implementation(libs.serialization.json.okio)
            implementation(libs.serialization.protobuf)
            implementation(libs.serialization.xml.core)
            implementation(libs.serialization.xml)
        }
    }
    compilerOptions {
        freeCompilerArgs.addAll(
            "-Xexpect-actual-classes",
            "-opt-in=kotlinx.serialization.ExperimentalSerializationApi",
        )
    }
}

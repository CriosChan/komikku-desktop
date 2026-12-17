// Komikku's domain layer for the JVM.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    id("komikku.module")
}

kotlin {
    compilerOptions {
        freeCompilerArgs.add("-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi")
    }
}

dependencies {
    implementation(projects.komikkuSourceApi)
    implementation(projects.komikkuCoreCommon)
    implementation(libs.coroutines.core)
    implementation(libs.serialization.json)
    implementation(libs.serialization.protobuf)
    implementation("com.github.komikku-app:UniFile:084a54140a")
    api("app.cash.sqldelight:androidx-paging3-extensions:${libs.versions.sqldelight.get()}")
    compileOnly(libs.compose.runtime)
}

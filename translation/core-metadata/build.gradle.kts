// Komikku's core-metadata (ComicInfo) for the JVM: pure Kotlin, nothing translated.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    id("komikku.module")
}

dependencies {
    implementation(projects.komikkuSourceApi)
    implementation(libs.serialization.json)
    implementation(libs.serialization.xml.core)
    implementation(libs.serialization.xml)
}

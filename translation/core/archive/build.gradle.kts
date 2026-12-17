// Komikku's core/archive for the JVM: libarchive (native Android) is replaced by zip4j/junrar/commons-compress.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    id("komikku.module")
}

komikkuModule {
    // libarchive stream, only used by the Android ArchiveReader
    exclude("mihon/core/archive/ArchiveInputStream.kt")
}

dependencies {
    implementation(libs.jsoup)
    implementation("com.github.komikku-app:UniFile:084a54140a")
    implementation(projects.komikkuCoreCommon)
    implementation(libs.komikku.injekt)

    implementation("net.lingala.zip4j:zip4j:2.11.5")
    implementation(libs.junrar)
    implementation(libs.commonscompress)
    implementation("org.tukaani:xz:1.10")
}

// Komikku's telemetry module, "noop" flavour (no Firebase on desktop).
plugins {
    alias(libs.plugins.kotlin.jvm)
    id("komikku.module")
}

sourceSets.main {
    kotlin.srcDir("src/noop/kotlin")
}

dependencies {
    implementation(projects.androidCompat)
    implementation("com.elvishew:xlog:1.11.1")
}

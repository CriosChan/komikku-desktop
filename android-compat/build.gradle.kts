plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(libs.bundles.shared)
    api(libs.android.stubs)
    compileOnly(libs.xmlpull)
    compileOnly(libs.apksig)
    compileOnly(libs.android.annotations)
    api(libs.rhino)
    api(libs.settings.core)
    api(libs.settings.serialization)
    api(libs.icu4j)
    api(libs.bundles.imageio)
}

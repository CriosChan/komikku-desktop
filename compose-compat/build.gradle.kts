// android-compat for Compose: the Android-only Compose APIs Komikku uses (androidx.activity.compose,
// LocalContext, system insets/gestures…), in their original packages, on Compose Multiplatform desktop.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose)
}

kotlin {
    jvmToolchain(libs.versions.jvmTarget.get().toInt())
}

dependencies {
    api(projects.androidCompat)
    api(compose.desktop.common)
    api(compose.foundation)
    api("org.jetbrains.compose.ui:ui-backhandler:${libs.versions.compose.get()}")
}

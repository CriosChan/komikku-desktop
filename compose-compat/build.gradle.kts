// android-compat for Compose: the Android-only Compose APIs Komikku uses (androidx.activity.compose,
// LocalContext, system insets/gestures…), in their original packages, on Compose Multiplatform desktop.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose)
    id("komikku.android-libraries")
}

kotlin {
    jvmToolchain(libs.versions.jvmTarget.get().toInt())
}

dependencies {
    api(projects.androidCompat)
    api(compose.desktop.common)
    api(compose.foundation)
    api("org.jetbrains.compose.ui:ui-backhandler:${libs.versions.compose.get()}")
    api(libs.compose.material3)
    api(compose.animationGraphics)
    // ActivityResultContracts & co (their Android classes.jar; the Compose functions are reimplemented here)
    api("androidx.activity:activity:1.13.0")
    api("io.coil-kt.coil3:coil:${libs.versions.coil.get()}")
}

// Native file/folder pickers through the XDG desktop portal (D-Bus): the desktop's own dialog, also in a flatpak
dependencies {
    implementation("com.github.hypfvieh:dbus-java-core:5.1.1")
    implementation("com.github.hypfvieh:dbus-java-transport-native-unixsocket:5.1.1")
}

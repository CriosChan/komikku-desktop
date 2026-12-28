// Komikku's core/common for the JVM.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    id("komikku.module")
}

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll(
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
            "-opt-in=kotlinx.serialization.ExperimentalSerializationApi",
        )
    }
}

dependencies {
    api(projects.androidCompat)
    implementation(projects.komikkuI18n)
    implementation(projects.komikkuI18nSy)
    api(libs.rxjava)
    api(libs.bundles.okhttp)
    api(libs.coroutines.core)
    api(libs.serialization.json)
    api(libs.serialization.json.okio)
    implementation(libs.jsoup)
    implementation(libs.komikku.injekt) // WebViewProxy gets the Application and NetworkHelper from it
    implementation("com.github.gpanther:java-nat-sort:natural-comparator-1.1")
    api("com.squareup.logcat:logcat:0.4")
    api("androidx.annotation:annotation-jvm:1.10.0")

    // Android libraries, used through their classes.jar (see AarToJar)
    api("androidx.core:core:1.17.0")
    api("androidx.core:core-ktx:1.17.0")
    implementation("androidx.webkit:webkit:1.16.0")
    implementation("androidx.exifinterface:exifinterface:1.4.2")
    api("com.github.komikku-app:UniFile:531a4e1a9d")
    implementation("com.elvishew:xlog:1.11.1")
    implementation("com.github.tachiyomiorg:image-decoder:41c059e540")
}

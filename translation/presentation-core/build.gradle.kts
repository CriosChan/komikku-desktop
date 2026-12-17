// Komikku's shared Compose components, on Compose Multiplatform (desktop).
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose)
    id("komikku.module")
}

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll(
            "-opt-in=androidx.compose.animation.ExperimentalAnimationApi",
            "-opt-in=androidx.compose.animation.graphics.ExperimentalAnimationGraphicsApi",
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.ui.ExperimentalComposeUiApi",
            "-opt-in=kotlinx.coroutines.FlowPreview",
        )
    }
}

dependencies {
    api(projects.composeCompat)
    api(projects.komikkuCoreCommon)
    api(projects.komikkuI18n)
    api(projects.komikkuI18nSy)

    implementation(compose.desktop.common)
    implementation(compose.foundation)
    implementation(libs.compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(compose.animation)
    implementation(compose.animationGraphics)
    implementation(compose.uiUtil)

    implementation("androidx.paging:paging-common:3.4.1")
    implementation("androidx.paging:paging-compose:3.4.1")
    implementation("org.jetbrains.kotlinx:kotlinx-collections-immutable:0.5.2")
}

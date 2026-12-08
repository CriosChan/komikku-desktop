plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.buildconfig)
}

buildConfig {
    packageName("komikku.desktop.core")
    useKotlinOutput { internalVisibility = false }
    buildConfigField("VERSION_NAME", project.version.toString())
    buildConfigField("VERSION_CODE", project.version.toString().split('.').fold(0) { acc, n -> acc * 100 + n.toInt() })
}

dependencies {
    api(projects.androidCompat)
    api(libs.bundles.okhttp)
    api(libs.serialization.xml.core)
    api(libs.serialization.xml)
    api(libs.cache4k)
    api(libs.commonscompress)
    api(libs.junrar)
    api(libs.asm)
    api(libs.bouncycastle)
    api(libs.sort)
    compileOnly(libs.android.annotations)
}

// End-to-end check of the extension runtime (needs network): ./gradlew :core:smoke
sourceSets {
    create("smoke") {
        kotlin.srcDir("src/smoke/kotlin")
        compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath
        runtimeClasspath += sourceSets.main.get().output + sourceSets.main.get().runtimeClasspath
    }
}

tasks.register<JavaExec>("smoke") {
    group = "verification"
    classpath = sourceSets["smoke"].runtimeClasspath
    mainClass.set("SmokeKt")
    args = (project.findProperty("smokeArgs") as String?)?.split(" ") ?: emptyList()
}

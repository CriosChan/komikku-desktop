import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose)
    alias(libs.plugins.sqldelight)
}

dependencies {
    implementation(projects.core)

    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(compose.components.resources)
    implementation(libs.coroutines.swing)

    implementation(libs.sqldelight.driver)
    implementation(libs.sqldelight.coroutines)

    implementation(libs.coil.compose)
    implementation(libs.coil.network)
}

sqldelight {
    databases {
        create("Database") {
            packageName.set("komikku.desktop.data")
            dialect("app.cash.sqldelight:sqlite-3-38-dialect:${libs.versions.sqldelight.get()}")
            schemaOutputDirectory.set(file("src/main/sqldelight/databases"))
            verifyMigrations.set(false)
        }
    }
}

compose.desktop {
    application {
        mainClass = "komikku.desktop.MainKt"
        jvmArgs += listOf(
            "-Xms64m",
            "-XX:+UseSerialGC",
            "-XX:MaxHeapFreeRatio=30",
            "-XX:MinHeapFreeRatio=10",
            "-Dfile.encoding=UTF-8",
            // JCEF (optional WebView) needs these on JBR/OpenJDK 17+
            "--add-opens=java.desktop/sun.awt=ALL-UNNAMED",
            "--add-opens=java.desktop/java.awt.peer=ALL-UNNAMED",
            "--add-opens=java.desktop/sun.lwawt=ALL-UNNAMED",
            "--add-opens=java.desktop/sun.lwawt.macosx=ALL-UNNAMED",
        )

        buildTypes.release.proguard {
            isEnabled.set(false)
        }

        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.Rpm, TargetFormat.AppImage)
            packageName = "komikku-desktop"
            packageVersion = "0.1.0"
            description = "Komikku manga reader for desktop"
            vendor = "Komikku Desktop"
            licenseFile.set(rootProject.file("LICENSE"))
            modules(
                "java.compiler",
                "java.instrument",
                "java.management",
                "java.naming",
                "java.net.http",
                "java.prefs",
                "java.scripting",
                "java.sql",
                "jdk.unsupported",
                "jdk.crypto.ec",
                "jdk.zipfs",
                "jdk.accessibility",
            )
            linux {
                iconFile.set(project.file("src/main/resources/icon.png"))
                shortcut = true
                appCategory = "Graphics"
                menuGroup = "Graphics"
            }
        }
    }
}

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

    // Native gamepad (SDL3). Packages are built on their own OS/arch: only ship that platform's natives.
    implementation(libs.lwjgl.core)
    implementation(libs.lwjgl.sdl)
    val os = System.getProperty("os.name").lowercase()
    val arm = System.getProperty("os.arch") in setOf("aarch64", "arm64")
    val natives =
        when {
            os.startsWith("win") -> if (arm) "natives-windows-arm64" else "natives-windows"
            os.startsWith("mac") -> if (arm) "natives-macos-arm64" else "natives-macos"
            else -> if (arm) "natives-linux-arm64" else "natives-linux"
        }
    runtimeOnly(variantOf(libs.lwjgl.core) { classifier(natives) })
    runtimeOnly(variantOf(libs.lwjgl.sdl) { classifier(natives) })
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
        // Package with the project's toolchain JDK (it has jlink/jpackage) rather than the JDK running Gradle,
        // which may be a distro build without them.
        javaHome =
            javaToolchains
                .launcherFor {
                    languageVersion.set(JavaLanguageVersion.of(libs.versions.packagingJdk.get()))
                    // Distro JDKs often ship without jlink/jpackage: take (or download) a Temurin.
                    vendor.set(JvmVendorSpec.ADOPTIUM)
                }
                .get()
                .metadata.installationPath.asFile.absolutePath
        jvmArgs += listOf(
            "-Xms64m",
            "-XX:+UseSerialGC",
            "-XX:MaxHeapFreeRatio=30",
            "-XX:MinHeapFreeRatio=10",
            "-Dfile.encoding=UTF-8",
            // Native libraries (SQLite, Skia, SDL) and LWJGL's Unsafe use, without JDK 25 warnings.
            "--enable-native-access=ALL-UNNAMED",
            "--sun-misc-unsafe-memory-access=allow",
            // JCEF (optional WebView) needs these on JBR/OpenJDK 17+
            "--add-opens=java.desktop/sun.awt=ALL-UNNAMED",
            "--add-opens=java.desktop/java.awt.peer=ALL-UNNAMED",
        )
        // Packages are built on their own OS, so only open the AWT packages that exist there (no JVM warnings).
        val hostOs = System.getProperty("os.name").lowercase()
        jvmArgs +=
            when {
                hostOs.startsWith("mac") ->
                    listOf("--add-opens=java.desktop/sun.lwawt=ALL-UNNAMED", "--add-opens=java.desktop/sun.lwawt.macosx=ALL-UNNAMED")
                hostOs.startsWith("win") -> listOf("--add-opens=java.desktop/sun.awt.windows=ALL-UNNAMED")
                else -> listOf("--add-opens=java.desktop/sun.awt.X11=ALL-UNNAMED")
            }

        buildTypes.release.proguard {
            isEnabled.set(false)
        }

        nativeDistributions {
            // Each format is only built on its own OS (jpackage can't cross-package): see .github/workflows/build.yml
            targetFormats(
                TargetFormat.Deb,
                TargetFormat.Rpm,
                TargetFormat.Msi,
                TargetFormat.Exe,
                TargetFormat.Dmg,
            )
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
            windows {
                iconFile.set(project.file("icons/icon.ico"))
                menu = true
                menuGroup = "Komikku"
                shortcut = true
                perUserInstall = true
                dirChooser = true
                // Fixed so that new versions upgrade the existing install instead of installing side by side.
                upgradeUuid = "6f0c3a52-7d1e-4b8a-9a43-2f5f2c1d9e71"
            }
            macOS {
                iconFile.set(project.file("icons/icon.icns"))
                bundleID = "app.komikku.desktop"
                appCategory = "public.app-category.books"
                // jpackage refuses a 0.x version for macOS bundles.
                packageVersion = "1.0.0"
            }
        }
    }
}

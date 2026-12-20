import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.gradle.api.artifacts.type.ArtifactTypeDefinition
import org.gradle.api.attributes.Attribute
import java.time.Instant
import java.util.jar.Attributes
import java.util.jar.JarOutputStream
import java.util.jar.Manifest

// Komikku's app module on the desktop: the same screens, ScreenModels, DI and services, compiled for the JVM.
// Android entry points (Activities, Application, workers…) are replaced by translation/app/override.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose)
    alias(libs.plugins.aboutLibraries)
    id("komikku.module")
}

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll(
            "-Xcontext-parameters",
            "-opt-in=androidx.compose.animation.ExperimentalAnimationApi",
            "-opt-in=androidx.compose.animation.graphics.ExperimentalAnimationGraphicsApi",
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
            "-opt-in=androidx.compose.material.ExperimentalMaterialApi",
            "-opt-in=androidx.compose.ui.ExperimentalComposeUiApi",
            "-opt-in=coil3.annotation.ExperimentalCoilApi",
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
            "-opt-in=kotlinx.coroutines.FlowPreview",
            "-opt-in=kotlinx.coroutines.InternalCoroutinesApi",
            "-opt-in=kotlinx.serialization.ExperimentalSerializationApi",
        )
    }
}

komikkuModule {
    exclude(
        // Shizuku (privileged Android installer) doesn't exist on the desktop
        "eu/kanade/tachiyomi/extension/installer/ShizukuInstaller.kt",
        "mihon/app/shizuku",
        // RecyclerView parts of the merged-entry dialog (replaced by a Compose dialog, see override/)
        "eu/kanade/tachiyomi/ui/manga/merged/EditMergedMangaAdapter.kt",
        "eu/kanade/tachiyomi/ui/manga/merged/EditMergedMangaHolder.kt",
        "eu/kanade/tachiyomi/ui/manga/merged/EditMergedMangaItem.kt",
        "eu/kanade/tachiyomi/ui/manga/merged/EditMergedSettingsHeaderAdapter.kt",
        // RecyclerView parts of the download queue (replaced by DownloadQueueList, see override/)
        "eu/kanade/tachiyomi/ui/download/DownloadAdapter.kt",
        "eu/kanade/tachiyomi/ui/download/DownloadHeaderHolder.kt",
        "eu/kanade/tachiyomi/ui/download/DownloadHeaderItem.kt",
        "eu/kanade/tachiyomi/ui/download/DownloadHolder.kt",
        "eu/kanade/tachiyomi/ui/download/DownloadItem.kt",
        // View-based reader viewers (replaced by Compose viewers, see override/.../ui/reader)
        "eu/kanade/tachiyomi/ui/reader/viewer/pager/Pager.kt",
        "eu/kanade/tachiyomi/ui/reader/viewer/pager/PagerPageHolder.kt",
        "eu/kanade/tachiyomi/ui/reader/viewer/pager/PagerTransitionHolder.kt",
        "eu/kanade/tachiyomi/ui/reader/viewer/pager/PagerViewerAdapter.kt",
        "eu/kanade/tachiyomi/ui/reader/viewer/webtoon/WebtoonAdapter.kt",
        "eu/kanade/tachiyomi/ui/reader/viewer/webtoon/WebtoonBaseHolder.kt",
        "eu/kanade/tachiyomi/ui/reader/viewer/webtoon/WebtoonFrame.kt",
        "eu/kanade/tachiyomi/ui/reader/viewer/webtoon/WebtoonLayoutManager.kt",
        "eu/kanade/tachiyomi/ui/reader/viewer/webtoon/WebtoonPageHolder.kt",
        "eu/kanade/tachiyomi/ui/reader/viewer/webtoon/WebtoonRecyclerView.kt",
        "eu/kanade/tachiyomi/ui/reader/viewer/webtoon/WebtoonTransitionHolder.kt",
        "eu/kanade/tachiyomi/ui/reader/viewer/ReaderProgressIndicator.kt",
        "eu/kanade/tachiyomi/ui/reader/viewer/ReaderTransitionView.kt",
        "eu/kanade/tachiyomi/ui/reader/viewer/GestureDetectorWithLongTap.kt",
        "eu/kanade/tachiyomi/ui/reader/viewer/ReaderButton.kt",
        "eu/kanade/tachiyomi/ui/reader/ReaderNavigationOverlayView.kt",
    )
}

// --- Android build outputs the sources expect: R (app resources + flagkit + moko strings) and BuildConfig ---
val generatedJava = layout.buildDirectory.dir("generated/android/java")
val generatedRes = layout.buildDirectory.dir("generated/android/resources")
// res/xml/locales_config.xml, like Komikku's GenerateLocalesConfigTask: one locale per non-empty i18n folder.
val generateLocalesConfig by tasks.registering {
    val localeFiles = fileTree(rootDir.resolve("komikku/i18n/src/commonMain/moko-resources")) { include("*/strings.xml") }
    val output = layout.buildDirectory.dir("generated/android/locales")
    inputs.files(localeFiles)
    outputs.dir(output)
    doLast {
        val empty = "<resources>\\s*</resources>|<resources\\s*/>".toRegex()
        val locales = localeFiles.files.filterNot { it.readText().contains(empty) }
            .map { it.parentFile.name.replace("base", "en").replace("-r", "-").replace("+", "-") }
            .distinct().sorted()
        output.get().file("xml/locales_config.xml").asFile.apply {
            parentFile.mkdirs()
            writeText(
                "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" +
                    "<locale-config xmlns:android=\"http://schemas.android.com/apk/res/android\">\n" +
                    locales.joinToString("") { "    <locale android:name=\"$it\"/>\n" } +
                    "</locale-config>\n",
            )
        }
    }
}

val generateAppR by tasks.registering(GenerateAndroidR::class) {
    // Android merges the resources of the libraries into the app's R: flagkit's flags, moko's strings.
    resDirs.from(
        file("src/main/res"),
        rootDir.resolve("komikku/presentation-core/src/main/res"),
        rootDir.resolve("komikku/flagkit/src/main/res"),
        generateLocalesConfig,
    )
    // The Android libraries' own resources (appcompat, material…): their R.txt
    aars.from(
        configurations.runtimeClasspath.map { classpath ->
            classpath.incoming.artifactView {
                attributes.attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, "aar")
                lenient(true)
            }.files
        },
    )
    // Komikku uses non-transitive R classes: the modules whose resources are merged here get the same R
    aliasPackages.set(
        listOf("eu.kanade.tachiyomi.source", "tachiyomi.presentation.core", "tachiyomi.i18n", "com.murgupluoglu.flagkit"),
    )
    valuesDirs.from(
        listOf("i18n", "i18n-sy", "i18n-kmk").map { rootDir.resolve("komikku/$it/src/commonMain/moko-resources/base") },
    )
    packageName.set("eu.kanade.tachiyomi")
    packageId.set(0x7f)
    sourceDir.set(generatedJava.map { it.dir("app") })
    resourceDir.set(generatedRes.map { it.dir("app") })
}
// The desktop repository's last commit (the About screen shows its date); fixed values without git (source archive)
fun git(vararg args: String): String? =
    runCatching {
        providers.exec {
            commandLine("git", *args)
            workingDir = rootDir
        }.standardOutput.asText.get().trim().ifEmpty { null }
    }.getOrNull()
val buildTime = git("log", "-1", "--format=%ct")?.toLongOrNull()
    ?.let { Instant.ofEpochSecond(it).toString() } ?: "2026-01-01T00:00:00Z"
val generateBuildConfig by tasks.registering(GenerateBuildConfig::class) {
    packageName.set("eu.kanade.tachiyomi")
    fields.putAll(
        mapOf(
            "APPLICATION_ID" to "String \"app.komikku\"",
            "BUILD_TYPE" to "String \"release\"",
            "DEBUG" to "boolean false",
            "VERSION_CODE" to "int 82",
            "VERSION_NAME" to "String \"1.14.2\"",
            "COMMIT_COUNT" to "String \"${git("rev-list", "--count", "HEAD") ?: "0"}\"",
            "COMMIT_SHA" to "String \"${git("rev-parse", "--short", "HEAD") ?: "desktop"}\"",
            "BUILD_TIME" to "String \"$buildTime\"",
            "TELEMETRY_INCLUDED" to "boolean false",
            "UPDATER_ENABLED" to "boolean false",
        ),
    )
    sourceDir.set(generatedJava.map { it.dir("buildconfig") })
}
val generateViewBindings by tasks.registering(GenerateViewBindings::class) {
    layoutDirs.from(file("src/main/res/layout"))
    packageName.set("eu.kanade.tachiyomi")
    // Reader layouts: the reader is rebuilt in Compose (override/.../ui/reader)
    excludedLayouts.addAll("reader_activity", "reader_error")
    sourceDir.set(generatedJava.map { it.dir("viewbinding") })
}
sourceSets.main {
    java.srcDir(generateViewBindings.map { it.sourceDir })
    java.srcDir(generateAppR.map { it.sourceDir })
    java.srcDir(generateBuildConfig.map { it.sourceDir })
    resources.srcDir(generateAppR.map { it.resourceDir })
}

dependencies {
    implementation(projects.composeCompat)
    implementation(projects.komikkuI18n)
    implementation(projects.komikkuI18nKmk)
    implementation(projects.komikkuI18nSy)
    implementation(projects.komikkuCoreArchive)
    implementation(projects.komikkuCoreCommon)
    implementation(projects.komikkuCoreMetadata)
    implementation(projects.komikkuSourceApi)
    implementation(projects.komikkuSourceLocal)
    implementation(projects.komikkuData)
    implementation(projects.komikkuDomain)
    implementation(projects.komikkuPresentationCore)
    implementation(projects.komikkuTelemetry)

    // Compose (Compose Multiplatform desktop)
    implementation(compose.desktop.currentOs)
    implementation(compose.foundation)
    implementation(libs.compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(compose.animation)
    implementation(compose.animationGraphics)
    implementation(compose.uiUtil)
    implementation("androidx.navigationevent:navigationevent:1.2.0")

    implementation("androidx.paging:paging-common:3.4.1")
    implementation("androidx.paging:paging-compose:3.4.1")
    implementation("androidx.sqlite:sqlite-bundled:2.6.2")
    implementation("com.eygraber:sqldelight-androidx-driver:0.0.17")

    implementation(libs.kotlin.reflect)
    implementation("org.jetbrains.kotlinx:kotlinx-collections-immutable:0.5.2")
    implementation(libs.coroutines.core)

    // KMP libraries Komikku uses (JVM variants)
    implementation(libs.komikku.injekt)
    implementation("io.coil-kt.coil3:coil:${libs.versions.coil.get()}")
    implementation("io.coil-kt.coil3:coil-compose:${libs.versions.coil.get()}")
    implementation("io.coil-kt.coil3:coil-network-okhttp:${libs.versions.coil.get()}")
    implementation("cafe.adriel.voyager:voyager-navigator:1.1.0-beta03")
    implementation("cafe.adriel.voyager:voyager-screenmodel:1.1.0-beta03")
    implementation("cafe.adriel.voyager:voyager-tab-navigator:1.1.0-beta03")
    implementation("cafe.adriel.voyager:voyager-transitions:1.1.0-beta03")
    implementation("com.mohamedrejeb.richeditor:richeditor-compose:1.0.0-rc13")
    implementation("com.mikepenz:aboutlibraries-compose-m3:15.0.3")

    // Native gamepad (SDL3). Packages are built on their own OS/arch: only ship that platform's natives.
    implementation(libs.lwjgl.core)
    implementation(libs.lwjgl.sdl)
    val lwjglNatives = run {
        val os = System.getProperty("os.name").lowercase()
        val arm = System.getProperty("os.arch") in setOf("aarch64", "arm64")
        when {
            os.startsWith("win") -> if (arm) "natives-windows-arm64" else "natives-windows"
            os.startsWith("mac") -> if (arm) "natives-macos-arm64" else "natives-macos"
            else -> if (arm) "natives-linux-arm64" else "natives-linux"
        }
    }
    runtimeOnly(variantOf(libs.lwjgl.core) { classifier(lwjglNatives) })
    runtimeOnly(variantOf(libs.lwjgl.sdl) { classifier(lwjglNatives) })
    implementation("io.github.fornewid:material-motion-compose-core:2.0.1")
    implementation("me.saket.swipe:swipe:1.3.0")
    implementation("io.woong.compose.grid:grid:1.2.2")
    implementation("sh.calvin.reorderable:reorderable:3.1.0")
    implementation("com.mikepenz:multiplatform-markdown-renderer:0.39.2")
    implementation("com.mikepenz:multiplatform-markdown-renderer-coil3:0.39.2")
    implementation("com.materialkolor:material-kolor:5.0.0-alpha07")
    implementation("dev.chrisbanes.haze:haze:1.7.2")
    implementation("com.github.skydoves:colorpicker-compose:1.2.0")
    implementation("com.aallam.similarity:string-similarity-kotlin:0.1.0")
    implementation("androidx.lifecycle:lifecycle-common:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime:2.10.0")

    // JVM libraries
    implementation(libs.apksig) // extension APK signatures (see komikku.desktop.extension.DesktopApk)
    implementation(libs.dex2jar.translator)
    implementation(libs.dex2jar.tools)
    implementation(libs.apk.parser)
    implementation(libs.asm)
    implementation(libs.rxjava)
    implementation(libs.bundles.okhttp)
    implementation(libs.serialization.json)
    implementation(libs.serialization.json.okio)
    implementation(libs.serialization.protobuf)
    implementation(libs.serialization.xml.core)
    implementation(libs.serialization.xml)
    implementation(libs.jsoup)
    implementation("com.jakewharton:disklrucache:2.0.2")
    implementation("com.github.komikku-app:UniFile:084a54140a")
    implementation("com.squareup.logcat:logcat:0.4")
    implementation("com.elvishew:xlog:1.11.1")
    implementation("com.google.apis:google-api-services-drive:v3-rev20261106-2.9.2")

    // Android-only libraries: compiled against their classes.jar (the code using them gets a desktop override)
    implementation("androidx.annotation:annotation-jvm:1.10.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.biometric:biometric-ktx:1.2.0-alpha05")
    implementation("androidx.constraintlayout:constraintlayout:2.2.1")
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("androidx.viewpager:viewpager:1.1.0")
    implementation("androidx.interpolator:interpolator:1.0.0")
    implementation("androidx.work:work-runtime:2.11.2")
    implementation("androidx.room:room-runtime:2.7.0") // android flavour, see the substitution below
    implementation("androidx.palette:palette-ktx:1.0.0")
    implementation("com.google.android.material:material:1.14.0")
    implementation("eu.davidea:flexible-adapter:5.1.0")
    implementation("com.github.chrisbanes:PhotoView:2.3.0")
    implementation("com.github.tachiyomiorg:DirectionalViewPager:1.0.0") {
        exclude(group = "androidx.viewpager", module = "viewpager")
    }
    implementation("com.github.tachiyomiorg:subsampling-scale-image-view:66e0db195d") {
        exclude(module = "image-decoder")
    }
    implementation("com.github.tachiyomiorg:image-decoder:41c059e540")
    implementation("com.jakewharton.timber:timber:5.0.1")
    implementation("me.zhanghai.android.materialratingbar:library:1.4.0")
    implementation("net.zetetic:sqlcipher-android:4.19.1")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("androidx.cardview:cardview:1.0.0")
    implementation("androidx.concurrent:concurrent-futures-ktx:1.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:${libs.versions.coroutines.get()}")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    // lifecycle-process: replaced by compose-compat's ProcessLifecycleOwner (driven by the desktop window)
    implementation("io.github.kevinnzou:compose-webview:0.33.6")
    implementation("com.github.a914-gowtham:compose-ratingbar:1.3.12")
}

// --- Desktop shell: entry point, window and the routing of Android intents (translation/app/desktop) ---
kotlin.sourceSets.named("main") { kotlin.srcDir(rootProject.file("translation/app/desktop")) }
sourceSets.main { resources.srcDir(rootProject.file("translation/app/desktop-resources")) }

compose.desktop {
    application {
        mainClass = "komikku.desktop.shell.MainKt"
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
            // JCEF (WebView)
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

        // Same package name as the first desktop app (the former rewrite): installing this one replaces it.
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
            packageVersion = "1.14.2"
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
                iconFile.set(rootProject.file("translation/app/desktop-resources/icon.png"))
                shortcut = true
                appCategory = "Graphics"
                menuGroup = "Graphics"
            }
            windows {
                iconFile.set(rootProject.file("translation/app/icons/icon.ico"))
                menu = true
                menuGroup = "Komikku"
                shortcut = true
                perUserInstall = true
                dirChooser = true
                upgradeUuid = "6f0c3a52-7d1e-4b8a-9a43-2f5f2c1d9e71"
            }
            macOS {
                iconFile.set(rootProject.file("translation/app/icons/icon.icns"))
                bundleID = "app.komikku.desktop"
                appCategory = "public.app-category.books"
            }
        }
    }
}

// WorkManager's database is generated for Room's Android flavour (androidx.collection maps, LiveData, compat
// builder): run that one, over android-compat's JDBC-backed android.database.sqlite.
configurations.configureEach {
    resolutionStrategy.dependencySubstitution {
        substitute(module("androidx.room:room-runtime-jvm")).using(module("androidx.room:room-runtime-android:2.7.0"))
        substitute(module("androidx.sqlite:sqlite-jvm")).using(module("androidx.sqlite:sqlite-android:2.7.0"))
    }
}


// Open source licenses screen: the AboutLibraries JSON (res/raw on Android) as a classpath resource. The plugin
// reads a configuration of its own: runtimeClasspath asks for artifactType=jar (AAR transform), which the plugin
// copies onto its POM lookups.
val aboutLibs by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
    extendsFrom(configurations.implementation.get(), configurations.runtimeOnly.get())
    attributes {
        configurations.runtimeClasspath.get().attributes.let { source ->
            source.keySet().filter { it != ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE }.forEach {
                @Suppress("UNCHECKED_CAST")
                attribute(it as Attribute<Any>, source.getAttribute(it)!!)
            }
        }
    }
}
val aboutLibrariesDir = layout.buildDirectory.dir("generated/aboutLibraries")
aboutLibraries {
    collect {
        all.set(true)
        filterVariants.add("aboutLibs")
    }
    export {
        outputFile.set(aboutLibrariesDir.map { it.file("aboutlibraries.json") })
    }
}
sourceSets.main { resources.srcDir(aboutLibrariesDir) }
tasks.named("processResources") { dependsOn("exportLibraryDefinitions") }

// The launcher's .cfg: jpackage lists the jars there alphabetically, while the translation layer needs Gradle's order
// (its shims — compose-compat, android-compat… — shadow the classes they replace, e.g. androidx.activity.compose),
// and the launcher crashes (setenv in jvmLauncherStartJvm) on a classpath this long (~340 jars). So the .cfg gets a
// single small jar whose manifest Class-Path lists the others, in Gradle's order. Every package format is made from
// this app image, so fixing it here fixes them all.
tasks.matching { it.name == "createDistributable" || it.name == "createReleaseDistributable" }.configureEach {
    val order = configurations.runtimeClasspath.map { cp -> cp.files.map { it.nameWithoutExtension } }
    val binaries = layout.buildDirectory.dir("compose/binaries")
    doLast {
        val names = order.get()
        binaries.get().asFileTree.matching { include("**/*.cfg") }.forEach { cfg ->
            val lines = cfg.readLines()
            val first = lines.indexOfFirst { it.startsWith("app.classpath=") }
            if (first < 0) return@forEach
            val (entries, others) = lines.partition { it.startsWith("app.classpath=") }
            // "$APPDIR/x.jar" on Linux/macOS, "$APPDIR\x.jar" on Windows
            val separator = if (entries.first().contains('\\')) "\\" else "/"
            val jars = entries.map { it.substringAfterLast('/').substringAfterLast('\\') }.filter { it != "classpath.jar" }
            if (jars.isEmpty()) return@forEach // already done
            // The main jar (this module) stays first; jar names carry a hash after the version: name-version-hash.jar
            val main = jars.first { it.startsWith("${project.name}-") }
            val sorted = listOf(main) + (jars - main).sortedBy { jar ->
                val base = jar.removeSuffix(".jar").substringBeforeLast('-')
                names.indexOf(base).let { if (it < 0) Int.MAX_VALUE else it }
            }
            val manifest = Manifest().apply {
                mainAttributes[Attributes.Name.MANIFEST_VERSION] = "1.0"
                mainAttributes[Attributes.Name.CLASS_PATH] = sorted.joinToString(" ")
            }
            JarOutputStream(cfg.resolveSibling("classpath.jar").outputStream(), manifest).close()
            val classpath = listOf("app.classpath=\$APPDIR${separator}classpath.jar")
            cfg.writeText((others.take(first) + classpath + others.drop(first)).joinToString("\n", postfix = "\n"))
        }
    }
}

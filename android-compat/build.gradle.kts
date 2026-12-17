plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(libs.bundles.shared)
    api(libs.android.stubs)
    // CookieManager backed by a persistent OkHttp cookie store (webkit/PersistentCookieStore.kt)
    implementation(libs.okhttp.core)
    // XmlPullParser implementation (Resources.getXml…)
    api("net.sf.kxml:kxml2:2.3.0")
    compileOnly(libs.apksig)
    compileOnly(libs.android.annotations)
    api(libs.rhino)
    api(libs.settings.core)
    api(libs.settings.serialization)
    api(libs.icu4j)
    api(libs.bundles.imageio)
    // Context extends coil3.PlatformContext (see Context.java)
    api("io.coil-kt.coil3:coil-core:${libs.versions.coil.get()}")
}

// Context extends coil3.PlatformContext: compile it against a stub exposing Kotlin's synthetic constructor
// (src/coilStub), placed before the real Coil on the compile classpath.
val coilStub = sourceSets.create("coilStub")
dependencies {
    "coilStubCompileOnly"(kotlin("stdlib"))
}
sourceSets.main {
    compileClasspath = coilStub.output + compileClasspath
}

// Real Android framework classes for the desktop runtime. The android-jar dependency only has stubs (every method
// throws "Stub!"); the pure-Java framework classes listed in framework-classes.txt are copied from Robolectric's
// android-all (AOSP, Apache 2.0) and placed in android-compat's output, ahead of the stubs. Classes android-compat
// implements itself (src/main/java) are never copied.
val androidAll = configurations.create("androidAll") { isTransitive = false }
dependencies {
    androidAll("org.robolectric:android-all:16-robolectric-13921718-2")
}
val extractFrameworkClasses by tasks.registering(Sync::class) {
    val listFile = file("framework-classes.txt")
    inputs.file(listFile)
    val own = fileTree("src/main/java") { include("**/*.java", "**/*.kt") }.files
        .map { it.relativeTo(file("src/main/java")).path.substringBeforeLast('.') }
        .toSet()
    from({ zipTree(androidAll.singleFile) }) {
        val patterns = listFile.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        patterns.forEach { pattern ->
            val path = pattern.replace('.', '/')
            include("$path.class", "$path\$*.class")
        }
        exclude { element ->
            val name = element.relativePath.pathString.removeSuffix(".class").substringBefore('$')
            name in own
        }
    }
    into(layout.buildDirectory.dir("framework-classes"))
}
sourceSets.main {
    output.dir(mapOf("builtBy" to extractFrameworkClasses), layout.buildDirectory.dir("framework-classes"))
}

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(libs.bundles.shared)
    api(libs.android.stubs)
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

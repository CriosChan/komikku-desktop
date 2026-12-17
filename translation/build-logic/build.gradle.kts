plugins {
    `kotlin-dsl`
}

// The JDK running Gradle may be a distro build without javac.
kotlin {
    jvmToolchain(libs.versions.jvmTarget.get().toInt())
}

dependencies {
    implementation("org.jetbrains.kotlin:kotlin-gradle-plugin:${libs.versions.kotlin.get()}")
}

gradlePlugin {
    plugins {
        register("komikkuModule") {
            id = "komikku.module"
            implementationClass = "KomikkuModulePlugin"
        }
        register("androidLibraries") {
            id = "komikku.android-libraries"
            implementationClass = "AndroidLibrariesPlugin"
        }
    }
}

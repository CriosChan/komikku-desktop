// Komikku's data layer (SQLDelight database + repositories) for the JVM.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.sqldelight)
    id("komikku.module")
}

sqldelight {
    databases {
        create("Database") {
            packageName.set("tachiyomi.data")
            dialect("app.cash.sqldelight:sqlite-3-38-dialect:${libs.versions.sqldelight.get()}")
        }
    }
}

kotlin {
    compilerOptions {
        optIn.add("kotlinx.serialization.ExperimentalSerializationApi")
    }
}

dependencies {
    implementation(projects.komikkuSourceApi)
    implementation(projects.komikkuDomain)
    implementation(projects.komikkuCoreCommon)
    implementation(libs.serialization.json)
    implementation(libs.serialization.json.okio)
    implementation(libs.serialization.protobuf)

    // Android uses the androidx driver; on desktop the JDBC sqlite driver.
    api(libs.sqldelight.driver)
    api(libs.sqldelight.coroutines)
    api("app.cash.sqldelight:androidx-paging3-extensions:${libs.versions.sqldelight.get()}")
}

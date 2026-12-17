# Translation layer

Komikku (`komikku/`, git submodule) is built for the desktop **as is**: each Komikku module is a Gradle
project whose sources stay in the submodule. Only what really depends on Android is translated here.

| Komikku module | Gradle project | Desktop changes |
|---|---|---|
| `i18n`, `i18n-sy`, `i18n-kmk` | `:komikku-i18n*` | none (moko-resources JVM) |
| `core/common` | `:komikku-core-common` | overrides: `Localize.kt`, `GLUtil.kt` |
| `source-api` | `:komikku-source-api` | `jvmMain` actuals (copied from `androidMain`) |
| `domain` | `:komikku-domain` | override: `StorageManager.kt` |
| `data` | `:komikku-data` | none (SQLDelight with the JDBC driver) |

How it works (`build-logic/src/main/kotlin/KomikkuModulePlugin.kt`):

- `translation/<module>/build.gradle.kts` is the module's build file (Komikku's own targets Android).
- `translation/<module>/override/<path>` replaces `komikku/<module>/src/main/{java,kotlin}/<path>`:
  same package, same API, desktop implementation. Everything else compiles unchanged.
- `komikkuModule.exclude("path")` drops a file with no desktop equivalent.
- Android libraries (AAR) are used through their `classes.jar`; the Android framework comes from
  `android-compat` (real implementations: Context, Uri, Bitmap on Java2D, SharedPreferences, …).
- Outputs go to `build/komikku/<module>`; the submodule is never modified.

Updating Komikku = moving the submodule, then fixing the overrides whose original changed.

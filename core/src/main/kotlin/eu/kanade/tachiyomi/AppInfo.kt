package eu.kanade.tachiyomi

import komikku.desktop.core.BuildConfig

/**
 * Used by extensions (e.g. MangaDex builds its User-Agent with it).
 * Same API as Komikku's / Suwayomi's `eu.kanade.tachiyomi.AppInfo`.
 */
@Suppress("UNUSED")
object AppInfo {
    /** @since extension-lib 1.3 */
    fun getVersionCode(): Int = BuildConfig.VERSION_CODE

    /** @since extension-lib 1.3 */
    fun getVersionName(): String = BuildConfig.VERSION_NAME

    /**
     * MIME types the reader can decode (Skia + ImageIO). AVIF/HEIF/JXL are not advertised: they can't be shown.
     *
     * @since extension-lib 1.5
     */
    fun getSupportedImageMimeTypes(): List<String> = listOf("image/jpeg", "image/png", "image/webp", "image/gif")
}

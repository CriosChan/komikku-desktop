@file:Suppress("ClassName", "unused")

package eu.kanade.tachiyomi.source.model

// Types of the newer extensions-lib (SManga.ContentRating, SManga.ReadingMode, SManga.Tracker, SChapter.Thumbnail)
// that Komikku's source-api doesn't have yet. Recent extensions reference them in code guarded by a feature check
// (SManga::class.java.getMethod("getContentRating") …), which stays false here as the getters don't exist.
// ART resolves the missing classes lazily so that code is simply never run; HotSpot's verifier loads them up front
// and the extension class fails with NoClassDefFoundError. Declaring them under their binary names
// (SManga$ContentRating…) is enough for verification; the values mirror the ones the extensions carry.

enum class `SManga$ContentRating` { Everyone, Teen, Mature, Adults }

enum class `SManga$ReadingMode` { RightToLeft, LeftToRight, LongStrip }

enum class `SManga$Tracker` {
    AniList,
    AnimePlanet,
    Bangumi,
    Comick,
    Hikka,
    Kitsu,
    MangaBaka,
    MangaUpdates,
    MyAnimeList,
    NovelUpdates,
    Shikimori,
}

class `SChapter$Thumbnail`(val url: String, val aspectRatio: Double)

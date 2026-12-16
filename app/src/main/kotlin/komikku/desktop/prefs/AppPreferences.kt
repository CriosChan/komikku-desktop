package komikku.desktop.prefs

enum class ThemeMode { System, Light, Dark }

enum class AppTheme(
    val label: String,
) {
    Default("Komikku (défaut)"),
    Catppuccin("Catppuccin"),
    Cloudflare("Cloudflare"),
    Cottoncandy("Cotton candy"),
    Doom("Doom"),
    GreenApple("Green Apple"),
    Lavender("Lavender"),
    Matrix("Matrix"),
    MidnightDusk("Midnight Dusk"),
    Mocha("Mocha"),
    Monochrome("Monochrome"),
    Nord("Nord"),
    Sapphire("Sapphire"),
    Strawberry("Strawberry Daiquiri"),
    Tako("Tako"),
    TealTurqoise("Teal & Turquoise"),
    TidalWave("Tidal Wave"),
    YinYang("Yin & Yang"),
    Yotsuba("Yotsuba"),
}

enum class ReadingMode(
    val label: String,
) {
    RightToLeft("Paginé (droite à gauche)"),
    LeftToRight("Paginé (gauche à droite)"),
    Vertical("Paginé (vertical)"),
    Webtoon("Webtoon"),
    ContinuousVertical("Vertical continu (avec marges)"),
    ;

    val isPaged get() = this == RightToLeft || this == LeftToRight || this == Vertical
}

enum class ImageScale(
    val label: String,
) {
    FitScreen("Ajuster à l'écran"),
    FitWidth("Ajuster à la largeur"),
    FitHeight("Ajuster à la hauteur"),
    OriginalSize("Taille originale"),
}

enum class LibraryDisplayMode(
    val label: String,
) {
    CompactGrid("Grille compacte"),
    ComfortableGrid("Grille confortable"),
    CoverOnlyGrid("Couvertures seules"),
    List("Liste"),
}

enum class LibrarySort(
    val label: String,
) {
    Alphabetical("Alphabétique"),
    LastRead("Dernière lecture"),
    LastUpdate("Dernière mise à jour"),
    UnreadCount("Chapitres non lus"),
    TotalChapters("Nombre de chapitres"),
    LatestChapter("Dernier chapitre"),
    ChapterFetchDate("Date de récupération"),
    DateAdded("Date d'ajout"),
}

enum class TriState { Off, Include, Exclude }

class AppPreferences(
    store: PreferenceStore,
) {
    // Appearance
    val themeMode = store.enum("theme_mode", ThemeMode.System)
    val appTheme = store.enum("app_theme", AppTheme.Default)
    val amoled = store.boolean("theme_amoled", false)
    val uiScale = store.float("ui_scale", komikku.desktop.LaunchOptions.defaultUiScale())
    val nativeGamepad = store.boolean("native_gamepad", true)

    // Library
    val libraryDisplayMode = store.enum("library_display_mode", LibraryDisplayMode.ComfortableGrid)
    val libraryColumns = store.int("library_columns", 0) // 0 = auto
    val librarySort = store.enum("library_sort", LibrarySort.Alphabetical)
    val librarySortAscending = store.boolean("library_sort_ascending", true)
    val libraryFilterUnread = store.enum("library_filter_unread", TriState.Off)
    val libraryFilterStarted = store.enum("library_filter_started", TriState.Off)
    val libraryFilterDownloaded = store.enum("library_filter_downloaded", TriState.Off)
    val libraryFilterBookmarked = store.enum("library_filter_bookmarked", TriState.Off)
    val libraryFilterCompleted = store.enum("library_filter_completed", TriState.Off)
    val libraryShowUnreadBadge = store.boolean("library_unread_badge", true)
    val libraryShowDownloadBadge = store.boolean("library_download_badge", true)
    val libraryShowLanguageBadge = store.boolean("library_language_badge", false)
    val libraryShowCategoryTabs = store.boolean("library_category_tabs", true)
    val libraryShowItemCount = store.boolean("library_item_count", true)
    val lastUsedCategory = store.long("last_used_category", 0)
    val defaultCategory = store.long("default_category", -1)

    // Library updates
    val libraryUpdateIntervalHours = store.int("library_update_interval", 0) // 0 = manual
    val libraryUpdateOnlyCompleted = store.boolean("library_update_skip_completed", true)
    val libraryUpdateOnlyStarted = store.boolean("library_update_skip_unstarted", false)
    val libraryUpdateOnlyRead = store.boolean("library_update_skip_unread", false)
    val libraryUpdateRefreshMetadata = store.boolean("library_update_refresh_metadata", false)
    val libraryUpdateLastTimestamp = store.long("library_update_last", 0)
    val libraryUpdateCategoriesIncluded = store.stringSet("library_update_categories", emptySet())
    val libraryUpdateCategoriesExcluded = store.stringSet("library_update_categories_exclude", emptySet())

    // Reader
    val readingMode = store.enum("reader_mode", ReadingMode.RightToLeft)
    val imageScale = store.enum("reader_image_scale", ImageScale.FitScreen)
    val readerBackground = store.int("reader_background", 2) // 0 white, 1 grey, 2 black, 3 auto
    val readerShowPageNumber = store.boolean("reader_page_number", true)
    val readerFullscreen = store.boolean("reader_fullscreen", false)
    val readerDualPage = store.boolean("reader_dual_page", false)
    val readerDualPageInvert = store.boolean("reader_dual_page_invert", false)
    val readerWebtoonPadding = store.int("reader_webtoon_padding", 0) // percent of width
    val readerWebtoonGap = store.boolean("reader_webtoon_gap", false)
    val readerPreloadPages = store.int("reader_preload", 4)
    val readerSkipRead = store.boolean("reader_skip_read", false)
    val readerSkipFiltered = store.boolean("reader_skip_filtered", true)
    val readerSkipDuplicate = store.boolean("reader_skip_dupe", false)
    val readerScrollAmount = store.int("reader_scroll_amount", 75) // percent of viewport
    val readerAlwaysShowChapterTransition = store.boolean("reader_chapter_transition", true)
    val readerCropBorders = store.boolean("reader_crop_borders", false)
    val readerSmoothScaling = store.boolean("reader_smooth_scaling", true)
    val readerInvertClicks = store.boolean("reader_invert_clicks", false)

    // Downloads
    val downloadsDirectory = store.string("downloads_dir", "")
    val downloadAsCbz = store.boolean("download_cbz", true)
    val downloadParallelSources = store.int("download_parallel_sources", 3)
    val downloadParallelPages = store.int("download_parallel_pages", 2)
    val downloadNewChapters = store.boolean("download_new_chapters", false)
    val downloadNewChaptersOnlyUnread = store.boolean("download_new_only_unread", true)
    val removeAfterRead = store.boolean("remove_after_read", false)
    val removeBookmarkedChapters = store.boolean("remove_bookmarked", false)
    val autoDownloadWhileReading = store.int("auto_download_while_reading", 0)

    // Browse
    val enabledLanguages = store.stringSet("source_languages", setOf("all", "en", "fr"))
    val showNsfwSources = store.boolean("show_nsfw_source", true)
    val pinnedSources = store.stringSet("pinned_catalogues", emptySet())
    val disabledSources = store.stringSet("hidden_catalogues", emptySet())
    val lastUsedSource = store.long("last_catalogue_source", -1)
    val hideInLibraryItems = store.boolean("browse_hide_in_library_items", false)
    val searchPinnedSourcesOnly = store.boolean("search_pinned_sources_only", false)
    val browseDisplayMode = store.enum("browse_display_mode", LibraryDisplayMode.CompactGrid)

    // History / updates
    val historyHideFavoritesOnly = store.boolean("history_favorites_only", false)

    // Network
    val userAgent = store.string("default_user_agent", "")
    val dohProvider = store.int("doh_provider", -1)
    val flareSolverrEnabled = store.boolean("flaresolverr_enabled", false)
    val flareSolverrUrl = store.string("flaresolverr_url", "http://localhost:8191")
    val webViewEnabled = store.boolean("webview_enabled", true)

    // Sync (SyncYomi)
    val syncEnabled = store.boolean("sync_enabled", false)
    val syncHost = store.string("sync_client_host", "https://sync.tachiyomi.org")
    val syncApiKey = store.string("sync_client_api_key", "")
    val syncLastEtag = store.string("sync_last_etag", "")
    val syncLastTimestamp = store.long("sync_last_timestamp", 0)
    val syncDeviceId = store.string("sync_device_id", "")
    val syncIntervalMinutes = store.int("sync_interval_minutes", 0)
    val syncOnStart = store.boolean("sync_on_app_start", true)
    val syncAfterReading = store.boolean("sync_on_chapter_read", true)

    // Trackers
    val trackAutoUpdate = store.boolean("pref_auto_update_manga_sync_key", true)
    val trackAutoAddOnFavorite = store.boolean("track_auto_add_on_favorite", false)
    val malOAuth = store.string("track_token_1", "")
    val malUsername = store.string("track_username_1", "")
    val malCodeVerifier = store.string("track_pkce_code_verifier_1", "")
    val anilistToken = store.string("track_token_2", "")
    val anilistUserId = store.string("track_username_2", "")
    val anilistScoreType = store.string("anilist_score_type", "POINT_10")
    val socksProxyEnabled = store.boolean("socks_proxy_enabled", false)
    val socksProxyVersion = store.int("socks_proxy_version", 5)
    val socksProxyHost = store.string("socks_proxy_host", "")
    val socksProxyPort = store.string("socks_proxy_port", "")

    // Backups
    val backupIntervalHours = store.int("backup_interval", 24)
    val backupMaxFiles = store.int("backup_slots", 5)
    val backupLastTimestamp = store.long("backup_last", 0)

    // Security / misc
    val incognito = store.boolean("incognito_mode", false)
    val relativeTime = store.boolean("relative_time_v2", true)
    val firstLaunch = store.boolean("first_launch", true)
    val windowWidth = store.int("window_width", 1280)
    val windowHeight = store.int("window_height", 820)
    val windowMaximized = store.boolean("window_maximized", false)
}

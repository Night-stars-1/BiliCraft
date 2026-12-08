package io.github.bilimisc.config

import android.content.SharedPreferences

/**
 * Shared preference schema for all BiliMisc features (32 classic misc + 19 purification &
 * customization features) plus module UI/diagnostics controls.
 */
object MiscPrefs {
    const val PREFS_GROUP = "bili_misc_prefs"

    // Supported Bilibili package names
    val TARGET_PACKAGES = listOf(
        "tv.danmaku.bili",
        "tv.danmaku.bilibilihd",
        "com.bilibili.app.in",
        "com.bilibili.app.blue",
    )

    // --- Group 1: Playback, Quality, Danmaku & Subtitle (12) ---
    const val KEY_PLAY_ARC_CONF = "play_arc_conf"
    const val KEY_REPLACE_STORY_VIDEO = "replace_story_video"
    const val KEY_AUTO_GENERATE_SUBTITLE = "auto_generate_subtitle"
    const val KEY_FORBID_PLAYER_LONG_CLICK_ACCELERATE = "forbid_player_long_click_accelerate"
    const val KEY_DEFAULT_SPEED = "default_speed"
    const val KEY_LONG_PRESS_SPEED = "long_press_speed"
    const val KEY_HALF_SCREEN_QUALITY = "half_screen_quality"
    const val KEY_FULL_SCREEN_QUALITY = "full_screen_quality"
    const val KEY_DANMAKU_FILTER_WEIGHT = "danmaku_filter_weight"
    const val KEY_DISABLE_VIP_DM_COLORFUL = "disable_vip_dm_colorful"
    const val KEY_AUTO_LIKE = "auto_like"
    const val KEY_ENABLE_AV = "enable_av"

    // --- Group 2: Live Room (4) ---
    const val KEY_REVERT_LIVE_ROOM_FEED = "revert_live_room_feed"
    const val KEY_FORBID_SWITCH_LIVE_ROOM = "forbid_switch_live_room"
    const val KEY_DISABLE_LIVE_ROOM_DOUBLE_CLICK = "disable_live_room_double_click"
    const val KEY_LIVE_QUALITY = "live_quality"

    // --- Group 3: Comment, Dynamic & Images (5) ---
    const val KEY_COMMENT_COPY = "comment_copy"
    const val KEY_COMMENT_COPY_ENHANCE = "comment_copy_enhance"
    const val KEY_COPY_COMMENT = "copy_comment"
    const val KEY_BLOCK_COMMENT_GUIDE = "block_comment_guide"
    const val KEY_SAVE_COMMENT_IMAGE = "save_comment_image"

    // --- Group 4: Share, Links, Home & System Misc (11) ---
    const val KEY_TEENAGERS_MODE_DIALOG = "teenagers_mode_dialog"
    const val KEY_MINI_PROGRAM = "mini_program"
    const val KEY_PURIFY_SHARE = "purify_share"
    const val KEY_CUSTOM_LINK = "custom_link"
    const val KEY_FORCE_BROWSER = "force_browser"
    const val KEY_CUSTOM_DOWNLOAD_THREAD = "custom_download_thread"
    const val KEY_CUSTOM_DOWNLOAD_THREAD_COUNT = "custom_download_thread_count"
    const val KEY_FIX_SPACE = "fix_space"
    const val KEY_BLOCK_UPDATE = "block_update"
    const val KEY_DISABLE_AUTO_REFRESH = "disable_auto_refresh"
    const val KEY_PEGASUS_COVER_RATIO = "pegasus_cover_ratio"
    const val KEY_FAKE_NON_MULTIWINDOW = "fake_non_multiwindow"

    // --- Group 5: Ad Removal & Video Purification ---
    const val KEY_PURIFY_SPLASH = "purify_splash"
    const val KEY_CUSTOM_SPLASH_ENABLED = "custom_splash_enabled"
    const val KEY_CUSTOM_SPLASH_FULL_SCREEN = "custom_splash_full_screen"
    const val KEY_CUSTOM_SPLASH_DURATION_MS = "custom_splash_duration_ms"
    const val KEY_CUSTOM_SPLASH_VERSION = "custom_splash_version"
    const val KEY_SKIP_REWARD_AD = "skip_reward_ad"
    const val KEY_PURIFY_STORY_AD = "purify_story_ad"
    const val KEY_PURIFY_GAME_CENTER = "purify_game_center"
    const val KEY_BLOCK_VIDEO_RELATED = "block_video_related"
    const val KEY_REMOVE_VIDEO_OVERLAY = "remove_video_overlay"
    const val KEY_BLOCK_UP_AD = "block_up_ad"
    const val KEY_BLOCK_VIDEO_DETAIL_AD = "block_video_detail_ad"
    const val KEY_BLOCK_VIDEO_MENTIONS = "block_video_mentions"

    // --- Group 6: Home, Layout, Mine & Space Customization (7) ---
    const val KEY_PURIFY_HOME_FEED = "purify_home_feed"
    const val KEY_HOME_FILTER = "home_filter"
    const val KEY_HOME_FILTER_KEYWORDS = "home_filter_keywords"
    const val KEY_HOME_FILTER_UPS = "home_filter_ups"
    const val KEY_HOME_FILTER_UIDS = "home_filter_uids"
    const val KEY_HOME_FILTER_MIN_DURATION = "home_filter_min_duration"
    const val KEY_HOME_FILTER_MAX_DURATION = "home_filter_max_duration"
    const val KEY_HOME_FILTER_MIN_PLAY = "home_filter_min_play"
    const val KEY_PURIFY_HOME_TAB = "purify_home_tab"
    const val KEY_HIDDEN_HOME_TABS = "hidden_home_tabs"
    const val KEY_CUSTOMIZE_BOTTOM_BAR = "customize_bottom_bar"
    const val KEY_HIDDEN_BOTTOM_TABS = "hidden_bottom_tabs"
    const val KEY_CUSTOMIZE_MINE = "customize_mine"
    const val KEY_HIDDEN_MINE_SECTIONS = "hidden_mine_sections"
    const val KEY_MINE_MENU_STYLE = "mine_menu_style"
    const val KEY_PURIFY_MINE_RED_DOT = "purify_mine_red_dot"
    const val KEY_PURIFY_SPACE = "purify_space"
    const val KEY_HIDDEN_SPACE_TABS = "hidden_space_tabs"

    // --- Group 7: Search, Dynamic & Comment Filtering (4) ---
    const val KEY_PURIFY_SEARCH = "purify_search"
    const val KEY_FILTER_SEARCH = "filter_search"
    const val KEY_FILTER_SEARCH_KEYWORDS = "filter_search_keywords"
    const val KEY_FILTER_SEARCH_UPS = "filter_search_ups"
    const val KEY_FILTER_SEARCH_TYPES = "filter_search_types"
    const val KEY_FILTER_COMMENT = "filter_comment"
    const val KEY_FILTER_COMMENT_KEYWORDS = "filter_comment_keywords"
    const val KEY_FILTER_COMMENT_UIDS = "filter_comment_uids"
    const val KEY_FILTER_COMMENT_MIN_LEVEL = "filter_comment_min_level"
    const val KEY_FILTER_COMMENT_BLOCK_GOODS = "filter_comment_block_goods"
    const val KEY_PURIFY_DYNAMIC = "purify_dynamic"
    const val KEY_PURIFY_DYNAMIC_KEYWORDS = "purify_dynamic_keywords"
    const val KEY_PURIFY_DYNAMIC_HIDE_UP_LIST = "purify_dynamic_hide_up_list"
    const val KEY_PURIFY_DYNAMIC_HIDE_TOPIC = "purify_dynamic_hide_topic"

    // --- Module UI & Diagnostics ---
    const val KEY_UI_STYLE = "ui_style"
    const val KEY_THEME_MODE = "ui_theme_mode"
    const val KEY_THEME_KEY_COLOR = "ui_theme_key_color"
    const val KEY_THEME_COLOR_SPEC = "ui_theme_color_spec"
    const val KEY_THEME_PALETTE_STYLE = "ui_theme_palette_style"
    const val KEY_DEX_CACHE_GENERATION = "dex_cache_generation"
    const val KEY_DEBUG_LOG = "debug_log"

    data class QualityOption(val label: String, val value: String)

    val CUSTOM_SPLASH_DURATIONS = listOf(
        "700ms (极速)" to 700,
        "1000ms (默认)" to 1000,
        "1500ms" to 1500,
        "2000ms" to 2000,
        "3000ms" to 3000,
    )

    val HALF_SCREEN_QUALITIES = listOf(
        QualityOption("默认", "0"),
        QualityOption("跟随全屏清晰度", "1"),
        QualityOption("240P 极速", "6"),
        QualityOption("360P 流畅", "16"),
        QualityOption("480P 清晰", "32"),
        QualityOption("720P 高清", "64"),
        QualityOption("720P 60帧", "74"),
        QualityOption("1080P 高清", "80"),
        QualityOption("1080P 高码率", "112"),
        QualityOption("1080P 60帧", "116"),
        QualityOption("4K 超清", "120"),
        QualityOption("HDR 真彩", "125"),
        QualityOption("杜比视界", "126"),
        QualityOption("8K 超高清", "127"),
    )

    val FULL_SCREEN_QUALITIES = listOf(
        QualityOption("默认", "0"),
        QualityOption("240P 极速", "6"),
        QualityOption("360P 流畅", "16"),
        QualityOption("480P 清晰", "32"),
        QualityOption("720P 高清", "64"),
        QualityOption("720P 60帧", "74"),
        QualityOption("1080P 高清", "80"),
        QualityOption("1080P 高码率", "112"),
        QualityOption("1080P 60帧", "116"),
        QualityOption("4K 超清", "120"),
        QualityOption("HDR 真彩", "125"),
        QualityOption("杜比视界", "126"),
        QualityOption("8K 超高清", "127"),
    )

    val LIVE_QUALITIES = listOf(
        QualityOption("默认", "0"),
        QualityOption("流畅", "80"),
        QualityOption("高清", "150"),
        QualityOption("超清", "250"),
        QualityOption("蓝光", "400"),
        QualityOption("原画", "10000"),
        QualityOption("4K", "20000"),
        QualityOption("杜比", "30000"),
    )

    val PEGASUS_COVER_RATIOS = listOf(
        QualityOption("默认", "0"),
        QualityOption("16:9", "1.7777778"),
        QualityOption("4:3", "1.3333334"),
    )

    val UI_STYLES = listOf(
        "Miuix (HyperOS)",
        "Material 3 (Expressive)",
    )

    val THEME_MODES = listOf(
        "跟随系统",
        "浅色模式",
        "深色模式",
        "莫奈 · 跟随系统",
        "莫奈 · 浅色",
        "莫奈 · 深色",
    )

    val THEME_KEY_COLORS = listOf(
        "系统壁纸动态取色",
        "哔哩樱花粉",
        "天依蓝",
        "翡翠绿",
        "星云紫",
        "琥珀橙",
    )

    val THEME_COLOR_SPECS = listOf(
        "MD3 2021 (经典)",
        "MD3 2025 (Expressive)",
    )

    val THEME_PALETTE_STYLES = listOf(
        "TonalSpot (默认)",
        "Neutral (柔和中性)",
        "Vibrant (鲜明活力)",
        "Expressive (表现力)",
        "Rainbow (彩虹)",
        "FruitSalad (果缤纷)",
        "Monochrome (单色)",
        "Fidelity (高保真)",
        "Content (内容优先)",
    )

    val QUICK_LINKS = listOf(
        "大会员中心" to "bilibili://user_center/vip",
        "我的收藏" to "bilibili://user_center/favourite",
        "观看历史" to "bilibili://user_center/history",
        "离线缓存" to "bilibili://user_center/download",
        "客户端设置" to "bilibili://user_center/setting",
    )

    val BOTTOM_TAB_OPTIONS = listOf(
        "动态",
        "发布",
        "会员购",
    )

    val HOME_TAB_OPTIONS = listOf(
        "直播",
        "热门",
        "追番",
        "影视",
        "新征程",
        "活动",
    )

    val HOME_TOP_RIGHT_OPTIONS = listOf(
        "游戏中心",
        "离线缓存",
        "消息",
    )

    val MINE_TOP_CARD_OPTIONS = listOf(
        "会员横幅",
        "创作发布横幅",
        "活动与答题横幅",
    )

    val MINE_QUICK_OPTIONS = listOf(
        "离线缓存",
        "历史记录",
        "我的收藏",
        "稍后再看",
    )

    val MINE_CREATOR_OPTIONS = listOf(
        "创作中心",
        "稿件管理",
        "数据中心",
        "有奖活动",
    )

    val MINE_SERVICE_OPTIONS = listOf(
        "在用小程序",
        "我的课程",
        "免流量服务",
        "个性装扮",
        "我的钱包",
        "会员购订单",
        "我的直播",
        "漫画",
        "必火推广",
        "社区中心",
        "哔哩哔哩公益",
        "工房",
        "能量加油站",
    )

    val MINE_MORE_OPTIONS = listOf(
        "联系客服",
        "听视频",
        "未成年人守护",
    )

    val MINE_MINIMAL_PRESET = setOf(
        "会员横幅",
        "创作发布横幅",
        "活动与答题横幅",
        "在用小程序",
        "我的课程",
        "免流量服务",
        "必火推广",
        "社区中心",
        "哔哩哔哩公益",
        "工房",
        "能量加油站",
        "游戏中心",
    )

    val MINE_MENU_STYLES = listOf(
        "默认",
        "全部图标网格",
        "全部纵向列表",
        "更多服务改网格",
        "我的服务改列表",
    )

    val MINE_SECTION_OPTIONS = listOf(
        "会员横幅",
        "创作发布横幅",
        "活动与答题横幅",
        "我的服务",
        "游戏中心",
        "更多服务",
    )

    val SPACE_TAB_OPTIONS = listOf(
        "商品",
        "店铺",
        "充电",
        "装扮",
        "活动",
        "直播",
        "番剧",
        "课程",
    )

    val SEARCH_TYPE_OPTIONS = listOf(
        "广告",
        "直播",
        "游戏",
        "番剧",
        "影视",
        "专栏",
        "商品",
    )

    fun parseCsvSet(raw: String): Set<String> =
        raw.split(',', '，', '\n', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()

    fun parseTokens(raw: String): List<String> =
        raw.split(',', '，', '\n', ';', '；')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
}

/**
 * Snapshot of all module settings for UI state and fast lock-free runtime reads.
 */
data class MiscConfigState(
    // Group 1: Playback, Quality, Danmaku & Subtitle (12)
    val playArcConf: Boolean = false,
    val replaceStoryVideo: Boolean = false,
    val autoGenerateSubtitle: Boolean = false,
    val forbidPlayerLongClickAccelerate: Boolean = false,
    val defaultSpeedPercent: Int = 100,
    val longPressSpeedPercent: Int = 300,
    val halfScreenQuality: String = "0",
    val fullScreenQuality: String = "0",
    val danmakuFilterWeight: Int = 0,
    val disableVipDmColorful: Boolean = false,
    val autoLike: Boolean = false,
    val enableAv: Boolean = false,
    // Group 2: Live Room (4)
    val revertLiveRoomFeed: Boolean = false,
    val forbidSwitchLiveRoom: Boolean = false,
    val disableLiveRoomDoubleClick: Boolean = false,
    val liveQuality: String = "0",
    // Group 3: Comment, Dynamic & Images (5)
    val commentCopy: Boolean = false,
    val commentCopyEnhance: Boolean = false,
    val copyComment: Boolean = false,
    val blockCommentGuide: Boolean = false,
    val saveCommentImage: Boolean = false,
    // Group 4: Share, Links, Home & System Misc (11)
    val teenagersModeDialog: Boolean = false,
    val miniProgram: Boolean = false,
    val purifyShare: Boolean = false,
    val customLink: String = "bilibili://user_center/vip",
    val forceBrowser: Boolean = false,
    val customDownloadThread: Boolean = false,
    val customDownloadThreadCount: Int = 3,
    val fixSpace: Boolean = true,
    val blockUpdate: Boolean = false,
    val disableAutoRefresh: Boolean = false,
    val pegasusCoverRatio: String = "0",
    val fakeNonMultiWindow: Boolean = false,
    // Group 5: Ad Removal & Video Purification
    val purifySplash: Boolean = false,
    val customSplashEnabled: Boolean = false,
    val customSplashFullScreen: Boolean = true,
    val customSplashDurationMs: Int = 1000,
    val customSplashVersion: Int = 0,
    val skipRewardAd: Boolean = false,
    val purifyStoryAd: Boolean = false,
    val purifyGameCenter: Boolean = false,
    val blockVideoRelated: Boolean = false,
    val removeVideoOverlay: Boolean = false,
    val blockUpAd: Boolean = false,
    val blockVideoDetailAd: Boolean = false,
    val blockVideoMentions: Boolean = false,
    // Group 6: Home, Layout, Mine & Space Customization (7)
    val purifyHomeFeed: Boolean = false,
    val homeFilter: Boolean = false,
    val homeFilterKeywords: String = "",
    val homeFilterUps: String = "",
    val homeFilterUids: String = "",
    val homeFilterMinDuration: Int = 0,
    val homeFilterMaxDuration: Int = 0,
    val homeFilterMinPlay: Int = 0,
    val purifyHomeTab: Boolean = false,
    val hiddenHomeTabs: String = "直播,新征程,活动",
    val customizeBottomBar: Boolean = false,
    val hiddenBottomTabs: String = "发布,会员购",
    val customizeMine: Boolean = false,
    val hiddenMineSections: String = "会员横幅,游戏中心,必火推广,能量加油站",
    val mineMenuStyle: Int = 0,
    val purifyMineRedDot: Boolean = false,
    val purifySpace: Boolean = false,
    val hiddenSpaceTabs: String = "商品,店铺,充电",
    // Group 7: Search, Dynamic & Comment Filtering (4)
    val purifySearch: Boolean = false,
    val filterSearch: Boolean = false,
    val filterSearchKeywords: String = "",
    val filterSearchUps: String = "",
    val filterSearchTypes: String = "广告,游戏,商品",
    val filterComment: Boolean = false,
    val filterCommentKeywords: String = "",
    val filterCommentUids: String = "",
    val filterCommentMinLevel: Int = 0,
    val filterCommentBlockGoods: Boolean = true,
    val purifyDynamic: Boolean = false,
    val purifyDynamicKeywords: String = "",
    val purifyDynamicHideUpList: Boolean = false,
    val purifyDynamicHideTopic: Boolean = true,
    // UI & Diagnostics
    val uiStyle: Int = 0,
    val themeMode: Int = 0,
    val themeKeyColor: Int = 0,
    val themeColorSpec: Int = 0,
    val themePaletteStyle: Int = 0,
    val dexCacheGeneration: Int = 0,
    val debugLog: Boolean = false,
) {
    val defaultSpeed: Float get() = defaultSpeedPercent / 100f
    val longPressSpeed: Float get() = longPressSpeedPercent / 100f
    val halfScreenQualityInt: Int get() = halfScreenQuality.toIntOrNull() ?: 0
    val fullScreenQualityInt: Int get() = fullScreenQuality.toIntOrNull() ?: 0
    val liveQualityInt: Int get() = liveQuality.toIntOrNull() ?: 0
    val pegasusCoverRatioFloat: Float get() = pegasusCoverRatio.toFloatOrNull() ?: 0f

    val hiddenHomeTabSet: Set<String> get() = MiscPrefs.parseCsvSet(hiddenHomeTabs)
    val hiddenBottomTabSet: Set<String> get() = MiscPrefs.parseCsvSet(hiddenBottomTabs)
    val hiddenMineSectionSet: Set<String> get() = MiscPrefs.parseCsvSet(hiddenMineSections)
    val hiddenSpaceTabSet: Set<String> get() = MiscPrefs.parseCsvSet(hiddenSpaceTabs)
    val filterSearchTypeSet: Set<String> get() = MiscPrefs.parseCsvSet(filterSearchTypes)

    interface Reader {
        fun getBoolean(key: String, default: Boolean): Boolean
        fun getInt(key: String, default: Int): Int
        fun getString(key: String, default: String): String
    }

    companion object {
        fun from(prefs: SharedPreferences): MiscConfigState = from(
            object : Reader {
                override fun getBoolean(key: String, default: Boolean): Boolean =
                    runCatching { prefs.getBoolean(key, default) }.getOrDefault(default)

                override fun getInt(key: String, default: Int): Int =
                    runCatching { prefs.getInt(key, default) }.getOrDefault(default)

                override fun getString(key: String, default: String): String =
                    runCatching { prefs.getString(key, default) ?: default }.getOrDefault(default)
            },
        )

        fun from(prefs: Reader): MiscConfigState = MiscConfigState(
            playArcConf = prefs.getBoolean(MiscPrefs.KEY_PLAY_ARC_CONF, false),
            replaceStoryVideo = prefs.getBoolean(MiscPrefs.KEY_REPLACE_STORY_VIDEO, false),
            autoGenerateSubtitle = prefs.getBoolean(MiscPrefs.KEY_AUTO_GENERATE_SUBTITLE, false),
            forbidPlayerLongClickAccelerate = prefs.getBoolean(MiscPrefs.KEY_FORBID_PLAYER_LONG_CLICK_ACCELERATE, false),
            defaultSpeedPercent = prefs.getInt(MiscPrefs.KEY_DEFAULT_SPEED, 100).coerceIn(50, 300),
            longPressSpeedPercent = prefs.getInt(MiscPrefs.KEY_LONG_PRESS_SPEED, 300).coerceIn(50, 500),
            halfScreenQuality = prefs.getString(MiscPrefs.KEY_HALF_SCREEN_QUALITY, "0"),
            fullScreenQuality = prefs.getString(MiscPrefs.KEY_FULL_SCREEN_QUALITY, "0"),
            danmakuFilterWeight = prefs.getInt(MiscPrefs.KEY_DANMAKU_FILTER_WEIGHT, 0).coerceIn(0, 10),
            disableVipDmColorful = prefs.getBoolean(MiscPrefs.KEY_DISABLE_VIP_DM_COLORFUL, false),
            autoLike = prefs.getBoolean(MiscPrefs.KEY_AUTO_LIKE, false),
            enableAv = prefs.getBoolean(MiscPrefs.KEY_ENABLE_AV, false),
            revertLiveRoomFeed = prefs.getBoolean(MiscPrefs.KEY_REVERT_LIVE_ROOM_FEED, false),
            forbidSwitchLiveRoom = prefs.getBoolean(MiscPrefs.KEY_FORBID_SWITCH_LIVE_ROOM, false),
            disableLiveRoomDoubleClick = prefs.getBoolean(MiscPrefs.KEY_DISABLE_LIVE_ROOM_DOUBLE_CLICK, false),
            liveQuality = prefs.getString(MiscPrefs.KEY_LIVE_QUALITY, "0"),
            commentCopy = prefs.getBoolean(MiscPrefs.KEY_COMMENT_COPY, false),
            commentCopyEnhance = prefs.getBoolean(MiscPrefs.KEY_COMMENT_COPY_ENHANCE, false),
            copyComment = prefs.getBoolean(MiscPrefs.KEY_COPY_COMMENT, false),
            blockCommentGuide = prefs.getBoolean(MiscPrefs.KEY_BLOCK_COMMENT_GUIDE, false),
            saveCommentImage = prefs.getBoolean(MiscPrefs.KEY_SAVE_COMMENT_IMAGE, false),
            teenagersModeDialog = prefs.getBoolean(MiscPrefs.KEY_TEENAGERS_MODE_DIALOG, false),
            miniProgram = prefs.getBoolean(MiscPrefs.KEY_MINI_PROGRAM, false),
            purifyShare = prefs.getBoolean(MiscPrefs.KEY_PURIFY_SHARE, false),
            customLink = prefs.getString(MiscPrefs.KEY_CUSTOM_LINK, "bilibili://user_center/vip"),
            forceBrowser = prefs.getBoolean(MiscPrefs.KEY_FORCE_BROWSER, false),
            customDownloadThread = prefs.getBoolean(MiscPrefs.KEY_CUSTOM_DOWNLOAD_THREAD, false),
            customDownloadThreadCount = prefs.getInt(MiscPrefs.KEY_CUSTOM_DOWNLOAD_THREAD_COUNT, 3).coerceIn(1, 64),
            fixSpace = prefs.getBoolean(MiscPrefs.KEY_FIX_SPACE, true),
            blockUpdate = prefs.getBoolean(MiscPrefs.KEY_BLOCK_UPDATE, false),
            disableAutoRefresh = prefs.getBoolean(MiscPrefs.KEY_DISABLE_AUTO_REFRESH, false),
            pegasusCoverRatio = prefs.getString(MiscPrefs.KEY_PEGASUS_COVER_RATIO, "0"),
            fakeNonMultiWindow = prefs.getBoolean(MiscPrefs.KEY_FAKE_NON_MULTIWINDOW, false),
            // Group 5
            purifySplash = prefs.getBoolean(MiscPrefs.KEY_PURIFY_SPLASH, false),
            customSplashEnabled = prefs.getBoolean(MiscPrefs.KEY_CUSTOM_SPLASH_ENABLED, false),
            customSplashFullScreen = prefs.getBoolean(MiscPrefs.KEY_CUSTOM_SPLASH_FULL_SCREEN, true),
            customSplashDurationMs = prefs.getInt(MiscPrefs.KEY_CUSTOM_SPLASH_DURATION_MS, 1000).coerceIn(300, 10000),
            customSplashVersion = prefs.getInt(MiscPrefs.KEY_CUSTOM_SPLASH_VERSION, 0),
            skipRewardAd = prefs.getBoolean(MiscPrefs.KEY_SKIP_REWARD_AD, false),
            purifyStoryAd = prefs.getBoolean(MiscPrefs.KEY_PURIFY_STORY_AD, false),
            purifyGameCenter = prefs.getBoolean(MiscPrefs.KEY_PURIFY_GAME_CENTER, false),
            blockVideoRelated = prefs.getBoolean(MiscPrefs.KEY_BLOCK_VIDEO_RELATED, false),
            removeVideoOverlay = prefs.getBoolean(MiscPrefs.KEY_REMOVE_VIDEO_OVERLAY, false),
            blockUpAd = prefs.getBoolean(MiscPrefs.KEY_BLOCK_UP_AD, false),
            blockVideoDetailAd = prefs.getBoolean(MiscPrefs.KEY_BLOCK_VIDEO_DETAIL_AD, false),
            blockVideoMentions = prefs.getBoolean(MiscPrefs.KEY_BLOCK_VIDEO_MENTIONS, false),
            // Group 6
            purifyHomeFeed = prefs.getBoolean(MiscPrefs.KEY_PURIFY_HOME_FEED, false),
            homeFilter = prefs.getBoolean(MiscPrefs.KEY_HOME_FILTER, false),
            homeFilterKeywords = prefs.getString(MiscPrefs.KEY_HOME_FILTER_KEYWORDS, ""),
            homeFilterUps = prefs.getString(MiscPrefs.KEY_HOME_FILTER_UPS, ""),
            homeFilterUids = prefs.getString(MiscPrefs.KEY_HOME_FILTER_UIDS, ""),
            homeFilterMinDuration = prefs.getInt(MiscPrefs.KEY_HOME_FILTER_MIN_DURATION, 0).coerceAtLeast(0),
            homeFilterMaxDuration = prefs.getInt(MiscPrefs.KEY_HOME_FILTER_MAX_DURATION, 0).coerceAtLeast(0),
            homeFilterMinPlay = prefs.getInt(MiscPrefs.KEY_HOME_FILTER_MIN_PLAY, 0).coerceAtLeast(0),
            purifyHomeTab = prefs.getBoolean(MiscPrefs.KEY_PURIFY_HOME_TAB, false),
            hiddenHomeTabs = prefs.getString(MiscPrefs.KEY_HIDDEN_HOME_TABS, "直播,新征程,活动"),
            customizeBottomBar = prefs.getBoolean(MiscPrefs.KEY_CUSTOMIZE_BOTTOM_BAR, false),
            hiddenBottomTabs = prefs.getString(MiscPrefs.KEY_HIDDEN_BOTTOM_TABS, "发布,会员购"),
            customizeMine = prefs.getBoolean(MiscPrefs.KEY_CUSTOMIZE_MINE, false),
            hiddenMineSections = prefs.getString(MiscPrefs.KEY_HIDDEN_MINE_SECTIONS, "会员横幅,游戏中心,必火推广,能量加油站"),
            mineMenuStyle = prefs.getInt(MiscPrefs.KEY_MINE_MENU_STYLE, 0).coerceIn(0, 4),
            purifyMineRedDot = prefs.getBoolean(MiscPrefs.KEY_PURIFY_MINE_RED_DOT, false),
            purifySpace = prefs.getBoolean(MiscPrefs.KEY_PURIFY_SPACE, false),
            hiddenSpaceTabs = prefs.getString(MiscPrefs.KEY_HIDDEN_SPACE_TABS, "商品,店铺,充电"),
            // Group 7
            purifySearch = prefs.getBoolean(MiscPrefs.KEY_PURIFY_SEARCH, false),
            filterSearch = prefs.getBoolean(MiscPrefs.KEY_FILTER_SEARCH, false),
            filterSearchKeywords = prefs.getString(MiscPrefs.KEY_FILTER_SEARCH_KEYWORDS, ""),
            filterSearchUps = prefs.getString(MiscPrefs.KEY_FILTER_SEARCH_UPS, ""),
            filterSearchTypes = prefs.getString(MiscPrefs.KEY_FILTER_SEARCH_TYPES, "广告,游戏,商品"),
            filterComment = prefs.getBoolean(MiscPrefs.KEY_FILTER_COMMENT, false),
            filterCommentKeywords = prefs.getString(MiscPrefs.KEY_FILTER_COMMENT_KEYWORDS, ""),
            filterCommentUids = prefs.getString(MiscPrefs.KEY_FILTER_COMMENT_UIDS, ""),
            filterCommentMinLevel = prefs.getInt(MiscPrefs.KEY_FILTER_COMMENT_MIN_LEVEL, 0).coerceIn(0, 6),
            filterCommentBlockGoods = prefs.getBoolean(MiscPrefs.KEY_FILTER_COMMENT_BLOCK_GOODS, true),
            purifyDynamic = prefs.getBoolean(MiscPrefs.KEY_PURIFY_DYNAMIC, false),
            purifyDynamicKeywords = prefs.getString(MiscPrefs.KEY_PURIFY_DYNAMIC_KEYWORDS, ""),
            purifyDynamicHideUpList = prefs.getBoolean(MiscPrefs.KEY_PURIFY_DYNAMIC_HIDE_UP_LIST, false),
            purifyDynamicHideTopic = prefs.getBoolean(MiscPrefs.KEY_PURIFY_DYNAMIC_HIDE_TOPIC, true),
            // UI & Diagnostics
            uiStyle = prefs.getInt(MiscPrefs.KEY_UI_STYLE, 0).coerceIn(0, 1),
            themeMode = prefs.getInt(MiscPrefs.KEY_THEME_MODE, 0).coerceIn(0, 5),
            themeKeyColor = prefs.getInt(MiscPrefs.KEY_THEME_KEY_COLOR, 0).coerceIn(0, 5),
            themeColorSpec = prefs.getInt(MiscPrefs.KEY_THEME_COLOR_SPEC, 0).coerceIn(0, 1),
            themePaletteStyle = prefs.getInt(MiscPrefs.KEY_THEME_PALETTE_STYLE, 0).coerceIn(0, 8),
            dexCacheGeneration = prefs.getInt(MiscPrefs.KEY_DEX_CACHE_GENERATION, 0),
            debugLog = prefs.getBoolean(MiscPrefs.KEY_DEBUG_LOG, false),
        )
    }
}

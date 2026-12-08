package io.github.bilimisc.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.bilimisc.App
import io.github.bilimisc.BuildConfig
import io.github.bilimisc.config.CatalogProvider
import io.github.bilimisc.config.MiscConfigState
import io.github.bilimisc.config.MiscPrefs
import io.github.bilimisc.ui.adaptive.AdaptiveScaffold
import io.github.bilimisc.ui.adaptive.AdaptiveTheme
import io.github.bilimisc.ui.adaptive.ArrowPreference
import io.github.bilimisc.ui.adaptive.ButtonDefaults
import io.github.bilimisc.ui.adaptive.Card
import io.github.bilimisc.ui.adaptive.CardDefaults
import io.github.bilimisc.ui.adaptive.LocalUiStyle
import io.github.bilimisc.ui.adaptive.TextButton
import io.github.bilimisc.ui.adaptive.TextField
import io.github.bilimisc.ui.adaptive.UiStyle
import io.github.bilimisc.ui.adaptive.WindowDialog
import io.github.bilimisc.ui.adaptive.appBackgroundColor
import io.github.bilimisc.ui.adaptive.appOnSurfaceColor
import io.github.bilimisc.ui.adaptive.appOnSurfaceVariantColor
import io.github.bilimisc.ui.adaptive.appPrimaryColor
import io.github.bilimisc.ui.adaptive.appSurfaceContainerColor
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.ArrowRight
import top.yukonga.miuix.kmp.icon.extended.Blocklist
import top.yukonga.miuix.kmp.icon.extended.Filter
import top.yukonga.miuix.kmp.icon.extended.GridView
import top.yukonga.miuix.kmp.icon.extended.Info
import top.yukonga.miuix.kmp.icon.extended.Layers
import top.yukonga.miuix.kmp.icon.extended.Link
import top.yukonga.miuix.kmp.icon.extended.Ok
import top.yukonga.miuix.kmp.icon.extended.Play
import top.yukonga.miuix.kmp.icon.extended.ScreenMirroring
import top.yukonga.miuix.kmp.icon.extended.Search
import top.yukonga.miuix.kmp.icon.extended.Theme
import top.yukonga.miuix.kmp.icon.extended.Tune
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class AppRoute {
    HOME,
    PURIFY_AD,
    HOME_LAYOUT,
    FILTER_HOME,
    CUSTOMIZE_HOME_TAB,
    CUSTOMIZE_BOTTOM_BAR,
    CUSTOMIZE_MINE,
    CUSTOMIZE_SPACE,
    SEARCH_DYN_COMMENT,
    FILTER_SEARCH,
    FILTER_DYNAMIC,
    FILTER_COMMENT,
    PLAYBACK,
    QUALITY_DANMAKU,
    LIVE,
    SHARE_SYSTEM,
    MODULE_STATUS,
    APPEARANCE,
    SEARCH,
}

internal val LocalFeatureHealth = staticCompositionLocalOf {
    CatalogProvider.Companion.FeatureHealthReport()
}

@Composable
fun BiliMiscApp(store: MiscPrefsStore) {
    val context = LocalContext.current
    val service by App.xposedService.collectAsState()
    val state by store.config.collectAsState()
    val frameworkStatus by store.status.collectAsState()
    var featureHealth by remember { mutableStateOf(CatalogProvider.loadFeatureHealth(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                featureHealth = CatalogProvider.loadFeatureHealth(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(service, store.inHostMode) {
        store.refreshFromService(if (store.inHostMode) null else service)
        featureHealth = CatalogProvider.loadFeatureHealth(context)
    }

    AdaptiveTheme(state = state) {
        CompositionLocalProvider(LocalFeatureHealth provides featureHealth) {
            BiliMiscNavigationHost(
                store = store,
                state = state,
                status = frameworkStatus,
            )
        }
    }
}

@Composable
private fun BiliMiscNavigationHost(
    store: MiscPrefsStore,
    state: MiscConfigState,
    status: FrameworkStatus,
) {
    val context = LocalContext.current
    var currentRoute by rememberSaveable { mutableStateOf(AppRoute.HOME) }
    var searchReturnRoute by rememberSaveable { mutableStateOf<AppRoute?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showCustomLinkDialog by rememberSaveable { mutableStateOf(false) }
    var customLinkInput by rememberSaveable(state.customLink) { mutableStateOf(state.customLink) }
    var showResetDialog by rememberSaveable { mutableStateOf(false) }
    var showAboutDialog by rememberSaveable { mutableStateOf(false) }

    val showToast: (String) -> Unit = { msg ->
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }
    val openExternalUrl: (String) -> Unit = { url ->
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            showToast("未找到可用浏览器")
        }
    }
    val openCustomLink: () -> Unit = {
        customLinkInput = state.customLink
        showCustomLinkDialog = true
    }

    val parentRouteOf: (AppRoute) -> AppRoute = { route ->
        when (route) {
            AppRoute.FILTER_HOME,
            AppRoute.CUSTOMIZE_HOME_TAB,
            AppRoute.CUSTOMIZE_BOTTOM_BAR,
            AppRoute.CUSTOMIZE_MINE,
            AppRoute.CUSTOMIZE_SPACE,
            -> AppRoute.HOME_LAYOUT
            AppRoute.FILTER_SEARCH,
            AppRoute.FILTER_DYNAMIC,
            AppRoute.FILTER_COMMENT,
            -> AppRoute.SEARCH_DYN_COMMENT
            else -> AppRoute.HOME
        }
    }

    val routeDepthOf: (AppRoute) -> Int = { route ->
        when (route) {
            AppRoute.HOME -> 0
            AppRoute.FILTER_HOME,
            AppRoute.CUSTOMIZE_HOME_TAB,
            AppRoute.CUSTOMIZE_BOTTOM_BAR,
            AppRoute.CUSTOMIZE_MINE,
            AppRoute.CUSTOMIZE_SPACE,
            AppRoute.FILTER_SEARCH,
            AppRoute.FILTER_DYNAMIC,
            AppRoute.FILTER_COMMENT,
            -> 2
            else -> 1
        }
    }

    val goBack: () -> Unit = {
        val backOverride = searchReturnRoute
        if (backOverride != null && currentRoute != AppRoute.HOME && currentRoute != AppRoute.SEARCH) {
            searchReturnRoute = null
            currentRoute = backOverride
        } else {
            if (currentRoute == AppRoute.SEARCH) searchQuery = ""
            searchReturnRoute = null
            currentRoute = parentRouteOf(currentRoute)
        }
    }

    val navigateTo: (AppRoute) -> Unit = { target ->
        if (currentRoute == AppRoute.HOME) {
            if (target == AppRoute.SEARCH) searchQuery = ""
            searchReturnRoute = null
        } else if (currentRoute == AppRoute.SEARCH) {
            searchReturnRoute = AppRoute.SEARCH
        } else {
            searchReturnRoute = null
        }
        currentRoute = target
    }

    BackHandler(enabled = currentRoute != AppRoute.HOME) {
        goBack()
    }

    AnimatedContent(
        targetState = currentRoute,
        modifier = Modifier
            .fillMaxSize()
            .background(appBackgroundColor()),
        transitionSpec = {
            val targetDepth = routeDepthOf(targetState)
            val initialDepth = routeDepthOf(initialState)
            val fromSearchToTarget = initialState == AppRoute.SEARCH && targetState != AppRoute.HOME
            val backToSearch = targetState == AppRoute.SEARCH && initialState != AppRoute.HOME
            val forward = when {
                fromSearchToTarget -> true
                backToSearch -> false
                else -> targetDepth >= initialDepth && targetState != AppRoute.HOME
            }
            if (forward) {
                ContentTransform(
                    targetContentEnter = slideInHorizontally(
                        animationSpec = tween(260, easing = FastOutSlowInEasing),
                    ) { it },
                    initialContentExit = slideOutHorizontally(
                        animationSpec = tween(260, easing = FastOutSlowInEasing),
                    ) { -it / 4 },
                    targetContentZIndex = if (fromSearchToTarget) 3f else targetDepth.toFloat(),
                )
            } else {
                ContentTransform(
                    targetContentEnter = slideInHorizontally(
                        animationSpec = tween(260, easing = FastOutSlowInEasing),
                    ) { -it / 4 },
                    initialContentExit = slideOutHorizontally(
                        animationSpec = tween(260, easing = FastOutSlowInEasing),
                    ) { it },
                    targetContentZIndex = if (backToSearch) 0.5f else targetDepth.toFloat(),
                )
            }
        },
        label = "BiliMiscNav",
    ) { route ->
        when (route) {
            AppRoute.HOME -> HomePage(
                state = state,
                status = status,
                onNavigate = navigateTo,
                onOpenCustomLink = openCustomLink,
                onLaunchBilibili = { store.launchBilibiliApp(showToast) },
            )
            AppRoute.PURIFY_AD -> PurifyAdSubPage(
                store = store,
                state = state,
                onBack = goBack,
                onShowMessage = showToast,
            )
            AppRoute.HOME_LAYOUT -> HomeLayoutSubPage(
                store = store,
                state = state,
                onBack = goBack,
                onNavigate = navigateTo,
            )
            AppRoute.FILTER_HOME -> HomeFilterSubPage(
                store = store,
                state = state,
                onBack = goBack,
            )
            AppRoute.CUSTOMIZE_HOME_TAB -> CustomizeHomeTabSubPage(
                store = store,
                state = state,
                onBack = goBack,
            )
            AppRoute.CUSTOMIZE_BOTTOM_BAR -> CustomizeBottomBarSubPage(
                store = store,
                state = state,
                onBack = goBack,
            )
            AppRoute.CUSTOMIZE_MINE -> CustomizeMineSubPage(
                store = store,
                state = state,
                onBack = goBack,
            )
            AppRoute.CUSTOMIZE_SPACE -> CustomizeSpaceSubPage(
                store = store,
                state = state,
                onBack = goBack,
            )
            AppRoute.SEARCH_DYN_COMMENT -> SearchDynCommentSubPage(
                store = store,
                state = state,
                onBack = goBack,
                onNavigate = navigateTo,
            )
            AppRoute.FILTER_SEARCH -> SearchFilterSubPage(
                store = store,
                state = state,
                onBack = goBack,
            )
            AppRoute.FILTER_DYNAMIC -> DynamicPurifySubPage(
                store = store,
                state = state,
                onBack = goBack,
            )
            AppRoute.FILTER_COMMENT -> CommentFilterSubPage(
                store = store,
                state = state,
                onBack = goBack,
            )
            AppRoute.PLAYBACK -> PlaybackSubPage(
                store = store,
                state = state,
                onBack = goBack,
            )
            AppRoute.QUALITY_DANMAKU -> QualityDanmakuSubPage(
                store = store,
                state = state,
                onBack = goBack,
            )
            AppRoute.LIVE -> LiveSubPage(
                store = store,
                state = state,
                onBack = goBack,
            )
            AppRoute.SHARE_SYSTEM -> ShareSystemSubPage(
                store = store,
                state = state,
                onBack = goBack,
                onOpenCustomLink = openCustomLink,
            )
            AppRoute.MODULE_STATUS -> ModuleStatusSubPage(
                store = store,
                state = state,
                status = status,
                onBack = goBack,
                onToast = showToast,
            )
            AppRoute.APPEARANCE -> AppearanceSubPage(
                store = store,
                state = state,
                onBack = goBack,
                onRequestReset = { showResetDialog = true },
                onOpenAbout = { showAboutDialog = true },
                onOpenUrl = openExternalUrl,
                onToast = showToast,
            )
            AppRoute.SEARCH -> SearchSubPage(
                state = state,
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                onBack = goBack,
                onNavigate = navigateTo,
                onOpenCustomLink = openCustomLink,
            )
        }
    }

    // Dialog 1: Custom bilibili:// link launcher
    WindowDialog(
        show = showCustomLinkDialog,
        title = "自定义链接",
        summary = "输入 bilibili:// 链接直接跳转",
        onDismissRequest = { showCustomLinkDialog = false },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            TextField(
                value = customLinkInput,
                onValueChange = { customLinkInput = it },
                modifier = Modifier.fillMaxWidth(),
                label = "bilibili://user_center/vip",
                useLabelAsPlaceholder = true,
                singleLine = true,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MiscPrefs.QUICK_LINKS.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowItems.forEach { (label, uri) ->
                            TextButton(
                                text = label,
                                onClick = { customLinkInput = uri },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(
                    text = "取消",
                    onClick = { showCustomLinkDialog = false },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "打开",
                    onClick = {
                        showCustomLinkDialog = false
                        store.openCustomBilibiliLink(customLinkInput, showToast)
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }

    // Dialog 2: Reset confirmation
    WindowDialog(
        show = showResetDialog,
        title = "恢复默认设置",
        summary = "将重置全部杂项配置为初始状态",
        onDismissRequest = { showResetDialog = false },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TextButton(
                text = "取消",
                onClick = { showResetDialog = false },
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = "重置",
                onClick = {
                    store.resetAllSettings()
                    showResetDialog = false
                    showToast("已恢复默认设置")
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }

    // Dialog 3: About
    WindowDialog(
        show = showAboutDialog,
        title = "哔哩工坊",
        summary = "BiliCraft v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
        onDismissRequest = { showAboutDialog = false },
    ) {
        val biliRoamingUrl = "https://github.com/yujincheng08/BiliRoaming"
        Column(modifier = Modifier.fillMaxWidth()) {
            AboutInfoRow(label = "接口", value = "HookBridge (LSPosed / Zygisk)")
            AboutInfoRow(
                label = "界面",
                value = if (LocalUiStyle.current == UiStyle.MATERIAL) "Material 3 (Expressive)" else "Miuix 0.9.4",
            )
            AboutInfoRow(label = "解析", value = "DexKit 2.3.1")
            Spacer(modifier = Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .clickable { openExternalUrl(biliRoamingUrl) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "开源鸣谢 · BiliRoaming",
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "GitHub ›",
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = biliRoamingUrl,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            TextButton(
                text = "确定",
                onClick = { showAboutDialog = false },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}

@Composable
private fun AboutInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Text(
            text = value,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun HomePage(
    state: MiscConfigState,
    status: FrameworkStatus,
    onNavigate: (AppRoute) -> Unit,
    onOpenCustomLink: () -> Unit,
    onLaunchBilibili: () -> Unit,
) {
    val purifyAdCount = countEnabled(
        state.purifySplash,
        state.customSplashEnabled,
        state.skipRewardAd,
        state.purifyStoryAd,
        state.purifyHomeFeed,
        state.purifyGameCenter,
        state.blockVideoDetailAd,
        state.blockUpAd,
        state.blockVideoMentions,
        state.removeVideoOverlay,
        state.blockVideoRelated,
    )
    val homeLayoutCount = countEnabled(
        state.homeFilter,
        state.purifyHomeTab,
        state.customizeBottomBar,
        state.customizeMine,
        state.mineMenuStyle != 0,
        state.purifyMineRedDot,
        state.purifySpace,
    )
    val searchDynCommentCount = countEnabled(
        state.purifySearch,
        state.filterSearch,
        state.purifyDynamic,
        state.filterComment,
        state.copyComment,
        state.blockCommentGuide,
        state.saveCommentImage,
    )
    val playbackCount = countEnabled(
        state.playArcConf,
        state.replaceStoryVideo,
        state.forbidPlayerLongClickAccelerate,
        state.defaultSpeedPercent != 100,
        !state.forbidPlayerLongClickAccelerate && state.longPressSpeedPercent != 300,
        state.autoLike,
        state.enableAv,
    )
    val qualityCount = countEnabled(
        state.halfScreenQualityInt != 0,
        state.fullScreenQualityInt != 0,
        state.danmakuFilterWeight > 0,
        state.disableVipDmColorful,
        state.autoGenerateSubtitle,
    )
    val liveCount = countEnabled(
        state.revertLiveRoomFeed,
        state.forbidSwitchLiveRoom,
        state.disableLiveRoomDoubleClick,
        state.liveQualityInt != 0,
    )
    val shareSystemCount = countEnabled(
        state.teenagersModeDialog,
        state.miniProgram,
        state.purifyShare,
        state.forceBrowser,
        state.customDownloadThread,
        state.fixSpace,
        state.blockUpdate,
        state.disableAutoRefresh,
        state.pegasusCoverRatioFloat != 0f,
        state.fakeNonMultiWindow,
    )
    val totalActive = purifyAdCount + homeLayoutCount + searchDynCommentCount +
        playbackCount + qualityCount + liveCount + shareSystemCount

    AdaptiveScaffold(
        title = "哔哩工坊",
        actions = {
            IconButton(
                onClick = { onNavigate(AppRoute.SEARCH) },
                modifier = Modifier.padding(end = 12.dp),
            ) {
                Icon(
                    imageVector = MiuixIcons.Regular.Search,
                    contentDescription = "搜索",
                    tint = appOnSurfaceColor(),
                )
            }
        },
    ) { innerPadding, nestedMod ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(nestedMod),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Clean HyperOS Status Hero Card
            item(key = "status_hero") {
                SleekModuleStatusCard(
                    status = status,
                    totalActiveCount = totalActive,
                    onClick = { onNavigate(AppRoute.MODULE_STATUS) },
                )
            }

            if (!status.inHostMode) {
                item(key = "host_settings_hint") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "在哔哩哔哩内管理配置",
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "进入「我的 → 哔哩工坊设置」修改即可实时生效，同时兼容 LSPosed 与 Zygisk",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            TextButton(
                                text = "打开B站",
                                onClick = onLaunchBilibili,
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                        }
                    }
                }
            }

            // 2. Single-line HyperOS Category Menu
            item(key = "feature_categories") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    CategoryEntryRow(
                        icon = MiuixIcons.Medium.Blocklist,
                        topColor = Color(0xFFFF6B6B),
                        bottomColor = Color(0xFFE11D48),
                        title = "净化与去广告",
                        activeCount = purifyAdCount,
                        onClick = { onNavigate(AppRoute.PURIFY_AD) },
                    )
                    CategoryEntryRow(
                        icon = MiuixIcons.Medium.GridView,
                        topColor = Color(0xFF2DD4BF),
                        bottomColor = Color(0xFF0D9488),
                        title = "首页与布局",
                        activeCount = homeLayoutCount,
                        onClick = { onNavigate(AppRoute.HOME_LAYOUT) },
                    )
                    CategoryEntryRow(
                        icon = MiuixIcons.Medium.Filter,
                        topColor = Color(0xFF34D399),
                        bottomColor = Color(0xFF0E9F6E),
                        title = "搜索、动态与评论",
                        activeCount = searchDynCommentCount,
                        onClick = { onNavigate(AppRoute.SEARCH_DYN_COMMENT) },
                    )
                    CategoryEntryRow(
                        icon = MiuixIcons.Medium.Play,
                        topColor = Color(0xFFFF7AA2),
                        bottomColor = Color(0xFFEF4779),
                        title = "播放与倍速",
                        activeCount = playbackCount,
                        onClick = { onNavigate(AppRoute.PLAYBACK) },
                    )
                    CategoryEntryRow(
                        icon = MiuixIcons.Medium.Tune,
                        topColor = Color(0xFF56A0FF),
                        bottomColor = Color(0xFF2873F5),
                        title = "画质与弹幕",
                        activeCount = qualityCount,
                        onClick = { onNavigate(AppRoute.QUALITY_DANMAKU) },
                    )
                    CategoryEntryRow(
                        icon = MiuixIcons.Medium.ScreenMirroring,
                        topColor = Color(0xFFA77BFF),
                        bottomColor = Color(0xFF7B4DF0),
                        title = "直播间",
                        activeCount = liveCount,
                        onClick = { onNavigate(AppRoute.LIVE) },
                    )
                    CategoryEntryRow(
                        icon = MiuixIcons.Medium.Layers,
                        topColor = Color(0xFFFFB547),
                        bottomColor = Color(0xFFF08A14),
                        title = "分享与系统",
                        activeCount = shareSystemCount,
                        onClick = { onNavigate(AppRoute.SHARE_SYSTEM) },
                    )
                }
            }

            // 3. Tools & Appearance
            item(key = "tools_and_settings") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    ArrowPreference(
                        title = "自定义链接",
                        startAction = {
                            HyperIconBadge(
                                icon = MiuixIcons.Medium.Link,
                                topColor = Color(0xFF38BDF8),
                                bottomColor = Color(0xFF0284C7),
                            )
                        },
                        onClick = onOpenCustomLink,
                    )
                    ArrowPreference(
                        title = "外观与关于",
                        startAction = {
                            HyperIconBadge(
                                icon = MiuixIcons.Medium.Theme,
                                topColor = Color(0xFF818CF8),
                                bottomColor = Color(0xFF5B5CE6),
                            )
                        },
                        endActions = {
                            Text(
                                text = "v${BuildConfig.VERSION_NAME}",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                            )
                        },
                        onClick = { onNavigate(AppRoute.APPEARANCE) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SleekModuleStatusCard(
    status: FrameworkStatus,
    totalActiveCount: Int,
    onClick: () -> Unit,
) {
    val isDark = appBackgroundColor().luminance() < 0.5f
    val hasBiliInScope = status.scope.any { it in MiscPrefs.TARGET_PACKAGES }
    val health = LocalFeatureHealth.current
    val primaryColor = appPrimaryColor()
    val surfaceContainerColor = appSurfaceContainerColor()
    val fwTitle = buildString {
        append(status.frameworkName)
        if (status.frameworkVersion.isNotEmpty()) {
            append(' ')
            append(status.frameworkVersion)
        }
    }.trim()
    val readySubtitle = when {
        health.totalChecked > 0 ->
            "$fwTitle · 适配 ${"%.1f".format(health.fullCoveragePercent)}%"
        status.apiVersion > 0 ->
            "$fwTitle · API ${status.apiVersion}"
        else ->
            "$fwTitle · 宿主内管理"
    }

    val style = when {
        status.active && (status.inHostMode || hasBiliInScope) -> StatusStyle(
            iconTop = Color(0xFF34D399),
            iconBottom = Color(0xFF059669),
            cardBg = if (isDark) Color(0xFF142720) else Color(0xFFEAF8F1),
            chipBg = if (isDark) Color(0xFF1B3B2E) else Color(0xFFD1F2E3),
            chipTextColor = if (isDark) Color(0xFF6EE7B7) else Color(0xFF047857),
            title = if (status.inHostMode) "宿主模式已就绪" else "模块已就绪",
            subtitle = readySubtitle,
            chip = if (totalActiveCount > 0) "已开 $totalActiveCount 项" else null,
        )
        status.active -> StatusStyle(
            iconTop = Color(0xFF56A0FF),
            iconBottom = Color(0xFF2873F5),
            cardBg = primaryColor.copy(alpha = if (isDark) 0.16f else 0.09f),
            chipBg = primaryColor.copy(alpha = if (isDark) 0.24f else 0.14f),
            chipTextColor = primaryColor,
            title = "模块已激活",
            subtitle = "$fwTitle · API ${status.apiVersion}",
            chip = "未设作用域",
        )
        else -> StatusStyle(
            iconTop = Color(0xFFFBBF24),
            iconBottom = Color(0xFFD97706),
            cardBg = surfaceContainerColor,
            chipBg = if (isDark) Color(0xFF3D2A0C) else Color(0xFFFEF3C7),
            chipTextColor = if (isDark) Color(0xFFFCD34D) else Color(0xFFB45309),
            title = "独立界面模式",
            subtitle = "LSPosed / Zygisk 激活后请在B站「我的」进入设置",
            chip = null,
        )
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        colors = CardDefaults.defaultColors(color = style.cardBg),
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Brush.verticalGradient(listOf(style.iconTop, style.iconBottom))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (status.active) MiuixIcons.Medium.Ok else MiuixIcons.Medium.Info,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = style.title,
                    style = MiuixTheme.textStyles.headline2,
                    fontWeight = FontWeight.SemiBold,
                    color = appOnSurfaceColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = style.subtitle,
                    style = MiuixTheme.textStyles.footnote1,
                    color = appOnSurfaceVariantColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (style.chip != null) {
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(style.chipBg)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = style.chip,
                        style = MiuixTheme.textStyles.footnote2,
                        fontWeight = FontWeight.Medium,
                        color = style.chipTextColor,
                        maxLines = 1,
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = MiuixIcons.Basic.ArrowRight,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

private data class StatusStyle(
    val iconTop: Color,
    val iconBottom: Color,
    val cardBg: Color,
    val chipBg: Color,
    val chipTextColor: Color,
    val title: String,
    val subtitle: String,
    val chip: String?,
)

@Composable
private fun CategoryEntryRow(
    icon: ImageVector,
    topColor: Color,
    bottomColor: Color,
    title: String,
    activeCount: Int,
    onClick: () -> Unit,
) {
    ArrowPreference(
        title = title,
        startAction = {
            HyperIconBadge(
                icon = icon,
                topColor = topColor,
                bottomColor = bottomColor,
            )
        },
        endActions = {
            if (activeCount > 0) {
                Text(
                    text = "$activeCount 项",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                )
            }
        },
        onClick = onClick,
    )
}

@Composable
internal fun HyperIconBadge(
    icon: ImageVector,
    topColor: Color,
    bottomColor: Color,
) {
    Box(
        modifier = Modifier
            .padding(end = 14.dp)
            .size(32.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(Brush.verticalGradient(listOf(topColor, bottomColor))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(18.dp),
        )
    }
}

private fun countEnabled(vararg flags: Boolean): Int = flags.count { it }

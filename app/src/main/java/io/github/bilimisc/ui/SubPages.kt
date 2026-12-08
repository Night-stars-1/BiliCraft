package io.github.bilimisc.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.pm.PackageInfoCompat
import io.github.bilimisc.App
import io.github.bilimisc.BuildConfig
import io.github.bilimisc.config.CatalogProvider
import io.github.bilimisc.config.CustomSplashStorage
import io.github.bilimisc.config.MiscConfigState
import io.github.bilimisc.config.MiscPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.bilimisc.ui.adaptive.AdaptiveScaffold
import io.github.bilimisc.ui.adaptive.ArrowPreference
import io.github.bilimisc.ui.adaptive.BasicComponent
import io.github.bilimisc.ui.adaptive.ButtonDefaults
import io.github.bilimisc.ui.adaptive.Card
import io.github.bilimisc.ui.adaptive.LocalUiStyle
import io.github.bilimisc.ui.adaptive.MaterialSingleChoiceDialog
import io.github.bilimisc.ui.adaptive.Slider
import io.github.bilimisc.ui.adaptive.SliderPreference
import io.github.bilimisc.ui.adaptive.SmallTitle
import io.github.bilimisc.ui.adaptive.Switch
import io.github.bilimisc.ui.adaptive.SwitchPreference
import io.github.bilimisc.ui.adaptive.TextButton
import io.github.bilimisc.ui.adaptive.TextField
import io.github.bilimisc.ui.adaptive.UiStyle
import io.github.bilimisc.ui.adaptive.WindowDialog
import io.github.bilimisc.ui.adaptive.WindowDropdownPreference
import io.github.bilimisc.ui.adaptive.appBackgroundColor
import io.github.bilimisc.ui.adaptive.appOnSurfaceColor
import io.github.bilimisc.ui.adaptive.appOnSurfaceVariantColor
import io.github.bilimisc.ui.adaptive.appSurfaceContainerHighColor
import io.github.bilimisc.update.AppUpdate
import io.github.bilimisc.update.AppUpdateChecker
import io.github.bilimisc.xposed.util.HookEnv
import java.io.IOException
import top.yukonga.miuix.kmp.basic.DropdownArrowEndAction
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.ArrowRight
import top.yukonga.miuix.kmp.icon.basic.SearchCleanup
import top.yukonga.miuix.kmp.icon.extended.Help
import top.yukonga.miuix.kmp.icon.extended.Search
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowListPopup
import kotlin.math.roundToInt

@Composable
internal fun SubPageScaffold(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues, Modifier) -> Unit,
) {
    AdaptiveScaffold(
        title = title,
        onBack = onBack,
        actions = actions,
        content = content,
    )
}

/* ---------- 0. Purification, Ad Removal & Layout Sub-pages (19 new items) ---------- */

@Composable
internal fun MutedEndText(text: String) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = appOnSurfaceVariantColor(),
    )
}

@Composable
private fun compatAccentColor(
    issue: CatalogProvider.Companion.FeatureCompatIssue,
): Color {
    val isDark = appBackgroundColor().luminance() < 0.5f
    val isUnmatched = issue.level >= 2
    return when {
        isUnmatched && isDark -> Color(0xFFFCA5A5)
        isUnmatched -> Color(0xFFDC2626)
        isDark -> Color(0xFFFCD34D)
        else -> Color(0xFFD97706)
    }
}

@Composable
internal fun CompatBadgePill(
    issue: CatalogProvider.Companion.FeatureCompatIssue,
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val fg = compatAccentColor(issue)
    val bg = fg.copy(alpha = if (isDark) 0.18f else 0.12f)
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(
            text = if (issue.level >= 2) "未匹配" else "部分匹配",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
        )
    }
}

@Composable
private fun CompatTitleAndSummary(
    title: String,
    summary: String?,
    issue: CatalogProvider.Companion.FeatureCompatIssue,
    hostVersion: String,
    enabled: Boolean = true,
) {
    var showDialog by remember { mutableStateOf(false) }
    val tint = compatAccentColor(issue)
    val titleColor = if (enabled) {
        MiuixTheme.colorScheme.onSurface
    } else {
        MiuixTheme.colorScheme.disabledOnSecondaryVariant
    }
    val summaryColor = if (enabled) {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    } else {
        MiuixTheme.colorScheme.disabledOnSecondaryVariant
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = title,
            style = MiuixTheme.textStyles.headline1,
            fontWeight = FontWeight.Medium,
            color = titleColor,
        )
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .clickable { showDialog = true }
                .padding(4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = MiuixIcons.Regular.Help,
                contentDescription = if (issue.level >= 2) "当前版本未匹配" else "当前版本部分匹配",
                tint = tint,
                modifier = Modifier.size(16.dp),
            )
        }
    }
    if (!summary.isNullOrEmpty()) {
        Text(
            text = summary,
            style = MiuixTheme.textStyles.body2,
            color = summaryColor,
        )
    }

    WindowDialog(
        title = title,
        show = showDialog,
        onDismissRequest = { showDialog = false },
    ) {
        val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
        val okColor = if (isDark) Color(0xFF34D399) else Color(0xFF059669)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CompatBadgePill(issue)
                if (hostVersion.isNotEmpty()) {
                    Text(
                        text = "B站 $hostVersion",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            Text(
                text = issue.reason,
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
            )
            val effectText = issue.effect.ifEmpty {
                if (issue.level >= 2) {
                    "该功能在此客户端版本暂无法生效，开启后不会产生效果。"
                } else {
                    "该功能在此客户端版本仅部分生效。"
                }
            }
            Text(
                text = effectText,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            if (issue.activeHooks.isNotEmpty() || issue.missingTargets.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (issue.activeHooks.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "已生效",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = okColor,
                            )
                            Text(
                                text = issue.activeHooks,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    if (issue.missingTargets.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "未匹配方法 / 类",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = tint,
                            )
                            Text(
                                text = issue.missingTargets,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
            TextButton(
                text = "知道了",
                onClick = { showDialog = false },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}

@Composable
internal fun CompatSwitchPreference(
    title: String,
    featureKey: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    summary: String? = null,
) {
    val health = LocalFeatureHealth.current
    val issue = health.issueOf(featureKey)
    if (issue == null) {
        SwitchPreference(
            title = title,
            summary = summary,
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    } else {
        BasicComponent(
            endActions = {
                Switch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                )
            },
            onClick = { onCheckedChange(!checked) },
        ) {
            CompatTitleAndSummary(
                title = title,
                summary = summary,
                issue = issue,
                hostVersion = health.hostVersion,
            )
        }
    }
}

@Composable
internal fun CompatArrowPreference(
    title: String,
    featureKey: String?,
    onClick: () -> Unit,
    summary: String? = null,
    endActions: @Composable RowScope.() -> Unit = {},
) {
    val health = LocalFeatureHealth.current
    val issue = featureKey?.let { health.issueOf(it) }
    if (issue == null) {
        ArrowPreference(
            title = title,
            summary = summary,
            endActions = endActions,
            onClick = onClick,
        )
    } else {
        BasicComponent(
            endActions = {
                endActions()
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = MiuixIcons.Basic.ArrowRight,
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                )
            },
            onClick = onClick,
        ) {
            CompatTitleAndSummary(
                title = title,
                summary = summary,
                issue = issue,
                hostVersion = health.hostVersion,
            )
        }
    }
}

@Composable
internal fun CompatDropdownPreference(
    title: String,
    featureKey: String,
    items: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    summary: String? = null,
) {
    val health = LocalFeatureHealth.current
    val issue = health.issueOf(featureKey)
    if (issue == null) {
        WindowDropdownPreference(
            title = title,
            summary = summary,
            items = items,
            selectedIndex = selectedIndex,
            onSelectedIndexChange = onSelectedIndexChange,
        )
    } else {
        var expanded by remember { mutableStateOf(false) }
        val selectedLabel = items.getOrElse(selectedIndex) { "" }
        val isMaterial = LocalUiStyle.current == UiStyle.MATERIAL
        BasicComponent(
            endActions = {
                Box {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MutedEndText(selectedLabel)
                        Spacer(modifier = Modifier.width(6.dp))
                        DropdownArrowEndAction(
                            actionColor = appOnSurfaceVariantColor(),
                        )
                    }
                    if (!isMaterial) {
                        WindowListPopup(
                            show = expanded,
                            alignment = PopupPositionProvider.Align.TopEnd,
                            onDismissRequest = { expanded = false },
                        ) {
                            ListPopupColumn {
                                items.forEachIndexed { idx, label ->
                                    DropdownImpl(
                                        text = label,
                                        optionSize = items.size,
                                        isSelected = idx == selectedIndex,
                                        index = idx,
                                        onSelectedIndexChange = { picked ->
                                            expanded = false
                                            onSelectedIndexChange(picked)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            },
            onClick = { expanded = true },
            holdDownState = expanded,
        ) {
            CompatTitleAndSummary(
                title = title,
                summary = summary,
                issue = issue,
                hostVersion = health.hostVersion,
            )
        }
        if (isMaterial) {
            MaterialSingleChoiceDialog(
                show = expanded,
                title = title,
                items = items,
                selectedIndex = selectedIndex,
                onSelect = { picked ->
                    expanded = false
                    onSelectedIndexChange(picked)
                },
                onDismissRequest = { expanded = false },
            )
        }
    }
}

@Composable
internal fun CompatSliderPreference(
    title: String,
    featureKey: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    valueText: String,
    onValueChange: (Float) -> Unit,
    summary: String? = null,
    enabled: Boolean = true,
) {
    val health = LocalFeatureHealth.current
    val issue = health.issueOf(featureKey)
    if (issue == null) {
        SliderPreference(
            title = title,
            summary = summary,
            value = value,
            valueRange = valueRange,
            steps = steps,
            valueText = valueText,
            enabled = enabled,
            onValueChange = onValueChange,
        )
    } else {
        BasicComponent(
            enabled = enabled,
            endActions = { MutedEndText(valueText) },
            bottomAction = {
                Slider(
                    value = value,
                    onValueChange = onValueChange,
                    valueRange = valueRange,
                    steps = steps,
                    enabled = enabled,
                    modifier = Modifier.padding(top = 6.dp),
                )
            },
        ) {
            CompatTitleAndSummary(
                title = title,
                summary = summary,
                issue = issue,
                hostVersion = health.hostVersion,
                enabled = enabled,
            )
        }
    }
}

@Composable
internal fun PurifyAdSubPage(
    store: MiscPrefsStore,
    state: MiscConfigState,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var previewTab by rememberSaveable { mutableIntStateOf(0) }
    var splashPreviewBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var savingSplashImage by remember { mutableStateOf(false) }

    LaunchedEffect(state.customSplashVersion) {
        splashPreviewBitmap = withContext(Dispatchers.IO) {
            CustomSplashStorage.decodePreview(context)?.asImageBitmap()
        }
    }

    val pickSplashLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        savingSplashImage = true
        store.saveCustomSplashImage(uri) { result ->
            savingSplashImage = false
            result.onSuccess {
                onShowMessage("已设置启动图，重启哔哩哔哩生效")
            }.onFailure { err ->
                onShowMessage("设置启动图失败: ${err.message ?: "无法读取图片"}")
            }
        }
    }

    val launchSplashPicker = {
        runCatching {
            pickSplashLauncher.launch("image/*")
        }.onFailure { err ->
            onShowMessage("无法打开图片选择器: ${err.message ?: "请检查系统相册"}")
        }
        Unit
    }
    val (pinEnabled, togglePin) = rememberFloatingPreviewPinned()
    val scrolledPastPreview by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex >= 1) {
                true
            } else {
                val firstSize = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0
                firstSize > 0 && listState.firstVisibleItemScrollOffset > (firstSize * 0.25f).roundToInt()
            }
        }
    }
    val showFloatingPreview = pinEnabled && scrolledPastPreview
    val inlinePreviewAlpha by animateFloatAsState(
        targetValue = if (showFloatingPreview) 0f else 1f,
        animationSpec = tween(180),
        label = "purifyInlinePreviewAlpha",
    )

    SubPageScaffold(title = "净化与去广告", onBack = onBack) { innerPadding, nestedMod ->
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .then(nestedMod),
                contentPadding = PaddingValues(
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    bottom = innerPadding.calculateBottomPadding() + 28.dp,
                ),
            ) {
                item(key = "video_purify_preview") {
                    SmallTitle(text = "视频详情页效果示意")
                    Box(modifier = Modifier.graphicsLayer { alpha = inlinePreviewAlpha }) {
                        VideoDetailPurifyPreviewCard(
                            state = state,
                            previewTab = previewTab,
                            onPreviewTabChange = { previewTab = it },
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

            item(key = "splash_ad_card") {
                SmallTitle(text = "开屏与广告")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    CompatSwitchPreference(
                        title = "去除开屏广告",
                        featureKey = MiscPrefs.KEY_PURIFY_SPLASH,
                        checked = state.purifySplash,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_PURIFY_SPLASH, it) },
                    )
                    CompatSwitchPreference(
                        title = "跳过激励广告",
                        featureKey = MiscPrefs.KEY_SKIP_REWARD_AD,
                        checked = state.skipRewardAd,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_SKIP_REWARD_AD, it) },
                    )
                    CompatSwitchPreference(
                        title = "净化竖屏广告/推广",
                        featureKey = MiscPrefs.KEY_PURIFY_STORY_AD,
                        checked = state.purifyStoryAd,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_PURIFY_STORY_AD, it) },
                    )
                    CompatSwitchPreference(
                        title = "净化首页推荐内容",
                        featureKey = MiscPrefs.KEY_PURIFY_HOME_FEED,
                        checked = state.purifyHomeFeed,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_PURIFY_HOME_FEED, it) },
                    )
                    CompatSwitchPreference(
                        title = "净化游戏中心",
                        featureKey = MiscPrefs.KEY_PURIFY_GAME_CENTER,
                        checked = state.purifyGameCenter,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_PURIFY_GAME_CENTER, it) },
                    )
                }
            }

            item(key = "custom_splash_card") {
                Spacer(modifier = Modifier.height(8.dp))
                SmallTitle(text = "自定义启动图")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    val hasImage = splashPreviewBitmap != null
                    val durationIndex = MiscPrefs.CUSTOM_SPLASH_DURATIONS
                        .indexOfFirst { it.second == state.customSplashDurationMs }
                        .takeIf { it >= 0 } ?: 1
                    val isDark = appBackgroundColor().luminance() < 0.5f
                    val screenBg = if (isDark) Color(0xFF17181A) else Color(0xFFFFFFFF)
                    val bezelColor = if (isDark) Color(0xFF2B2D32) else Color(0xFFE2E4E9)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(start = 14.dp, top = 14.dp, bottom = 14.dp, end = 2.dp)
                                .width(100.dp)
                                .aspectRatio(9f / 19.5f)
                                .clip(RoundedCornerShape(18.dp))
                                .background(screenBg)
                                .border(1.5.dp, bezelColor, RoundedCornerShape(18.dp))
                                .clickable { launchSplashPicker() },
                        ) {
                            if (splashPreviewBitmap != null) {
                                if (state.customSplashFullScreen) {
                                    Image(
                                        bitmap = splashPreviewBitmap!!,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .weight(0.875f),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Image(
                                                bitmap = splashPreviewBitmap!!,
                                                contentDescription = null,
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(horizontal = 6.dp, vertical = 10.dp),
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .weight(0.125f)
                                                .background(screenBg),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = "bilibili",
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFFFB7299),
                                            )
                                        }
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Text(
                                        text = "+",
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Light,
                                        color = appOnSurfaceVariantColor().copy(alpha = 0.6f),
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "选择图片",
                                        fontSize = 11.sp,
                                        color = appOnSurfaceVariantColor().copy(alpha = 0.7f),
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 6.dp)
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.35f)),
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 4.dp)
                                    .width(32.dp)
                                    .height(2.5.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (hasImage && state.customSplashFullScreen) {
                                            Color.White.copy(alpha = 0.65f)
                                        } else {
                                            appOnSurfaceColor().copy(alpha = 0.22f)
                                        },
                                    ),
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            CompatSwitchPreference(
                                title = "启用",
                                featureKey = MiscPrefs.KEY_CUSTOM_SPLASH_ENABLED,
                                checked = state.customSplashEnabled && hasImage,
                                onCheckedChange = { enabled ->
                                    if (enabled && !hasImage) {
                                        launchSplashPicker()
                                    } else {
                                        store.setBoolean(MiscPrefs.KEY_CUSTOM_SPLASH_ENABLED, enabled)
                                    }
                                },
                            )
                            ArrowPreference(
                                title = if (savingSplashImage) "处理中..." else if (hasImage) "更换图片" else "选择图片",
                                enabled = !savingSplashImage,
                                onClick = launchSplashPicker,
                            )
                            SwitchPreference(
                                title = "全屏显示",
                                checked = state.customSplashFullScreen,
                                onCheckedChange = { store.setBoolean(MiscPrefs.KEY_CUSTOM_SPLASH_FULL_SCREEN, it) },
                            )
                            WindowDropdownPreference(
                                title = "显示时长",
                                items = MiscPrefs.CUSTOM_SPLASH_DURATIONS.map { it.first },
                                selectedIndex = durationIndex,
                                onSelectedIndexChange = { idx ->
                                    val ms = MiscPrefs.CUSTOM_SPLASH_DURATIONS.getOrNull(idx)?.second ?: 1000
                                    store.setInt(MiscPrefs.KEY_CUSTOM_SPLASH_DURATION_MS, ms)
                                },
                            )
                        }
                    }
                }
            }

            item(key = "video_purify_card") {
                Spacer(modifier = Modifier.height(8.dp))
                SmallTitle(text = "视频详情页")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    CompatSwitchPreference(
                        title = "屏蔽视频详情页广告",
                        featureKey = MiscPrefs.KEY_BLOCK_VIDEO_DETAIL_AD,
                        checked = state.blockVideoDetailAd,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_BLOCK_VIDEO_DETAIL_AD, it) },
                    )
                    CompatSwitchPreference(
                        title = "屏蔽 UP 主推荐广告",
                        featureKey = MiscPrefs.KEY_BLOCK_UP_AD,
                        checked = state.blockUpAd,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_BLOCK_UP_AD, it) },
                    )
                    CompatSwitchPreference(
                        title = "屏蔽视频中提及",
                        featureKey = MiscPrefs.KEY_BLOCK_VIDEO_MENTIONS,
                        checked = state.blockVideoMentions,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_BLOCK_VIDEO_MENTIONS, it) },
                    )
                    CompatSwitchPreference(
                        title = "移除视频浮窗",
                        featureKey = MiscPrefs.KEY_REMOVE_VIDEO_OVERLAY,
                        checked = state.removeVideoOverlay,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_REMOVE_VIDEO_OVERLAY, it) },
                    )
                    CompatSwitchPreference(
                        title = "屏蔽视频下方推荐",
                        featureKey = MiscPrefs.KEY_BLOCK_VIDEO_RELATED,
                        checked = state.blockVideoRelated,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_BLOCK_VIDEO_RELATED, it) },
                    )
                }
            }
        }
            FloatingPreviewOverlay(
                visible = showFloatingPreview,
                topPadding = innerPadding.calculateTopPadding(),
                title = "详情页预览",
                pipWidth = 172.dp,
                sourceWidth = 344.dp,
                onTogglePin = togglePin,
                onTapExpand = { scope.launch { listState.animateScrollToItem(0) } },
            ) {
                VideoDetailPurifyPreviewCard(
                    state = state,
                    previewTab = previewTab,
                    onPreviewTabChange = { previewTab = it },
                    embeddedInPip = true,
                )
            }
        }
    }
}

@Composable
internal fun HomeLayoutSubPage(
    store: MiscPrefsStore,
    state: MiscConfigState,
    onBack: () -> Unit,
    onNavigate: (AppRoute) -> Unit,
) {
    val homeRuleCount = MiscPrefs.parseTokens(state.homeFilterKeywords).size +
        MiscPrefs.parseTokens(state.homeFilterUps).size +
        MiscPrefs.parseTokens(state.homeFilterUids).size +
        (if (state.homeFilterMinDuration > 0) 1 else 0) +
        (if (state.homeFilterMaxDuration > 0) 1 else 0) +
        (if (state.homeFilterMinPlay > 0) 1 else 0)

    fun statusBadge(enabled: Boolean, count: Int, unit: String): String = when {
        !enabled -> "未开启"
        count > 0 -> "$unit $count 项"
        else -> "已开启"
    }

    SubPageScaffold(title = "首页与布局", onBack = onBack) { innerPadding, nestedMod ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(nestedMod),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
        ) {
            item(key = "home_feed_card") {
                SmallTitle(text = "首页")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    CompatArrowPreference(
                        title = "首页过滤器",
                        featureKey = MiscPrefs.KEY_HOME_FILTER,
                        endActions = {
                            MutedEndText(
                                when {
                                    !state.homeFilter -> "未开启"
                                    homeRuleCount > 0 -> "$homeRuleCount 条规则"
                                    else -> "已开启"
                                },
                            )
                        },
                        onClick = { onNavigate(AppRoute.FILTER_HOME) },
                    )
                    CompatArrowPreference(
                        title = "净化首页标签",
                        featureKey = MiscPrefs.KEY_PURIFY_HOME_TAB,
                        endActions = {
                            MutedEndText(statusBadge(state.purifyHomeTab, state.hiddenHomeTabSet.size, "隐藏"))
                        },
                        onClick = { onNavigate(AppRoute.CUSTOMIZE_HOME_TAB) },
                    )
                }
            }

            item(key = "layout_mine_space_card") {
                Spacer(modifier = Modifier.height(8.dp))
                SmallTitle(text = "底栏、我的与空间")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    CompatArrowPreference(
                        title = "自定义底栏",
                        featureKey = MiscPrefs.KEY_CUSTOMIZE_BOTTOM_BAR,
                        endActions = {
                            MutedEndText(statusBadge(state.customizeBottomBar, state.hiddenBottomTabSet.size, "隐藏"))
                        },
                        onClick = { onNavigate(AppRoute.CUSTOMIZE_BOTTOM_BAR) },
                    )
                    CompatArrowPreference(
                        title = "自定义我的页面",
                        featureKey = MiscPrefs.KEY_CUSTOMIZE_MINE,
                        endActions = {
                            val mineBadge = when {
                                state.customizeMine -> statusBadge(true, state.hiddenMineSectionSet.size, "隐藏")
                                state.mineMenuStyle != 0 -> MiscPrefs.MINE_MENU_STYLES[
                                    state.mineMenuStyle.coerceIn(0, MiscPrefs.MINE_MENU_STYLES.lastIndex),
                                ]
                                else -> "未开启"
                            }
                            MutedEndText(mineBadge)
                        },
                        onClick = { onNavigate(AppRoute.CUSTOMIZE_MINE) },
                    )
                    CompatSwitchPreference(
                        title = "净化我的页面红点",
                        featureKey = MiscPrefs.KEY_PURIFY_MINE_RED_DOT,
                        checked = state.purifyMineRedDot,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_PURIFY_MINE_RED_DOT, it) },
                    )
                    CompatArrowPreference(
                        title = "净化用户空间",
                        featureKey = MiscPrefs.KEY_PURIFY_SPACE,
                        endActions = {
                            MutedEndText(statusBadge(state.purifySpace, state.hiddenSpaceTabSet.size, "隐藏"))
                        },
                        onClick = { onNavigate(AppRoute.CUSTOMIZE_SPACE) },
                    )
                }
            }
        }
    }
}

/* ---------- 1. Playback & Speed Sub-page (7 items) ---------- */

@Composable
internal fun PlaybackSubPage(
    store: MiscPrefsStore,
    state: MiscConfigState,
    onBack: () -> Unit,
) {
    SubPageScaffold(title = "播放与倍速", onBack = onBack) { innerPadding, nestedMod ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(nestedMod),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
        ) {
            item(key = "playback_basic") {
                SmallTitle(text = "播放")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    CompatSwitchPreference(
                        title = "解除播放限制",
                        summary = "后台、小窗、投屏与听视频",
                        featureKey = MiscPrefs.KEY_PLAY_ARC_CONF,
                        checked = state.playArcConf,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_PLAY_ARC_CONF, it) },
                    )
                    CompatSwitchPreference(
                        title = "替换竖版视频",
                        summary = "Story 转为常规播放页",
                        featureKey = MiscPrefs.KEY_REPLACE_STORY_VIDEO,
                        checked = state.replaceStoryVideo,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_REPLACE_STORY_VIDEO, it) },
                    )
                    CompatSwitchPreference(
                        title = "自动点赞",
                        featureKey = MiscPrefs.KEY_AUTO_LIKE,
                        checked = state.autoLike,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_AUTO_LIKE, it) },
                    )
                    CompatSwitchPreference(
                        title = "显示 AV 号",
                        summary = "需重启客户端生效",
                        featureKey = MiscPrefs.KEY_ENABLE_AV,
                        checked = state.enableAv,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_ENABLE_AV, it) },
                    )
                }
            }

            item(key = "playback_speed") {
                Spacer(modifier = Modifier.height(8.dp))
                SmallTitle(text = "倍速")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    CompatSwitchPreference(
                        title = "禁用长按加速",
                        featureKey = MiscPrefs.KEY_FORBID_PLAYER_LONG_CLICK_ACCELERATE,
                        checked = state.forbidPlayerLongClickAccelerate,
                        onCheckedChange = {
                            store.setBoolean(MiscPrefs.KEY_FORBID_PLAYER_LONG_CLICK_ACCELERATE, it)
                        },
                    )
                    val speedVal = state.defaultSpeedPercent / 100f
                    val speedLabel = if (state.defaultSpeedPercent == 100) "1.0x" else "${"%.1f".format(speedVal)}x"
                    CompatSliderPreference(
                        title = "默认播放速度",
                        featureKey = MiscPrefs.KEY_DEFAULT_SPEED,
                        value = state.defaultSpeedPercent.toFloat(),
                        valueRange = 50f..300f,
                        steps = 24,
                        valueText = speedLabel,
                        onValueChange = { raw ->
                            val snapped = ((raw / 10f).roundToInt() * 10).coerceIn(50, 300)
                            store.setInt(MiscPrefs.KEY_DEFAULT_SPEED, snapped)
                        },
                    )
                    val lpVal = state.longPressSpeedPercent / 100f
                    val lpLabel = "${"%.2f".format(lpVal).trimEnd('0').trimEnd('.')}x"
                    CompatSliderPreference(
                        title = "长按播放速度",
                        featureKey = MiscPrefs.KEY_LONG_PRESS_SPEED,
                        value = state.longPressSpeedPercent.toFloat(),
                        valueRange = 50f..500f,
                        steps = 17,
                        valueText = lpLabel,
                        enabled = !state.forbidPlayerLongClickAccelerate,
                        onValueChange = { raw ->
                            val snapped = ((raw / 25f).roundToInt() * 25).coerceIn(50, 500)
                            store.setInt(MiscPrefs.KEY_LONG_PRESS_SPEED, snapped)
                        },
                    )
                }
            }
        }
    }
}

/* ---------- 2. Quality, Danmaku & Subtitle Sub-page (5 items) ---------- */

@Composable
internal fun QualityDanmakuSubPage(
    store: MiscPrefsStore,
    state: MiscConfigState,
    onBack: () -> Unit,
) {
    SubPageScaffold(title = "画质与弹幕", onBack = onBack) { innerPadding, nestedMod ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(nestedMod),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
        ) {
            item(key = "quality_card") {
                SmallTitle(text = "画质")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    val halfItems = MiscPrefs.HALF_SCREEN_QUALITIES.map { it.label }
                    val halfSel = MiscPrefs.HALF_SCREEN_QUALITIES
                        .indexOfFirst { it.value == state.halfScreenQuality }
                        .coerceAtLeast(0)
                    CompatDropdownPreference(
                        title = "半屏清晰度",
                        featureKey = MiscPrefs.KEY_HALF_SCREEN_QUALITY,
                        items = halfItems,
                        selectedIndex = halfSel,
                        onSelectedIndexChange = { idx ->
                            store.setString(
                                MiscPrefs.KEY_HALF_SCREEN_QUALITY,
                                MiscPrefs.HALF_SCREEN_QUALITIES[idx].value,
                            )
                        },
                    )
                    val fullItems = MiscPrefs.FULL_SCREEN_QUALITIES.map { it.label }
                    val fullSel = MiscPrefs.FULL_SCREEN_QUALITIES
                        .indexOfFirst { it.value == state.fullScreenQuality }
                        .coerceAtLeast(0)
                    CompatDropdownPreference(
                        title = "全屏清晰度",
                        summary = "非自动画质时生效",
                        featureKey = MiscPrefs.KEY_FULL_SCREEN_QUALITY,
                        items = fullItems,
                        selectedIndex = fullSel,
                        onSelectedIndexChange = { idx ->
                            store.setString(
                                MiscPrefs.KEY_FULL_SCREEN_QUALITY,
                                MiscPrefs.FULL_SCREEN_QUALITIES[idx].value,
                            )
                        },
                    )
                }
            }

            item(key = "danmaku_subtitle_card") {
                Spacer(modifier = Modifier.height(8.dp))
                SmallTitle(text = "弹幕与字幕")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    val weight = state.danmakuFilterWeight
                    CompatSliderPreference(
                        title = "弹幕屏蔽等级",
                        featureKey = MiscPrefs.KEY_DANMAKU_FILTER_WEIGHT,
                        value = weight.toFloat(),
                        valueRange = 0f..10f,
                        steps = 9,
                        valueText = if (weight == 0) "关闭" else "$weight 级",
                        onValueChange = { raw ->
                            store.setInt(MiscPrefs.KEY_DANMAKU_FILTER_WEIGHT, raw.roundToInt().coerceIn(0, 10))
                        },
                    )
                    CompatSwitchPreference(
                        title = "过滤渐变色弹幕",
                        summary = "渐变弹幕改为白色",
                        featureKey = MiscPrefs.KEY_DISABLE_VIP_DM_COLORFUL,
                        checked = state.disableVipDmColorful,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_DISABLE_VIP_DM_COLORFUL, it) },
                    )
                    CompatSwitchPreference(
                        title = "生成简中字幕",
                        summary = "繁体字幕离线转简体",
                        featureKey = MiscPrefs.KEY_AUTO_GENERATE_SUBTITLE,
                        checked = state.autoGenerateSubtitle,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_AUTO_GENERATE_SUBTITLE, it) },
                    )
                }
            }
        }
    }
}

/* ---------- 3. Live Room Sub-page (4 items) ---------- */

@Composable
internal fun LiveSubPage(
    store: MiscPrefsStore,
    state: MiscConfigState,
    onBack: () -> Unit,
) {
    SubPageScaffold(title = "直播间", onBack = onBack) { innerPadding, nestedMod ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(nestedMod),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
        ) {
            item(key = "live_card") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    CompatSwitchPreference(
                        title = "旧版直播间样式",
                        featureKey = MiscPrefs.KEY_REVERT_LIVE_ROOM_FEED,
                        checked = state.revertLiveRoomFeed,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_REVERT_LIVE_ROOM_FEED, it) },
                    )
                    CompatSwitchPreference(
                        title = "禁止滑动切房间",
                        featureKey = MiscPrefs.KEY_FORBID_SWITCH_LIVE_ROOM,
                        checked = state.forbidSwitchLiveRoom,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_FORBID_SWITCH_LIVE_ROOM, it) },
                    )
                    CompatSwitchPreference(
                        title = "双击改为暂停",
                        summary = "替换原双击点赞",
                        featureKey = MiscPrefs.KEY_DISABLE_LIVE_ROOM_DOUBLE_CLICK,
                        checked = state.disableLiveRoomDoubleClick,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_DISABLE_LIVE_ROOM_DOUBLE_CLICK, it) },
                    )
                    val items = MiscPrefs.LIVE_QUALITIES.map { it.label }
                    val selected = MiscPrefs.LIVE_QUALITIES
                        .indexOfFirst { it.value == state.liveQuality }
                        .coerceAtLeast(0)
                    CompatDropdownPreference(
                        title = "默认清晰度",
                        featureKey = MiscPrefs.KEY_LIVE_QUALITY,
                        items = items,
                        selectedIndex = selected,
                        onSelectedIndexChange = { idx ->
                            store.setString(
                                MiscPrefs.KEY_LIVE_QUALITY,
                                MiscPrefs.LIVE_QUALITIES[idx].value,
                            )
                        },
                    )
                }
            }
        }
    }
}

/* ---------- 4. Search, Dynamic & Comment Sub-page (9 items) ---------- */

@Composable
internal fun SearchDynCommentSubPage(
    store: MiscPrefsStore,
    state: MiscConfigState,
    onBack: () -> Unit,
    onNavigate: (AppRoute) -> Unit,
) {
    val searchRuleCount = state.filterSearchTypeSet.size +
        MiscPrefs.parseTokens(state.filterSearchKeywords).size +
        MiscPrefs.parseTokens(state.filterSearchUps).size
    val dynRuleCount = MiscPrefs.parseTokens(state.purifyDynamicKeywords).size
    val commentRuleCount = MiscPrefs.parseTokens(state.filterCommentKeywords).size +
        MiscPrefs.parseTokens(state.filterCommentUids).size +
        (if (state.filterCommentMinLevel > 0) 1 else 0) +
        (if (state.filterCommentBlockGoods) 1 else 0)

    fun ruleBadge(enabled: Boolean, count: Int): String = when {
        !enabled -> "未开启"
        count > 0 -> "$count 条规则"
        else -> "已开启"
    }

    SubPageScaffold(title = "搜索、动态与评论", onBack = onBack) { innerPadding, nestedMod ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(nestedMod),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
        ) {
            item(key = "search_purify_card") {
                SmallTitle(text = "搜索")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    CompatSwitchPreference(
                        title = "净化搜索页面",
                        featureKey = MiscPrefs.KEY_PURIFY_SEARCH,
                        checked = state.purifySearch,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_PURIFY_SEARCH, it) },
                    )
                    CompatArrowPreference(
                        title = "过滤搜索",
                        featureKey = MiscPrefs.KEY_FILTER_SEARCH,
                        endActions = { MutedEndText(ruleBadge(state.filterSearch, searchRuleCount)) },
                        onClick = { onNavigate(AppRoute.FILTER_SEARCH) },
                    )
                }
            }

            item(key = "dynamic_purify_card") {
                Spacer(modifier = Modifier.height(8.dp))
                SmallTitle(text = "动态")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    CompatArrowPreference(
                        title = "净化动态",
                        featureKey = MiscPrefs.KEY_PURIFY_DYNAMIC,
                        endActions = { MutedEndText(ruleBadge(state.purifyDynamic, dynRuleCount)) },
                        onClick = { onNavigate(AppRoute.FILTER_DYNAMIC) },
                    )
                }
            }

            item(key = "comment_filter_and_copy_card") {
                Spacer(modifier = Modifier.height(8.dp))
                SmallTitle(text = "评论与复制")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    CompatArrowPreference(
                        title = "过滤评论",
                        featureKey = MiscPrefs.KEY_FILTER_COMMENT,
                        endActions = { MutedEndText(ruleBadge(state.filterComment, commentRuleCount)) },
                        onClick = { onNavigate(AppRoute.FILTER_COMMENT) },
                    )
                    CompatSwitchPreference(
                        title = "屏蔽评论引导",
                        featureKey = MiscPrefs.KEY_BLOCK_COMMENT_GUIDE,
                        checked = state.blockCommentGuide,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_BLOCK_COMMENT_GUIDE, it) },
                    )
                    CompatSwitchPreference(
                        title = "自由复制",
                        summary = "复制评论、动态、简介、私信时弹窗自由选字",
                        featureKey = MiscPrefs.KEY_COPY_COMMENT,
                        checked = state.copyComment,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_COPY_COMMENT, it) },
                    )
                    CompatSwitchPreference(
                        title = "长按保存笔记图片",
                        featureKey = MiscPrefs.KEY_SAVE_COMMENT_IMAGE,
                        checked = state.saveCommentImage,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_SAVE_COMMENT_IMAGE, it) },
                    )
                }
            }
        }
    }
}

/* ---------- 5. Share, Home & System Misc Sub-page (11 items) ---------- */

@Composable
internal fun ShareSystemSubPage(
    store: MiscPrefsStore,
    state: MiscConfigState,
    onBack: () -> Unit,
    onOpenCustomLink: () -> Unit,
) {
    SubPageScaffold(title = "分享与系统", onBack = onBack) { innerPadding, nestedMod ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(nestedMod),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
        ) {
            item(key = "share_links_card") {
                SmallTitle(text = "分享与链接")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    CompatSwitchPreference(
                        title = "去除小程序分享",
                        summary = "改为链接并转为 AV 号",
                        featureKey = MiscPrefs.KEY_MINI_PROGRAM,
                        checked = state.miniProgram,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_MINI_PROGRAM, it) },
                    )
                    CompatSwitchPreference(
                        title = "净化分享链接",
                        summary = "展开短链并清除追踪参数",
                        featureKey = MiscPrefs.KEY_PURIFY_SHARE,
                        checked = state.purifyShare,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_PURIFY_SHARE, it) },
                    )
                    CompatSwitchPreference(
                        title = "外部浏览器打开",
                        summary = "仅站外链接，保留 bilibili.com 站内打开",
                        featureKey = MiscPrefs.KEY_FORCE_BROWSER,
                        checked = state.forceBrowser,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_FORCE_BROWSER, it) },
                    )
                    ArrowPreference(
                        title = "自定义链接",
                        endActions = {
                            Text(
                                text = "bilibili://",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                            )
                        },
                        onClick = onOpenCustomLink,
                    )
                }
            }

            item(key = "home_window_card") {
                Spacer(modifier = Modifier.height(8.dp))
                SmallTitle(text = "首页与窗口")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    CompatSwitchPreference(
                        title = "禁止首页自动刷新",
                        featureKey = MiscPrefs.KEY_DISABLE_AUTO_REFRESH,
                        checked = state.disableAutoRefresh,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_DISABLE_AUTO_REFRESH, it) },
                    )
                    val ratioItems = MiscPrefs.PEGASUS_COVER_RATIOS.map { it.label }
                    val ratioSel = MiscPrefs.PEGASUS_COVER_RATIOS
                        .indexOfFirst { it.value == state.pegasusCoverRatio }
                        .coerceAtLeast(0)
                    CompatDropdownPreference(
                        title = "推荐封面比例",
                        featureKey = MiscPrefs.KEY_PEGASUS_COVER_RATIO,
                        items = ratioItems,
                        selectedIndex = ratioSel,
                        onSelectedIndexChange = { idx ->
                            store.setString(
                                MiscPrefs.KEY_PEGASUS_COVER_RATIO,
                                MiscPrefs.PEGASUS_COVER_RATIOS[idx].value,
                            )
                        },
                    )
                    CompatSwitchPreference(
                        title = "伪装非多窗口模式",
                        summary = "分屏或小窗下正常全屏",
                        featureKey = MiscPrefs.KEY_FAKE_NON_MULTIWINDOW,
                        checked = state.fakeNonMultiWindow,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_FAKE_NON_MULTIWINDOW, it) },
                    )
                }
            }

            item(key = "client_misc_card") {
                Spacer(modifier = Modifier.height(8.dp))
                SmallTitle(text = "客户端")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    CompatSwitchPreference(
                        title = "关闭青少年弹窗",
                        featureKey = MiscPrefs.KEY_TEENAGERS_MODE_DIALOG,
                        checked = state.teenagersModeDialog,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_TEENAGERS_MODE_DIALOG, it) },
                    )
                    CompatSwitchPreference(
                        title = "修复 UP 主空间",
                        featureKey = MiscPrefs.KEY_FIX_SPACE,
                        checked = state.fixSpace,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_FIX_SPACE, it) },
                    )
                    CompatSwitchPreference(
                        title = "禁止检查更新",
                        featureKey = MiscPrefs.KEY_BLOCK_UPDATE,
                        checked = state.blockUpdate,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_BLOCK_UPDATE, it) },
                    )
                    CompatSwitchPreference(
                        title = "自定义同时缓存数",
                        summary = "超过 1 个需大会员",
                        featureKey = MiscPrefs.KEY_CUSTOM_DOWNLOAD_THREAD,
                        checked = state.customDownloadThread,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_CUSTOM_DOWNLOAD_THREAD, it) },
                    )
                    if (state.customDownloadThread) {
                        SliderPreference(
                            title = "预设并发数",
                            value = state.customDownloadThreadCount.toFloat(),
                            valueRange = 1f..16f,
                            steps = 14,
                            valueText = "${state.customDownloadThreadCount} 个",
                            onValueChange = { raw ->
                                store.setInt(
                                    MiscPrefs.KEY_CUSTOM_DOWNLOAD_THREAD_COUNT,
                                    raw.roundToInt().coerceIn(1, 64),
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

/* ---------- 6. Module Status, API 102 Hot Reload & Diagnostics Sub-page ---------- */

@Composable
internal fun ModuleStatusSubPage(
    store: MiscPrefsStore,
    state: MiscConfigState,
    status: FrameworkStatus,
    onBack: () -> Unit,
    onToast: (String) -> Unit,
) {
    val context = LocalContext.current
    val hasBiliInScope = status.scope.any { it in MiscPrefs.TARGET_PACKAGES }
    val health = LocalFeatureHealth.current
    val installedBiliApps = remember(context, status) {
        val pm = context.packageManager
        MiscPrefs.TARGET_PACKAGES.mapNotNull { pkg ->
            runCatching {
                val info = pm.getPackageInfo(pkg, 0)
                val verName = info.versionName.orEmpty()
                val verCode = PackageInfoCompat.getLongVersionCode(info)
                Triple(pkg, verName, verCode)
            }.getOrNull()
        }
    }
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val activeColor = if (isDark) Color(0xFF34D399) else Color(0xFF059669)
    val warnColor = if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706)

    SubPageScaffold(title = "模块状态", onBack = onBack) { innerPadding, nestedMod ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(nestedMod),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
        ) {
            item(key = "framework_info") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    StatusInfoRow(
                        label = "状态",
                        value = when {
                            status.inHostMode -> "宿主内已激活"
                            status.active -> "已激活"
                            else -> "未激活"
                        },
                        valueColor = if (status.active) activeColor else warnColor,
                    )
                    StatusInfoRow(
                        label = "运行模式",
                        value = if (status.inHostMode) "宿主进程内 (HookBridge)" else "独立界面",
                    )
                    StatusInfoRow(
                        label = "框架",
                        value = if (status.active) {
                            "${status.frameworkName} ${status.frameworkVersion}".trim()
                        } else {
                            "未连接"
                        },
                    )
                    StatusInfoRow(
                        label = "接口",
                        value = when {
                            status.apiVersion > 0 -> "libxposed API ${status.apiVersion}"
                            status.inHostMode -> "Zygisk (AndroidVMTools)"
                            else -> "HookBridge"
                        },
                    )
                    StatusInfoRow(
                        label = "配置存储",
                        value = status.configStorageLabel.ifEmpty {
                            if (status.inHostMode) "宿主私有 JSON" else "远程/本地配置"
                        },
                        summary = if (status.inHostMode) "自动同步至 :web 与 :download 子进程" else null,
                    )
                    StatusInfoRow(
                        label = "作用域",
                        value = if (status.scope.isNotEmpty()) "${status.scope.size} 个应用" else "未配置",
                        summary = status.scope.takeIf { it.isNotEmpty() }?.joinToString(", "),
                    )
                    StatusInfoRow(
                        label = "宿主进程",
                        value = if (status.runningProcesses.isNotEmpty()) "${status.runningProcesses.size} 个运行中" else "未运行",
                        summary = status.runningProcesses.takeIf { it.isNotEmpty() }?.joinToString("\n"),
                    )
                    StatusInfoRow(
                        label = "哔哩哔哩",
                        value = when {
                            installedBiliApps.size == 1 -> {
                                val (_, vName, vCode) = installedBiliApps.first()
                                "$vName ($vCode)"
                            }
                            installedBiliApps.size > 1 -> "${installedBiliApps.size} 个客户端"
                            health.hostVersion.isNotEmpty() -> health.hostVersion
                            else -> "未安装"
                        },
                        summary = when {
                            installedBiliApps.size == 1 -> installedBiliApps.first().first
                            installedBiliApps.size > 1 -> installedBiliApps.joinToString("\n") { (pkg, vName, vCode) ->
                                "$pkg · $vName ($vCode)"
                            }
                            else -> null
                        },
                    )
                }
            }

            if (health.hostVersion.isNotEmpty() && health.totalChecked > 0) {
                item(key = "feature_coverage_card") {
                    Spacer(modifier = Modifier.height(8.dp))
                    SmallTitle(text = "方法匹配覆盖率")
                    val errColor = if (isDark) Color(0xFFFCA5A5) else Color(0xFFDC2626)
                    val pctText = "${"%.1f".format(health.fullCoveragePercent)}%"
                    val pctColor = when {
                        health.fullCoveragePercent >= 90f -> activeColor
                        health.fullCoveragePercent >= 70f -> warnColor
                        else -> errColor
                    }
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        insideMargin = PaddingValues(16.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "B站 ${health.hostVersion}",
                                    style = MiuixTheme.textStyles.headline1,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "已检测全部 ${health.totalChecked} 项 Hook 功能",
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            Text(
                                text = pctText,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                color = pctColor,
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(MiuixTheme.colorScheme.surfaceContainerHigh),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (health.fullMatchedCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .weight(health.fullMatchedCount.toFloat())
                                        .fillMaxSize()
                                        .background(activeColor),
                                )
                            }
                            if (health.partialCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .weight(health.partialCount.toFloat())
                                        .fillMaxSize()
                                        .background(warnColor),
                                )
                            }
                            if (health.unmatchedCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .weight(health.unmatchedCount.toFloat())
                                        .fillMaxSize()
                                        .background(errColor),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CoverageLegendItem(color = activeColor, label = "完全匹配 ${health.fullMatchedCount}")
                            CoverageLegendItem(color = warnColor, label = "部分匹配 ${health.partialCount}")
                            CoverageLegendItem(color = errColor, label = "未匹配 ${health.unmatchedCount}")
                        }
                    }
                }
            }

            if (status.active && !status.inHostMode) {
                item(key = "api102_actions") {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TextButton(
                            text = if (hasBiliInScope) "刷新状态" else "申请作用域",
                            onClick = {
                                if (hasBiliInScope) {
                                    store.refreshFromService(App.xposedService.value)
                                    onToast("状态已刷新")
                                } else {
                                    store.requestBilibiliScope(onToast)
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                        if (status.apiVersion >= 102) {
                            TextButton(
                                text = "热重载",
                                onClick = { store.hotReloadTargets(onToast) },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                        }
                    }
                }
            }

            item(key = "diagnostics_card") {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(text = "诊断")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    ArrowPreference(
                        title = "重建符号缓存",
                        summary = "升级客户端失效时使用",
                        endActions = {
                            Text(
                                text = "#${state.dexCacheGeneration}",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                            )
                        },
                        onClick = {
                            val next = store.rebuildDexCache()
                            onToast("已标记缓存重建 (#$next)")
                        },
                    )
                    SwitchPreference(
                        title = "调试日志",
                        checked = state.debugLog,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_DEBUG_LOG, it) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CoverageLegendItem(
    color: Color,
    label: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun StatusInfoRow(
    label: String,
    value: String,
    valueColor: Color? = null,
    summary: String? = null,
) {
    BasicComponent(
        title = label,
        summary = summary,
        endActions = {
            Text(
                text = value,
                style = MiuixTheme.textStyles.body2,
                fontWeight = if (valueColor != null) FontWeight.Medium else FontWeight.Normal,
                color = valueColor ?: MiuixTheme.colorScheme.onSurfaceVariantActions,
            )
        },
    )
}

/* ---------- 7. Appearance & About Sub-page ---------- */

@Composable
internal fun AppearanceSubPage(
    store: MiscPrefsStore,
    state: MiscConfigState,
    onBack: () -> Unit,
    onRequestReset: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onToast: (String) -> Unit,
) {
    val biliRoamingUrl = "https://github.com/yujincheng08/BiliRoaming"
    val scope = rememberCoroutineScope()
    var checkingUpdate by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<AppUpdate?>(null) }

    SubPageScaffold(title = "外观与关于", onBack = onBack) { innerPadding, nestedMod ->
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
            item(key = "appearance_card") {
                val isMaterial = state.uiStyle == 1
                val isMonet = state.themeMode in 3..5
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    WindowDropdownPreference(
                        title = "界面风格",
                        summary = "实时切换 HyperOS (Miuix) 与 Material 3 界面组件",
                        items = MiscPrefs.UI_STYLES,
                        selectedIndex = state.uiStyle.coerceIn(0, MiscPrefs.UI_STYLES.lastIndex),
                        onSelectedIndexChange = { idx -> store.setInt(MiscPrefs.KEY_UI_STYLE, idx) },
                    )
                    WindowDropdownPreference(
                        title = "配色模式",
                        summary = when {
                            isMaterial -> "控制浅色 / 深色与动态取色"
                            isMonet -> "MD3 Monet 动态色彩体系"
                            else -> "HyperOS 原生配色"
                        },
                        items = MiscPrefs.THEME_MODES,
                        selectedIndex = state.themeMode.coerceIn(0, MiscPrefs.THEME_MODES.lastIndex),
                        onSelectedIndexChange = { idx -> store.setInt(MiscPrefs.KEY_THEME_MODE, idx) },
                    )
                    if (isMaterial || isMonet) {
                        WindowDropdownPreference(
                            title = if (isMaterial) "主题色源" else "莫奈取色源",
                            summary = if (state.themeKeyColor == 0) "Android 12+ 自动读取系统壁纸主色" else "使用固定种子色生成 MD3 配色",
                            items = MiscPrefs.THEME_KEY_COLORS,
                            selectedIndex = state.themeKeyColor.coerceIn(0, MiscPrefs.THEME_KEY_COLORS.lastIndex),
                            onSelectedIndexChange = { idx -> store.setInt(MiscPrefs.KEY_THEME_KEY_COLOR, idx) },
                        )
                    }
                    if (!isMaterial && isMonet) {
                        WindowDropdownPreference(
                            title = "MD3 色彩规范",
                            items = MiscPrefs.THEME_COLOR_SPECS,
                            selectedIndex = state.themeColorSpec.coerceIn(0, MiscPrefs.THEME_COLOR_SPECS.lastIndex),
                            onSelectedIndexChange = { idx -> store.setInt(MiscPrefs.KEY_THEME_COLOR_SPEC, idx) },
                        )
                        WindowDropdownPreference(
                            title = "调色板风格",
                            items = MiscPrefs.THEME_PALETTE_STYLES,
                            selectedIndex = state.themePaletteStyle.coerceIn(0, MiscPrefs.THEME_PALETTE_STYLES.lastIndex),
                            onSelectedIndexChange = { idx -> store.setInt(MiscPrefs.KEY_THEME_PALETTE_STYLE, idx) },
                        )
                    }
                }
            }

            item(key = "general_card") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    ArrowPreference(
                        title = "恢复默认设置",
                        onClick = onRequestReset,
                    )
                    ArrowPreference(
                        title = "关于",
                        endActions = {
                            Text(
                                text = "v${BuildConfig.VERSION_NAME}",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                            )
                        },
                        onClick = onOpenAbout,
                    )
                    ArrowPreference(
                        title = "检查更新",
                        loading = checkingUpdate,
                        onClick = {
                            if (!checkingUpdate) {
                                checkingUpdate = true
                                scope.launch {
                                    try {
                                        val update = AppUpdateChecker.check(
                                            currentVersion = BuildConfig.VERSION_NAME,
                                            useZygiskZip = store.inHostMode && HookEnv.isZygisk,
                                        )
                                        if (update == null) {
                                            onToast("当前已是最新版本")
                                        } else {
                                            availableUpdate = update
                                        }
                                    } catch (_: IOException) {
                                        onToast("检查更新失败，请稍后重试")
                                    } finally {
                                        checkingUpdate = false
                                    }
                                }
                            }
                        },
                    )
                }
            }

            item(key = "acknowledgements_card") {
                SmallTitle(text = "开源鸣谢")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    ArrowPreference(
                        title = "BiliRoaming",
                        summary = biliRoamingUrl,
                        onClick = { onOpenUrl(biliRoamingUrl) },
                    )
                }
            }
        }
    }

    availableUpdate?.let { update ->
        AppUpdateDialog(
            update = update,
            onDismiss = { availableUpdate = null },
            onOpenUrl = onOpenUrl,
            onToast = onToast,
        )
    }
}

/* ---------- 8. Dedicated Global Search Sub-page ---------- */

private data class SearchSettingItem(
    val title: String,
    val path: String,
    val route: AppRoute,
    val status: String? = null,
    val featureKey: String? = null,
    val keywords: List<String> = emptyList(),
    val onCustomClick: (() -> Unit)? = null,
)

@Composable
internal fun SearchSubPage(
    state: MiscConfigState,
    query: String,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onNavigate: (AppRoute) -> Unit,
    onOpenCustomLink: () -> Unit,
) {
    val health = LocalFeatureHealth.current
    fun boolStatus(enabled: Boolean): String = if (enabled) "已开启" else "未开启"

    val halfQualityLabel = MiscPrefs.HALF_SCREEN_QUALITIES
        .firstOrNull { it.value == state.halfScreenQuality }?.label ?: "默认"
    val fullQualityLabel = MiscPrefs.FULL_SCREEN_QUALITIES
        .firstOrNull { it.value == state.fullScreenQuality }?.label ?: "默认"
    val liveQualityLabel = MiscPrefs.LIVE_QUALITIES
        .firstOrNull { it.value == state.liveQuality }?.label ?: "默认"
    val coverRatioLabel = MiscPrefs.PEGASUS_COVER_RATIOS
        .firstOrNull { it.value == state.pegasusCoverRatio }?.label ?: "默认"
    val mineStyleLabel = MiscPrefs.MINE_MENU_STYLES[
        state.mineMenuStyle.coerceIn(0, MiscPrefs.MINE_MENU_STYLES.lastIndex),
    ]
    val themeLabel = MiscPrefs.THEME_MODES[
        state.themeMode.coerceIn(0, MiscPrefs.THEME_MODES.lastIndex),
    ]

    val allItems = listOf(
        // 净化与去广告
        SearchSettingItem(
            title = "去除开屏广告",
            path = "净化与去广告 · 开屏与广告",
            route = AppRoute.PURIFY_AD,
            status = boolStatus(state.purifySplash),
            featureKey = MiscPrefs.KEY_PURIFY_SPLASH,
            keywords = listOf("开屏", "广告", "splash", "启动"),
        ),
        SearchSettingItem(
            title = "自定义启动图",
            path = "净化与去广告 · 自定义启动图",
            route = AppRoute.PURIFY_AD,
            status = boolStatus(state.customSplashEnabled),
            featureKey = MiscPrefs.KEY_CUSTOM_SPLASH_ENABLED,
            keywords = listOf("启动图", "自定义", "开屏", "图片", "相册", "splash", "brand"),
        ),
        SearchSettingItem(
            title = "跳过激励广告",
            path = "净化与去广告 · 开屏与广告",
            route = AppRoute.PURIFY_AD,
            status = boolStatus(state.skipRewardAd),
            featureKey = MiscPrefs.KEY_SKIP_REWARD_AD,
            keywords = listOf("激励", "广告"),
        ),
        SearchSettingItem(
            title = "净化竖屏广告/推广",
            path = "净化与去广告 · 开屏与广告",
            route = AppRoute.PURIFY_AD,
            status = boolStatus(state.purifyStoryAd),
            featureKey = MiscPrefs.KEY_PURIFY_STORY_AD,
            keywords = listOf("竖屏", "story", "推广", "广告"),
        ),
        SearchSettingItem(
            title = "净化首页推荐内容",
            path = "净化与去广告 · 开屏与广告",
            route = AppRoute.PURIFY_AD,
            status = boolStatus(state.purifyHomeFeed),
            featureKey = MiscPrefs.KEY_PURIFY_HOME_FEED,
            keywords = listOf("首页", "推荐", "广告"),
        ),
        SearchSettingItem(
            title = "净化游戏中心",
            path = "净化与去广告 · 开屏与广告",
            route = AppRoute.PURIFY_AD,
            status = boolStatus(state.purifyGameCenter),
            featureKey = MiscPrefs.KEY_PURIFY_GAME_CENTER,
            keywords = listOf("游戏", "游戏中心"),
        ),
        SearchSettingItem(
            title = "屏蔽视频详情页广告",
            path = "净化与去广告 · 视频详情页",
            route = AppRoute.PURIFY_AD,
            status = boolStatus(state.blockVideoDetailAd),
            featureKey = MiscPrefs.KEY_BLOCK_VIDEO_DETAIL_AD,
            keywords = listOf("视频详细页面广告", "详情页", "暂停广告", "广告"),
        ),
        SearchSettingItem(
            title = "屏蔽 UP 主推荐广告",
            path = "净化与去广告 · 视频详情页",
            route = AppRoute.PURIFY_AD,
            status = boolStatus(state.blockUpAd),
            featureKey = MiscPrefs.KEY_BLOCK_UP_AD,
            keywords = listOf("UP主", "带货", "商品", "橱窗", "广告"),
        ),
        SearchSettingItem(
            title = "屏蔽视频中提及",
            path = "净化与去广告 · 视频详情页",
            route = AppRoute.PURIFY_AD,
            status = boolStatus(state.blockVideoMentions),
            featureKey = MiscPrefs.KEY_BLOCK_VIDEO_MENTIONS,
            keywords = listOf("视频提及", "提及", "详情页"),
        ),
        SearchSettingItem(
            title = "移除视频浮窗",
            path = "净化与去广告 · 视频详情页",
            route = AppRoute.PURIFY_AD,
            status = boolStatus(state.removeVideoOverlay),
            featureKey = MiscPrefs.KEY_REMOVE_VIDEO_OVERLAY,
            keywords = listOf("浮窗", "小窗", "贴片", "投票"),
        ),
        SearchSettingItem(
            title = "屏蔽视频下方推荐",
            path = "净化与去广告 · 视频详情页",
            route = AppRoute.PURIFY_AD,
            status = boolStatus(state.blockVideoRelated),
            featureKey = MiscPrefs.KEY_BLOCK_VIDEO_RELATED,
            keywords = listOf("下方推荐", "相关推荐", "详情页"),
        ),
        // 首页与布局
        SearchSettingItem(
            title = "首页过滤器",
            path = "首页与布局 · 首页",
            route = AppRoute.FILTER_HOME,
            status = boolStatus(state.homeFilter),
            featureKey = MiscPrefs.KEY_HOME_FILTER,
            keywords = listOf("首页", "过滤", "屏蔽", "关键词", "时长", "播放量"),
        ),
        SearchSettingItem(
            title = "净化首页标签",
            path = "首页与布局 · 首页",
            route = AppRoute.CUSTOMIZE_HOME_TAB,
            status = boolStatus(state.purifyHomeTab),
            featureKey = MiscPrefs.KEY_PURIFY_HOME_TAB,
            keywords = listOf("首页", "标签", "顶栏", "直播", "热门", "新征程", "活动"),
        ),
        SearchSettingItem(
            title = "自定义底栏",
            path = "首页与布局 · 导航与页面",
            route = AppRoute.CUSTOMIZE_BOTTOM_BAR,
            status = boolStatus(state.customizeBottomBar),
            featureKey = MiscPrefs.KEY_CUSTOMIZE_BOTTOM_BAR,
            keywords = listOf("底栏", "导航栏", "会员购", "发布", "动态"),
        ),
        SearchSettingItem(
            title = "自定义我的页面",
            path = "首页与布局 · 导航与页面",
            route = AppRoute.CUSTOMIZE_MINE,
            status = boolStatus(state.customizeMine),
            featureKey = MiscPrefs.KEY_CUSTOMIZE_MINE,
            keywords = listOf("我的", "创作中心", "我的服务", "更多服务", "横幅"),
        ),
        SearchSettingItem(
            title = "菜单排版样式（修改我的页面样式）",
            path = "首页与布局 · 自定义我的页面",
            route = AppRoute.CUSTOMIZE_MINE,
            status = mineStyleLabel,
            featureKey = MiscPrefs.KEY_CUSTOMIZE_MINE,
            keywords = listOf("修改我的页面样式", "我的页面样式", "网格", "列表", "我的"),
        ),
        SearchSettingItem(
            title = "净化我的页面红点",
            path = "首页与布局 · 导航与页面",
            route = AppRoute.HOME_LAYOUT,
            status = boolStatus(state.purifyMineRedDot),
            featureKey = MiscPrefs.KEY_PURIFY_MINE_RED_DOT,
            keywords = listOf("红点", "我的"),
        ),
        SearchSettingItem(
            title = "净化用户空间",
            path = "首页与布局 · 导航与页面",
            route = AppRoute.CUSTOMIZE_SPACE,
            status = boolStatus(state.purifySpace),
            featureKey = MiscPrefs.KEY_PURIFY_SPACE,
            keywords = listOf("空间", "个人主页", "充电", "商品", "店铺"),
        ),
        // 搜索、动态与评论
        SearchSettingItem(
            title = "净化搜索页面",
            path = "搜索、动态与评论 · 搜索",
            route = AppRoute.SEARCH_DYN_COMMENT,
            status = boolStatus(state.purifySearch),
            featureKey = MiscPrefs.KEY_PURIFY_SEARCH,
            keywords = listOf("搜索", "热搜", "底纹", "大家都在搜"),
        ),
        SearchSettingItem(
            title = "过滤搜索",
            path = "搜索、动态与评论 · 搜索",
            route = AppRoute.FILTER_SEARCH,
            status = boolStatus(state.filterSearch),
            featureKey = MiscPrefs.KEY_FILTER_SEARCH,
            keywords = listOf("搜索", "过滤", "屏蔽"),
        ),
        SearchSettingItem(
            title = "净化动态",
            path = "搜索、动态与评论 · 动态",
            route = AppRoute.FILTER_DYNAMIC,
            status = boolStatus(state.purifyDynamic),
            featureKey = MiscPrefs.KEY_PURIFY_DYNAMIC,
            keywords = listOf("动态", "话题", "广告"),
        ),
        SearchSettingItem(
            title = "过滤评论",
            path = "搜索、动态与评论 · 评论",
            route = AppRoute.FILTER_COMMENT,
            status = boolStatus(state.filterComment),
            featureKey = MiscPrefs.KEY_FILTER_COMMENT,
            keywords = listOf("评论", "过滤", "等级", "蓝链"),
        ),
        SearchSettingItem(
            title = "自由复制",
            path = "搜索、动态与评论 · 评论与复制",
            route = AppRoute.SEARCH_DYN_COMMENT,
            status = boolStatus(state.copyComment),
            featureKey = MiscPrefs.KEY_COPY_COMMENT,
            keywords = listOf("复制", "评论自由复制", "长按自由复制", "评论", "动态", "简介", "私信", "选字"),
        ),
        SearchSettingItem(
            title = "屏蔽评论引导",
            path = "搜索、动态与评论 · 评论与复制",
            route = AppRoute.SEARCH_DYN_COMMENT,
            status = boolStatus(state.blockCommentGuide),
            featureKey = MiscPrefs.KEY_BLOCK_COMMENT_GUIDE,
            keywords = listOf("评论", "引导"),
        ),
        SearchSettingItem(
            title = "长按保存笔记图片",
            path = "搜索、动态与评论 · 评论与复制",
            route = AppRoute.SEARCH_DYN_COMMENT,
            status = boolStatus(state.saveCommentImage),
            featureKey = MiscPrefs.KEY_SAVE_COMMENT_IMAGE,
            keywords = listOf("笔记图片长按预览保存", "图片", "保存"),
        ),
        // 播放控制
        SearchSettingItem(
            title = "解除播放限制",
            path = "播放控制",
            route = AppRoute.PLAYBACK,
            status = boolStatus(state.playArcConf),
            featureKey = MiscPrefs.KEY_PLAY_ARC_CONF,
            keywords = listOf("后台", "小窗", "投屏", "听视频"),
        ),
        SearchSettingItem(
            title = "替换竖版视频",
            path = "播放控制",
            route = AppRoute.PLAYBACK,
            status = boolStatus(state.replaceStoryVideo),
            featureKey = MiscPrefs.KEY_REPLACE_STORY_VIDEO,
            keywords = listOf("story", "竖屏"),
        ),
        SearchSettingItem(
            title = "禁用长按加速",
            path = "播放控制",
            route = AppRoute.PLAYBACK,
            status = boolStatus(state.forbidPlayerLongClickAccelerate),
            featureKey = MiscPrefs.KEY_FORBID_PLAYER_LONG_CLICK_ACCELERATE,
            keywords = listOf("禁用播放器长按加速", "长按", "倍速"),
        ),
        SearchSettingItem(
            title = "默认播放速度",
            path = "播放控制",
            route = AppRoute.PLAYBACK,
            status = "${"%.1f".format(state.defaultSpeedPercent / 100f)}x",
            featureKey = MiscPrefs.KEY_DEFAULT_SPEED,
            keywords = listOf("视频默认播放速度", "倍速"),
        ),
        SearchSettingItem(
            title = "长按播放速度",
            path = "播放控制",
            route = AppRoute.PLAYBACK,
            status = "${"%.2f".format(state.longPressSpeedPercent / 100f).trimEnd('0').trimEnd('.')}x",
            featureKey = MiscPrefs.KEY_LONG_PRESS_SPEED,
            keywords = listOf("长按倍速", "倍速"),
        ),
        SearchSettingItem(
            title = "自动点赞",
            path = "播放控制",
            route = AppRoute.PLAYBACK,
            status = boolStatus(state.autoLike),
            featureKey = MiscPrefs.KEY_AUTO_LIKE,
            keywords = listOf("点赞", "三连"),
        ),
        SearchSettingItem(
            title = "显示 AV 号",
            path = "播放控制",
            route = AppRoute.PLAYBACK,
            status = boolStatus(state.enableAv),
            featureKey = MiscPrefs.KEY_ENABLE_AV,
            keywords = listOf("AV", "BV"),
        ),
        // 画质与弹幕
        SearchSettingItem(
            title = "半屏清晰度",
            path = "画质与弹幕",
            route = AppRoute.QUALITY_DANMAKU,
            status = halfQualityLabel,
            featureKey = MiscPrefs.KEY_HALF_SCREEN_QUALITY,
            keywords = listOf("视频半屏清晰度", "半屏", "画质", "清晰度"),
        ),
        SearchSettingItem(
            title = "全屏清晰度",
            path = "画质与弹幕",
            route = AppRoute.QUALITY_DANMAKU,
            status = fullQualityLabel,
            featureKey = MiscPrefs.KEY_FULL_SCREEN_QUALITY,
            keywords = listOf("视频全屏清晰度", "全屏", "画质", "清晰度"),
        ),
        SearchSettingItem(
            title = "生成简中字幕",
            path = "画质与弹幕",
            route = AppRoute.QUALITY_DANMAKU,
            status = boolStatus(state.autoGenerateSubtitle),
            featureKey = MiscPrefs.KEY_AUTO_GENERATE_SUBTITLE,
            keywords = listOf("字幕", "繁体", "简中"),
        ),
        SearchSettingItem(
            title = "弹幕屏蔽等级",
            path = "画质与弹幕",
            route = AppRoute.QUALITY_DANMAKU,
            status = if (state.danmakuFilterWeight == 0) "关闭" else "${state.danmakuFilterWeight} 级",
            featureKey = MiscPrefs.KEY_DANMAKU_FILTER_WEIGHT,
            keywords = listOf("弹幕", "屏蔽"),
        ),
        SearchSettingItem(
            title = "过滤渐变色弹幕",
            path = "画质与弹幕",
            route = AppRoute.QUALITY_DANMAKU,
            status = boolStatus(state.disableVipDmColorful),
            featureKey = MiscPrefs.KEY_DISABLE_VIP_DM_COLORFUL,
            keywords = listOf("弹幕", "大会员"),
        ),
        // 直播间
        SearchSettingItem(
            title = "旧版直播间样式",
            path = "直播间",
            route = AppRoute.LIVE,
            status = boolStatus(state.revertLiveRoomFeed),
            featureKey = MiscPrefs.KEY_REVERT_LIVE_ROOM_FEED,
            keywords = listOf("强制旧版直播间样式", "直播"),
        ),
        SearchSettingItem(
            title = "禁止滑动切房间",
            path = "直播间",
            route = AppRoute.LIVE,
            status = boolStatus(state.forbidSwitchLiveRoom),
            featureKey = MiscPrefs.KEY_FORBID_SWITCH_LIVE_ROOM,
            keywords = listOf("禁止滑动切换直播间", "直播"),
        ),
        SearchSettingItem(
            title = "双击改为暂停",
            path = "直播间",
            route = AppRoute.LIVE,
            status = boolStatus(state.disableLiveRoomDoubleClick),
            featureKey = MiscPrefs.KEY_DISABLE_LIVE_ROOM_DOUBLE_CLICK,
            keywords = listOf("禁用直播间双击点赞", "直播", "双击"),
        ),
        SearchSettingItem(
            title = "直播清晰度",
            path = "直播间",
            route = AppRoute.LIVE,
            status = liveQualityLabel,
            featureKey = MiscPrefs.KEY_LIVE_QUALITY,
            keywords = listOf("直播", "画质", "清晰度"),
        ),
        // 分享与系统
        SearchSettingItem(
            title = "关闭青少年弹窗",
            path = "分享与系统",
            route = AppRoute.SHARE_SYSTEM,
            status = boolStatus(state.teenagersModeDialog),
            featureKey = MiscPrefs.KEY_TEENAGERS_MODE_DIALOG,
            keywords = listOf("青少年", "弹窗"),
        ),
        SearchSettingItem(
            title = "去除小程序分享",
            path = "分享与系统",
            route = AppRoute.SHARE_SYSTEM,
            status = boolStatus(state.miniProgram),
            featureKey = MiscPrefs.KEY_MINI_PROGRAM,
            keywords = listOf("去你大爷的小程序", "小程序", "分享"),
        ),
        SearchSettingItem(
            title = "净化分享链接",
            path = "分享与系统",
            route = AppRoute.SHARE_SYSTEM,
            status = boolStatus(state.purifyShare),
            featureKey = MiscPrefs.KEY_PURIFY_SHARE,
            keywords = listOf("净化分享", "短链", "分享"),
        ),
        SearchSettingItem(
            title = "自定义链接",
            path = "分享与系统",
            route = AppRoute.SHARE_SYSTEM,
            keywords = listOf("开启自定义链接", "bilibili://", "链接"),
            onCustomClick = onOpenCustomLink,
        ),
        SearchSettingItem(
            title = "外部浏览器打开",
            path = "分享与系统",
            route = AppRoute.SHARE_SYSTEM,
            status = boolStatus(state.forceBrowser),
            featureKey = MiscPrefs.KEY_FORCE_BROWSER,
            keywords = listOf("在外部浏览器打开链接", "浏览器"),
        ),
        SearchSettingItem(
            title = "自定义同时缓存数",
            path = "分享与系统",
            route = AppRoute.SHARE_SYSTEM,
            status = boolStatus(state.customDownloadThread),
            featureKey = MiscPrefs.KEY_CUSTOM_DOWNLOAD_THREAD,
            keywords = listOf("缓存", "下载", "线程"),
        ),
        SearchSettingItem(
            title = "修复 UP 主空间",
            path = "分享与系统",
            route = AppRoute.SHARE_SYSTEM,
            status = boolStatus(state.fixSpace),
            featureKey = MiscPrefs.KEY_FIX_SPACE,
            keywords = listOf("空间"),
        ),
        SearchSettingItem(
            title = "禁止检查更新",
            path = "分享与系统",
            route = AppRoute.SHARE_SYSTEM,
            status = boolStatus(state.blockUpdate),
            featureKey = MiscPrefs.KEY_BLOCK_UPDATE,
            keywords = listOf("禁止 App 检查更新", "更新"),
        ),
        SearchSettingItem(
            title = "禁止首页自动刷新",
            path = "分享与系统",
            route = AppRoute.SHARE_SYSTEM,
            status = boolStatus(state.disableAutoRefresh),
            featureKey = MiscPrefs.KEY_DISABLE_AUTO_REFRESH,
            keywords = listOf("首页", "刷新"),
        ),
        SearchSettingItem(
            title = "推荐封面比例",
            path = "分享与系统",
            route = AppRoute.SHARE_SYSTEM,
            status = coverRatioLabel,
            featureKey = MiscPrefs.KEY_PEGASUS_COVER_RATIO,
            keywords = listOf("封面", "首页", "比例"),
        ),
        SearchSettingItem(
            title = "伪装非多窗口模式",
            path = "分享与系统",
            route = AppRoute.SHARE_SYSTEM,
            status = boolStatus(state.fakeNonMultiWindow),
            featureKey = MiscPrefs.KEY_FAKE_NON_MULTIWINDOW,
            keywords = listOf("伪装处于非多窗口模式", "多窗口", "分屏"),
        ),
        // 模块与外观
        SearchSettingItem(
            title = "模块状态与日志",
            path = "模块状态",
            route = AppRoute.MODULE_STATUS,
            keywords = listOf("状态", "日志", "Dex", "缓存", "LSPosed"),
        ),
        SearchSettingItem(
            title = "界面风格",
            path = "外观与关于",
            route = AppRoute.APPEARANCE,
            status = MiscPrefs.UI_STYLES[state.uiStyle.coerceIn(0, MiscPrefs.UI_STYLES.lastIndex)],
            keywords = listOf("Miuix", "Material", "MD3", "HyperOS", "风格", "外观"),
        ),
        SearchSettingItem(
            title = "配色模式",
            path = "外观与关于",
            route = AppRoute.APPEARANCE,
            status = themeLabel,
            keywords = listOf("主题", "深色", "浅色", "莫奈", "外观"),
        ),
        SearchSettingItem(
            title = "关于与开源鸣谢（BiliRoaming）",
            path = "外观与关于",
            route = AppRoute.APPEARANCE,
            status = "v${BuildConfig.VERSION_NAME}",
            keywords = listOf("关于", "鸣谢", "BiliRoaming", "版本", "GitHub"),
        ),
        SearchSettingItem(
            title = "检查更新",
            path = "外观与关于",
            route = AppRoute.APPEARANCE,
            keywords = listOf("哔哩工坊更新", "BiliCraft", "升级", "版本", "GitHub"),
        ),
    )

    val trimmed = query.trim()
    val matchedItems = if (trimmed.isEmpty()) {
        allItems
    } else {
        allItems.filter { item ->
            val issue = item.featureKey?.let { health.issueOf(it) }
            val issueHit = issue != null && (
                (if (issue.level >= 2) "未匹配" else "部分匹配").contains(trimmed, ignoreCase = true) ||
                    issue.reason.contains(trimmed, ignoreCase = true) ||
                    "不兼容".contains(trimmed, ignoreCase = true)
                )
            issueHit ||
                item.title.contains(trimmed, ignoreCase = true) ||
                item.path.contains(trimmed, ignoreCase = true) ||
                item.keywords.any { it.contains(trimmed, ignoreCase = true) }
        }
    }

    SubPageScaffold(title = "搜索", onBack = onBack) { innerPadding, nestedMod ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(nestedMod),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
        ) {
            item(key = "search_input") {
                TextField(
                    value = query,
                    onValueChange = onQueryChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    label = "搜索功能并跳转设置页",
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                    leadingIcon = {
                        Icon(
                            imageVector = MiuixIcons.Regular.Search,
                            contentDescription = null,
                            modifier = Modifier
                                .padding(start = 12.dp, end = 6.dp)
                                .size(18.dp),
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(
                                onClick = { onQueryChange("") },
                                modifier = Modifier.padding(end = 4.dp),
                            ) {
                                Icon(
                                    imageVector = MiuixIcons.Basic.SearchCleanup,
                                    contentDescription = "清空",
                                    modifier = Modifier.size(18.dp),
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    },
                )
                Spacer(modifier = Modifier.height(12.dp))
            }

            item(key = "search_results") {
                if (matchedItems.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "无匹配结果",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                } else {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                    ) {
                        matchedItems.forEach { item ->
                            CompatArrowPreference(
                                title = item.title,
                                summary = item.path,
                                featureKey = item.featureKey,
                                endActions = {
                                    if (!item.status.isNullOrEmpty()) {
                                        MutedEndText(item.status)
                                    }
                                },
                                onClick = {
                                    if (item.onCustomClick != null) {
                                        item.onCustomClick.invoke()
                                    } else {
                                        onNavigate(item.route)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

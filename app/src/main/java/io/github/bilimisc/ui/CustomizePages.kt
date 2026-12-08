package io.github.bilimisc.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import io.github.bilimisc.config.CatalogProvider
import io.github.bilimisc.config.MiscConfigState
import io.github.bilimisc.config.MiscPrefs
import io.github.bilimisc.ui.adaptive.ArrowPreference
import io.github.bilimisc.ui.adaptive.ButtonDefaults
import io.github.bilimisc.ui.adaptive.Card
import io.github.bilimisc.ui.adaptive.SmallTitle
import io.github.bilimisc.ui.adaptive.SwitchPreference
import io.github.bilimisc.ui.adaptive.TextButton
import io.github.bilimisc.ui.adaptive.TextField
import io.github.bilimisc.ui.adaptive.WindowDialog
import io.github.bilimisc.ui.adaptive.WindowDropdownPreference

/* ---------- Dedicated Granular Miuix Customization Sub-pages ---------- */

@Composable
internal fun CustomizeMineSubPage(
    store: MiscPrefsStore,
    state: MiscConfigState,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val liveSections = remember { CatalogProvider.loadMineSections(context) }
    val hidden = state.hiddenMineSectionSet
    var showAddCustomDialog by rememberSaveable { mutableStateOf(false) }

    fun setVisible(itemKey: String, visible: Boolean) {
        val next = if (visible) hidden - itemKey else hidden + itemKey
        store.setString(MiscPrefs.KEY_HIDDEN_MINE_SECTIONS, next.joinToString(","))
    }

    fun mergeItems(sectionNames: Set<String>, defaults: List<String>): List<String> {
        val discovered = liveSections
            .filter { it.title in sectionNames }
            .flatMap { it.items }
        return (defaults + discovered).distinct()
    }

    val quickItems = remember(liveSections) {
        mergeItems(setOf("常用功能", ""), MiscPrefs.MINE_QUICK_OPTIONS)
    }
    val creatorItems = remember(liveSections) {
        mergeItems(setOf("创作中心"), MiscPrefs.MINE_CREATOR_OPTIONS)
    }
    val serviceItems = remember(liveSections) {
        mergeItems(setOf("我的服务", "推荐服务"), MiscPrefs.MINE_SERVICE_OPTIONS)
            .filter { it != "创作中心" && it != "游戏中心" }
    }
    val moreItems = remember(liveSections) {
        mergeItems(setOf("更多服务"), MiscPrefs.MINE_MORE_OPTIONS)
    }
    val knownSet = remember(quickItems, creatorItems, serviceItems, moreItems) {
        (MiscPrefs.MINE_TOP_CARD_OPTIONS + quickItems + creatorItems + serviceItems + moreItems +
            listOf("我的服务", "推荐服务", "更多服务", "创作中心", "游戏中心", "活动横幅")).toSet()
    }
    val extraCustomHidden = hidden.filter { it !in knownSet }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val (pinEnabled, togglePin) = rememberFloatingPreviewPinned()
    val scrolledPastPreview by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex >= 1) {
                true
            } else {
                val firstSize = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0
                firstSize > 0 && listState.firstVisibleItemScrollOffset > (firstSize * 0.48f).roundToInt()
            }
        }
    }
    val showFloatingPreview = pinEnabled && scrolledPastPreview
    val inlinePreviewAlpha by animateFloatAsState(
        targetValue = if (showFloatingPreview) 0f else 1f,
        animationSpec = tween(180),
        label = "mineInlinePreviewAlpha",
    )

    SubPageScaffold(title = "自定义我的页面", onBack = onBack) { innerPadding, nestedMod ->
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
            item(key = "mine_preview") {
                Box(modifier = Modifier.graphicsLayer { alpha = inlinePreviewAlpha }) {
                    MinePagePreviewCard(
                        state = state,
                        quickItems = quickItems,
                        creatorItems = creatorItems,
                        serviceItems = serviceItems,
                        moreItems = moreItems,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            item(key = "mine_master") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    SwitchPreference(
                        title = "启用自定义我的页面",
                        summary = "开启显示，关闭即隐藏对应项",
                        checked = state.customizeMine,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_CUSTOMIZE_MINE, it) },
                    )
                    WindowDropdownPreference(
                        title = "菜单排版样式",
                        summary = "切换各服务区的网格与列表显示",
                        items = MiscPrefs.MINE_MENU_STYLES,
                        selectedIndex = state.mineMenuStyle,
                        onSelectedIndexChange = { store.setInt(MiscPrefs.KEY_MINE_MENU_STYLE, it) },
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TextButton(
                        text = "全部显示",
                        onClick = {
                            store.setBoolean(MiscPrefs.KEY_CUSTOMIZE_MINE, true)
                            store.setString(MiscPrefs.KEY_HIDDEN_MINE_SECTIONS, "")
                        },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = "一键精简",
                        onClick = {
                            store.setBoolean(MiscPrefs.KEY_CUSTOMIZE_MINE, true)
                            store.setString(
                                MiscPrefs.KEY_HIDDEN_MINE_SECTIONS,
                                MiscPrefs.MINE_MINIMAL_PRESET.joinToString(","),
                            )
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }

            item(key = "mine_top_cards") {
                Spacer(modifier = Modifier.height(8.dp))
                SmallTitle(text = "横幅卡片")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    MiscPrefs.MINE_TOP_CARD_OPTIONS.forEach { item ->
                        val visible = item !in hidden &&
                            !(item == "活动与答题横幅" && "活动横幅" in hidden)
                        SwitchPreference(
                            title = item,
                            summary = if (item == "创作发布横幅") "仅隐藏投稿引导横幅，不影响创作中心" else null,
                            checked = visible,
                            enabled = state.customizeMine,
                            onCheckedChange = { show ->
                                var next = if (show) hidden - item else hidden + item
                                if (item == "活动与答题横幅" && show) next = next - "活动横幅"
                                store.setString(MiscPrefs.KEY_HIDDEN_MINE_SECTIONS, next.joinToString(","))
                            },
                        )
                    }
                }
            }

            item(key = "mine_quick") {
                Spacer(modifier = Modifier.height(8.dp))
                SmallTitle(text = "常用功能")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    quickItems.forEach { item ->
                        SwitchPreference(
                            title = item,
                            checked = item !in hidden,
                            enabled = state.customizeMine,
                            onCheckedChange = { setVisible(item, it) },
                        )
                    }
                }
            }

            item(key = "mine_creator") {
                Spacer(modifier = Modifier.height(8.dp))
                SmallTitle(text = "创作中心")
                val hideWholeCreator = "创作中心" in hidden
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    SwitchPreference(
                        title = "显示「创作中心」整组",
                        checked = !hideWholeCreator,
                        enabled = state.customizeMine,
                        onCheckedChange = { show -> setVisible("创作中心", show) },
                    )
                    if (!hideWholeCreator) {
                        creatorItems.filter { it != "创作中心" }.forEach { item ->
                            SwitchPreference(
                                title = item,
                                checked = item !in hidden,
                                enabled = state.customizeMine,
                                onCheckedChange = { setVisible(item, it) },
                            )
                        }
                    }
                }
            }

            item(key = "mine_game_center") {
                Spacer(modifier = Modifier.height(8.dp))
                SmallTitle(text = "游戏中心")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    SwitchPreference(
                        title = "显示「游戏中心」整组",
                        summary = if (state.purifyGameCenter) "已由「净化游戏中心」全局隐藏" else null,
                        checked = !state.purifyGameCenter && "游戏中心" !in hidden,
                        enabled = state.customizeMine && !state.purifyGameCenter,
                        onCheckedChange = { show -> setVisible("游戏中心", show) },
                    )
                }
            }

            item(key = "mine_services") {
                Spacer(modifier = Modifier.height(8.dp))
                SmallTitle(text = "我的服务")
                val hideWholeServices = "我的服务" in hidden || "推荐服务" in hidden
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    SwitchPreference(
                        title = "显示「我的服务」整组",
                        checked = !hideWholeServices,
                        enabled = state.customizeMine,
                        onCheckedChange = { show ->
                            val next = if (show) {
                                hidden - "我的服务" - "推荐服务"
                            } else {
                                hidden + "我的服务"
                            }
                            store.setString(MiscPrefs.KEY_HIDDEN_MINE_SECTIONS, next.joinToString(","))
                        },
                    )
                    if (!hideWholeServices) {
                        serviceItems.forEach { item ->
                            SwitchPreference(
                                title = item,
                                checked = item !in hidden,
                                enabled = state.customizeMine,
                                onCheckedChange = { setVisible(item, it) },
                            )
                        }
                    }
                }
            }

            item(key = "mine_more") {
                Spacer(modifier = Modifier.height(8.dp))
                SmallTitle(text = "更多服务")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    moreItems.forEach { item ->
                        SwitchPreference(
                            title = item,
                            checked = item !in hidden,
                            enabled = state.customizeMine,
                            onCheckedChange = { setVisible(item, it) },
                        )
                    }
                }
            }

            item(key = "mine_custom_hidden") {
                Spacer(modifier = Modifier.height(8.dp))
                SmallTitle(text = "自定义屏蔽项")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    extraCustomHidden.forEach { customName ->
                        SwitchPreference(
                            title = customName,
                            checked = false,
                            enabled = state.customizeMine,
                            onCheckedChange = { show ->
                                if (show) setVisible(customName, true)
                            },
                        )
                    }
                    ArrowPreference(
                        title = "添加自定义屏蔽名称",
                        enabled = state.customizeMine,
                        onClick = { showAddCustomDialog = true },
                    )
                }
            }
        }
            FloatingPreviewOverlay(
                visible = showFloatingPreview,
                topPadding = innerPadding.calculateTopPadding(),
                title = "我的预览",
                pipWidth = 156.dp,
                sourceWidth = 344.dp,
                onTogglePin = togglePin,
                onTapExpand = { scope.launch { listState.animateScrollToItem(0) } },
            ) {
                MinePagePreviewCard(
                    state = state,
                    quickItems = quickItems,
                    creatorItems = creatorItems,
                    serviceItems = serviceItems,
                    moreItems = moreItems,
                    embeddedInPip = true,
                )
            }
        }
    }

    AddCustomNameDialog(
        show = showAddCustomDialog,
        title = "添加隐藏项",
        placeholder = "输入图标或区块名称，逗号分隔",
        onDismiss = { showAddCustomDialog = false },
        onAdd = { tokens ->
            val next = hidden + tokens
            store.setString(MiscPrefs.KEY_HIDDEN_MINE_SECTIONS, next.joinToString(","))
        },
    )
}

@Composable
internal fun CustomizeHomeTabSubPage(
    store: MiscPrefsStore,
    state: MiscConfigState,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val liveTopTabs = remember { CatalogProvider.loadStringList(context, CatalogProvider.KEY_HOME_TABS) }
    val liveTopRight = remember { CatalogProvider.loadStringList(context, CatalogProvider.KEY_HOME_TOP_RIGHT) }
    val hidden = state.hiddenHomeTabSet
    var showAddCustomDialog by rememberSaveable { mutableStateOf(false) }

    fun setVisible(item: String, visible: Boolean) {
        val next = if (visible) hidden - item else hidden + item
        store.setString(MiscPrefs.KEY_HIDDEN_HOME_TABS, next.joinToString(","))
    }

    val topTabs = remember(liveTopTabs) {
        val normalizedLive = liveTopTabs.filter { it != "推荐" }.map { if (it == "动画") "追番" else it }
        (MiscPrefs.HOME_TAB_OPTIONS + normalizedLive).distinct()
    }
    val topRightItems = remember(liveTopRight) {
        (MiscPrefs.HOME_TOP_RIGHT_OPTIONS + liveTopRight).distinct()
    }
    val known = remember(topTabs, topRightItems) { (topTabs + topRightItems).toSet() }
    val customHidden = hidden.filter { it !in known }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val (pinEnabled, togglePin) = rememberFloatingPreviewPinned()
    val scrolledPastPreview by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex >= 1) {
                true
            } else {
                val firstSize = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0
                firstSize > 0 && listState.firstVisibleItemScrollOffset > (firstSize * 0.48f).roundToInt()
            }
        }
    }
    val showFloatingPreview = pinEnabled && scrolledPastPreview
    val inlinePreviewAlpha by animateFloatAsState(
        targetValue = if (showFloatingPreview) 0f else 1f,
        animationSpec = tween(180),
        label = "homeTabInlinePreviewAlpha",
    )

    SubPageScaffold(title = "净化首页标签", onBack = onBack) { innerPadding, nestedMod ->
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
            item(key = "home_tab_preview") {
                Box(modifier = Modifier.graphicsLayer { alpha = inlinePreviewAlpha }) {
                    HomeTabPreviewCard(state = state)
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            item(key = "home_tab_master") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    SwitchPreference(
                        title = "启用净化首页标签",
                        summary = "推荐页默认保留，关闭即隐藏",
                        checked = state.purifyHomeTab,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_PURIFY_HOME_TAB, it) },
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TextButton(
                        text = "全部显示",
                        onClick = {
                            store.setBoolean(MiscPrefs.KEY_PURIFY_HOME_TAB, true)
                            store.setString(MiscPrefs.KEY_HIDDEN_HOME_TABS, "")
                        },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = "精简预设",
                        onClick = {
                            store.setBoolean(MiscPrefs.KEY_PURIFY_HOME_TAB, true)
                            store.setString(MiscPrefs.KEY_HIDDEN_HOME_TABS, "直播,新征程,活动,游戏中心")
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }

            item(key = "home_top_tabs") {
                Spacer(modifier = Modifier.height(8.dp))
                SmallTitle(text = "顶部标签")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    topTabs.forEach { tab ->
                        val label = if (tab == "追番") "追番 / 动画" else tab
                        SwitchPreference(
                            title = label,
                            checked = tab !in hidden,
                            enabled = state.purifyHomeTab,
                            onCheckedChange = { setVisible(tab, it) },
                        )
                    }
                }
            }

            item(key = "home_top_right") {
                Spacer(modifier = Modifier.height(8.dp))
                SmallTitle(text = "右上角入口")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    topRightItems.forEach { item ->
                        SwitchPreference(
                            title = item,
                            checked = item !in hidden,
                            enabled = state.purifyHomeTab,
                            onCheckedChange = { setVisible(item, it) },
                        )
                    }
                }
            }

            item(key = "home_tab_custom") {
                Spacer(modifier = Modifier.height(8.dp))
                SmallTitle(text = "自定义隐藏标签")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    customHidden.forEach { name ->
                        SwitchPreference(
                            title = name,
                            checked = false,
                            enabled = state.purifyHomeTab,
                            onCheckedChange = { if (it) setVisible(name, true) },
                        )
                    }
                    ArrowPreference(
                        title = "添加自定义标签名",
                        enabled = state.purifyHomeTab,
                        onClick = { showAddCustomDialog = true },
                    )
                }
            }
        }
            FloatingPreviewOverlay(
                visible = showFloatingPreview,
                topPadding = innerPadding.calculateTopPadding(),
                title = "顶栏预览",
                pipWidth = 196.dp,
                sourceWidth = 344.dp,
                onTogglePin = togglePin,
                onTapExpand = { scope.launch { listState.animateScrollToItem(0) } },
            ) {
                HomeTabPreviewCard(state = state, embeddedInPip = true)
            }
        }
    }

    AddCustomNameDialog(
        show = showAddCustomDialog,
        title = "添加隐藏标签",
        placeholder = "例如：双十二, 拜年纪",
        onDismiss = { showAddCustomDialog = false },
        onAdd = { tokens ->
            val next = hidden + tokens
            store.setString(MiscPrefs.KEY_HIDDEN_HOME_TABS, next.joinToString(","))
        },
    )
}

@Composable
internal fun CustomizeBottomBarSubPage(
    store: MiscPrefsStore,
    state: MiscConfigState,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val liveBottom = remember { CatalogProvider.loadStringList(context, CatalogProvider.KEY_BOTTOM_TABS) }
    val hidden = state.hiddenBottomTabSet

    fun setVisible(item: String, visible: Boolean) {
        val next = if (visible) hidden - item else hidden + item
        store.setString(MiscPrefs.KEY_HIDDEN_BOTTOM_TABS, next.joinToString(","))
    }

    val bottomItems = remember(liveBottom) {
        val normalized = liveBottom
            .filter { it != "首页" && it != "我的" }
            .map { if (it == "关注") "动态" else it }
        (MiscPrefs.BOTTOM_TAB_OPTIONS + normalized).distinct()
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val (pinEnabled, togglePin) = rememberFloatingPreviewPinned()
    val scrolledPastPreview by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex >= 1) {
                true
            } else {
                val firstSize = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0
                firstSize > 0 && listState.firstVisibleItemScrollOffset > (firstSize * 0.48f).roundToInt()
            }
        }
    }
    val showFloatingPreview = pinEnabled && scrolledPastPreview
    val inlinePreviewAlpha by animateFloatAsState(
        targetValue = if (showFloatingPreview) 0f else 1f,
        animationSpec = tween(180),
        label = "bottomBarInlinePreviewAlpha",
    )

    SubPageScaffold(title = "自定义底栏", onBack = onBack) { innerPadding, nestedMod ->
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
            item(key = "bottom_preview") {
                Box(modifier = Modifier.graphicsLayer { alpha = inlinePreviewAlpha }) {
                    BottomBarPreviewCard(state = state)
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            item(key = "bottom_master") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    SwitchPreference(
                        title = "启用自定义底栏",
                        summary = "首页与我的默认保留，关闭即隐藏",
                        checked = state.customizeBottomBar,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_CUSTOMIZE_BOTTOM_BAR, it) },
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TextButton(
                        text = "全部显示",
                        onClick = {
                            store.setBoolean(MiscPrefs.KEY_CUSTOMIZE_BOTTOM_BAR, true)
                            store.setString(MiscPrefs.KEY_HIDDEN_BOTTOM_TABS, "")
                        },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = "三栏精简",
                        onClick = {
                            store.setBoolean(MiscPrefs.KEY_CUSTOMIZE_BOTTOM_BAR, true)
                            store.setString(MiscPrefs.KEY_HIDDEN_BOTTOM_TABS, "发布,会员购")
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }

            item(key = "bottom_items") {
                Spacer(modifier = Modifier.height(8.dp))
                SmallTitle(text = "底栏项目")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    bottomItems.forEach { item ->
                        val label = when (item) {
                            "动态" -> "动态 / 关注"
                            "发布" -> "发布（底部 +）"
                            else -> item
                        }
                        SwitchPreference(
                            title = label,
                            checked = item !in hidden,
                            enabled = state.customizeBottomBar,
                            onCheckedChange = { setVisible(item, it) },
                        )
                    }
                }
            }
        }
            FloatingPreviewOverlay(
                visible = showFloatingPreview,
                topPadding = innerPadding.calculateTopPadding(),
                title = "底栏预览",
                pipWidth = 196.dp,
                sourceWidth = 344.dp,
                onTogglePin = togglePin,
                onTapExpand = { scope.launch { listState.animateScrollToItem(0) } },
            ) {
                BottomBarPreviewCard(state = state, embeddedInPip = true)
            }
        }
    }
}

@Composable
internal fun CustomizeSpaceSubPage(
    store: MiscPrefsStore,
    state: MiscConfigState,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val liveTabs = remember { CatalogProvider.loadStringList(context, CatalogProvider.KEY_SPACE_TABS) }
    val hidden = state.hiddenSpaceTabSet

    fun setVisible(item: String, visible: Boolean) {
        val next = if (visible) hidden - item else hidden + item
        store.setString(MiscPrefs.KEY_HIDDEN_SPACE_TABS, next.joinToString(","))
    }

    val spaceItems = remember(liveTabs) {
        val filteredLive = liveTabs.filter { it !in setOf("主页", "动态", "投稿", "合集和视频列表") }
        (MiscPrefs.SPACE_TAB_OPTIONS + filteredLive).distinct()
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val (pinEnabled, togglePin) = rememberFloatingPreviewPinned()
    val scrolledPastPreview by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex >= 1) {
                true
            } else {
                val firstSize = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0
                firstSize > 0 && listState.firstVisibleItemScrollOffset > (firstSize * 0.48f).roundToInt()
            }
        }
    }
    val showFloatingPreview = pinEnabled && scrolledPastPreview
    val inlinePreviewAlpha by animateFloatAsState(
        targetValue = if (showFloatingPreview) 0f else 1f,
        animationSpec = tween(180),
        label = "spaceInlinePreviewAlpha",
    )

    SubPageScaffold(title = "净化用户空间", onBack = onBack) { innerPadding, nestedMod ->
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
                item(key = "space_preview") {
                    Box(modifier = Modifier.graphicsLayer { alpha = inlinePreviewAlpha }) {
                        SpacePreviewCard(
                            state = state,
                            spaceItems = spaceItems,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }

                item(key = "space_master") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                    ) {
                        SwitchPreference(
                            title = "启用净化用户空间",
                            summary = "同时移除空间推广与商业广告",
                            checked = state.purifySpace,
                            onCheckedChange = { store.setBoolean(MiscPrefs.KEY_PURIFY_SPACE, it) },
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TextButton(
                            text = "全部显示",
                            onClick = {
                                store.setBoolean(MiscPrefs.KEY_PURIFY_SPACE, true)
                                store.setString(MiscPrefs.KEY_HIDDEN_SPACE_TABS, "")
                            },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = "精简预设",
                            onClick = {
                                store.setBoolean(MiscPrefs.KEY_PURIFY_SPACE, true)
                                store.setString(MiscPrefs.KEY_HIDDEN_SPACE_TABS, "商品,店铺,充电,装扮,活动")
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                }

                item(key = "space_items") {
                    Spacer(modifier = Modifier.height(8.dp))
                    SmallTitle(text = "空间标签与模块")
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                    ) {
                        spaceItems.forEach { item ->
                            SwitchPreference(
                                title = item,
                                checked = item !in hidden,
                                enabled = state.purifySpace,
                                onCheckedChange = { setVisible(item, it) },
                            )
                        }
                    }
                }
            }
            FloatingPreviewOverlay(
                visible = showFloatingPreview,
                topPadding = innerPadding.calculateTopPadding(),
                title = "空间预览",
                pipWidth = 172.dp,
                sourceWidth = 344.dp,
                onTogglePin = togglePin,
                onTapExpand = { scope.launch { listState.animateScrollToItem(0) } },
            ) {
                SpacePreviewCard(
                    state = state,
                    spaceItems = spaceItems,
                    embeddedInPip = true,
                )
            }
        }
    }
}

@Composable
private fun AddCustomNameDialog(
    show: Boolean,
    title: String,
    placeholder: String,
    onDismiss: () -> Unit,
    onAdd: (List<String>) -> Unit,
) {
    var input by remember(show) { mutableStateOf("") }
    WindowDialog(
        show = show,
        title = title,
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            TextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.fillMaxWidth(),
                label = placeholder,
                useLabelAsPlaceholder = true,
                singleLine = true,
            )
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(
                    text = "取消",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "添加",
                    onClick = {
                        val tokens = MiscPrefs.parseTokens(input)
                        if (tokens.isNotEmpty()) onAdd(tokens)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}

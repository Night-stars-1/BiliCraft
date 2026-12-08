package io.github.bilimisc.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.bilimisc.config.MiscConfigState
import io.github.bilimisc.config.MiscPrefs
import io.github.bilimisc.ui.adaptive.ArrowPreference
import io.github.bilimisc.ui.adaptive.BasicComponent
import io.github.bilimisc.ui.adaptive.ButtonDefaults
import io.github.bilimisc.ui.adaptive.Card
import io.github.bilimisc.ui.adaptive.SliderPreference
import io.github.bilimisc.ui.adaptive.SmallTitle
import io.github.bilimisc.ui.adaptive.SwitchPreference
import io.github.bilimisc.ui.adaptive.TextButton
import io.github.bilimisc.ui.adaptive.TextField
import io.github.bilimisc.ui.adaptive.WindowDialog
import io.github.bilimisc.ui.adaptive.WindowDropdownPreference
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

private val MIN_DURATION_OPTIONS = listOf(
    "不限" to 0,
    "15 秒" to 15,
    "30 秒" to 30,
    "1 分钟" to 60,
    "3 分钟" to 180,
    "5 分钟" to 300,
    "10 分钟" to 600,
)

private val MAX_DURATION_OPTIONS = listOf(
    "不限" to 0,
    "1 分钟" to 60,
    "5 分钟" to 300,
    "10 分钟" to 600,
    "30 分钟" to 1800,
    "1 小时" to 3600,
)

private val MIN_PLAY_OPTIONS = listOf(
    "不限" to 0,
    "1 千" to 1_000,
    "5 千" to 5_000,
    "1 万" to 10_000,
    "5 万" to 50_000,
    "10 万" to 100_000,
)

/* ---------- 1. Home Filter Sub-page ---------- */

@Composable
internal fun HomeFilterSubPage(
    store: MiscPrefsStore,
    state: MiscConfigState,
    onBack: () -> Unit,
) {
    var addDialogMode by rememberSaveable { mutableStateOf("") } // "kw" | "up" | "uid"
    var editingRule by rememberSaveable { mutableStateOf<String?>(null) }
    val keywords = remember(state.homeFilterKeywords) { MiscPrefs.parseTokens(state.homeFilterKeywords) }
    val ups = remember(state.homeFilterUps) { MiscPrefs.parseTokens(state.homeFilterUps) }
    val uids = remember(state.homeFilterUids) { MiscPrefs.parseTokens(state.homeFilterUids) }

    SubPageScaffold(title = "首页过滤器", onBack = onBack) { innerPadding, nestedMod ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(nestedMod),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
        ) {
            item(key = "home_filter_master") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    SwitchPreference(
                        title = "启用首页过滤器",
                        checked = state.homeFilter,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_HOME_FILTER, it) },
                    )
                }
            }

            item(key = "home_filter_thresholds") {
                Spacer(modifier = Modifier.height(8.dp))
                SmallTitle(text = "时长与播放量")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    val minDurIdx = MIN_DURATION_OPTIONS.indexOfFirst { it.second == state.homeFilterMinDuration }
                        .takeIf { it >= 0 } ?: 0
                    WindowDropdownPreference(
                        title = "最短视频时长",
                        items = MIN_DURATION_OPTIONS.map { it.first },
                        selectedIndex = minDurIdx,
                        enabled = state.homeFilter,
                        onSelectedIndexChange = { idx ->
                            store.setInt(MiscPrefs.KEY_HOME_FILTER_MIN_DURATION, MIN_DURATION_OPTIONS[idx].second)
                        },
                    )
                    val maxDurIdx = MAX_DURATION_OPTIONS.indexOfFirst { it.second == state.homeFilterMaxDuration }
                        .takeIf { it >= 0 } ?: 0
                    WindowDropdownPreference(
                        title = "最长视频时长",
                        items = MAX_DURATION_OPTIONS.map { it.first },
                        selectedIndex = maxDurIdx,
                        enabled = state.homeFilter,
                        onSelectedIndexChange = { idx ->
                            store.setInt(MiscPrefs.KEY_HOME_FILTER_MAX_DURATION, MAX_DURATION_OPTIONS[idx].second)
                        },
                    )
                    val minPlayIdx = MIN_PLAY_OPTIONS.indexOfFirst { it.second == state.homeFilterMinPlay }
                        .takeIf { it >= 0 } ?: 0
                    WindowDropdownPreference(
                        title = "最低播放量",
                        items = MIN_PLAY_OPTIONS.map { it.first },
                        selectedIndex = minPlayIdx,
                        enabled = state.homeFilter,
                        onSelectedIndexChange = { idx ->
                            store.setInt(MiscPrefs.KEY_HOME_FILTER_MIN_PLAY, MIN_PLAY_OPTIONS[idx].second)
                        },
                    )
                }
            }

            item(key = "home_filter_keywords") {
                RuleListSection(
                    title = "标题关键词",
                    rules = keywords,
                    addLabel = "添加关键词",
                    enabled = state.homeFilter,
                    onRemove = { target ->
                        store.setString(
                            MiscPrefs.KEY_HOME_FILTER_KEYWORDS,
                            keywords.filterNot { it == target }.joinToString(","),
                        )
                    },
                    onClickRule = { existing ->
                        editingRule = existing
                        addDialogMode = "kw"
                    },
                    onClickAdd = {
                        editingRule = null
                        addDialogMode = "kw"
                    },
                )
            }

            item(key = "home_filter_ups") {
                RuleListSection(
                    title = "屏蔽 UP 主",
                    rules = ups,
                    addLabel = "添加 UP 主名称",
                    enabled = state.homeFilter,
                    onRemove = { target ->
                        store.setString(
                            MiscPrefs.KEY_HOME_FILTER_UPS,
                            ups.filterNot { it == target }.joinToString(","),
                        )
                    },
                    onClickAdd = { addDialogMode = "up" },
                )
            }

            item(key = "home_filter_uids") {
                RuleListSection(
                    title = "屏蔽 UID",
                    rules = uids,
                    addLabel = "添加 UID",
                    enabled = state.homeFilter,
                    onRemove = { target ->
                        store.setString(
                            MiscPrefs.KEY_HOME_FILTER_UIDS,
                            uids.filterNot { it == target }.joinToString(","),
                        )
                    },
                    onClickAdd = { addDialogMode = "uid" },
                )
            }
        }
    }

    AddFilterRuleDialog(
        show = addDialogMode == "kw",
        title = if (editingRule != null) "编辑/测试标题关键词" else "添加标题关键词",
        placeholder = "输入要屏蔽的词语",
        allowRegex = true,
        numericOnly = false,
        initialRule = editingRule,
        onDismiss = {
            addDialogMode = ""
            editingRule = null
        },
        onConfirm = { newRule ->
            val base = editingRule?.let { old -> keywords.filterNot { it == old } } ?: keywords
            val next = (base + newRule).distinct()
            store.setString(MiscPrefs.KEY_HOME_FILTER_KEYWORDS, next.joinToString(","))
        },
    )
    AddFilterRuleDialog(
        show = addDialogMode == "up",
        title = "添加屏蔽 UP 主",
        placeholder = "输入 UP 主名称",
        allowRegex = false,
        numericOnly = false,
        onDismiss = { addDialogMode = "" },
        onConfirm = { newRule ->
            val next = (ups + newRule).distinct()
            store.setString(MiscPrefs.KEY_HOME_FILTER_UPS, next.joinToString(","))
        },
    )
    AddFilterRuleDialog(
        show = addDialogMode == "uid",
        title = "添加屏蔽 UID",
        placeholder = "输入数字 UID",
        allowRegex = false,
        numericOnly = true,
        onDismiss = { addDialogMode = "" },
        onConfirm = { newRule ->
            val next = (uids + newRule).distinct()
            store.setString(MiscPrefs.KEY_HOME_FILTER_UIDS, next.joinToString(","))
        },
    )
}

/* ---------- 2. Search Filter Sub-page ---------- */

@Composable
internal fun SearchFilterSubPage(
    store: MiscPrefsStore,
    state: MiscConfigState,
    onBack: () -> Unit,
) {
    var addDialogMode by rememberSaveable { mutableStateOf("") } // "kw" | "up"
    var editingRule by rememberSaveable { mutableStateOf<String?>(null) }
    val blockedTypes = state.filterSearchTypeSet
    val keywords = remember(state.filterSearchKeywords) { MiscPrefs.parseTokens(state.filterSearchKeywords) }
    val ups = remember(state.filterSearchUps) { MiscPrefs.parseTokens(state.filterSearchUps) }

    SubPageScaffold(title = "过滤搜索", onBack = onBack) { innerPadding, nestedMod ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(nestedMod),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
        ) {
            item(key = "search_filter_master") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    SwitchPreference(
                        title = "启用过滤搜索",
                        checked = state.filterSearch,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_FILTER_SEARCH, it) },
                    )
                }
            }

            item(key = "search_filter_types") {
                Spacer(modifier = Modifier.height(8.dp))
                SmallTitle(text = "搜索结果类型")
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    MiscPrefs.SEARCH_TYPE_OPTIONS.forEach { type ->
                        SwitchPreference(
                            title = type,
                            checked = type !in blockedTypes,
                            enabled = state.filterSearch,
                            onCheckedChange = { show ->
                                val next = if (show) blockedTypes - type else blockedTypes + type
                                store.setString(MiscPrefs.KEY_FILTER_SEARCH_TYPES, next.joinToString(","))
                            },
                        )
                    }
                }
            }

            item(key = "search_filter_keywords") {
                RuleListSection(
                    title = "标题关键词",
                    rules = keywords,
                    addLabel = "添加关键词",
                    enabled = state.filterSearch,
                    onRemove = { target ->
                        store.setString(
                            MiscPrefs.KEY_FILTER_SEARCH_KEYWORDS,
                            keywords.filterNot { it == target }.joinToString(","),
                        )
                    },
                    onClickRule = { existing ->
                        editingRule = existing
                        addDialogMode = "kw"
                    },
                    onClickAdd = {
                        editingRule = null
                        addDialogMode = "kw"
                    },
                )
            }

            item(key = "search_filter_ups") {
                RuleListSection(
                    title = "屏蔽 UP 主",
                    rules = ups,
                    addLabel = "添加 UP 主名称",
                    enabled = state.filterSearch,
                    onRemove = { target ->
                        store.setString(
                            MiscPrefs.KEY_FILTER_SEARCH_UPS,
                            ups.filterNot { it == target }.joinToString(","),
                        )
                    },
                    onClickAdd = { addDialogMode = "up" },
                )
            }
        }
    }

    AddFilterRuleDialog(
        show = addDialogMode == "kw",
        title = if (editingRule != null) "编辑/测试搜索屏蔽词" else "添加搜索屏蔽词",
        placeholder = "输入要屏蔽的词语",
        allowRegex = true,
        numericOnly = false,
        initialRule = editingRule,
        onDismiss = {
            addDialogMode = ""
            editingRule = null
        },
        onConfirm = { newRule ->
            val base = editingRule?.let { old -> keywords.filterNot { it == old } } ?: keywords
            val next = (base + newRule).distinct()
            store.setString(MiscPrefs.KEY_FILTER_SEARCH_KEYWORDS, next.joinToString(","))
        },
    )
    AddFilterRuleDialog(
        show = addDialogMode == "up",
        title = "添加屏蔽 UP 主",
        placeholder = "输入 UP 主名称",
        allowRegex = false,
        numericOnly = false,
        onDismiss = { addDialogMode = "" },
        onConfirm = { newRule ->
            val next = (ups + newRule).distinct()
            store.setString(MiscPrefs.KEY_FILTER_SEARCH_UPS, next.joinToString(","))
        },
    )
}

/* ---------- 3. Dynamic Purify Sub-page ---------- */

@Composable
internal fun DynamicPurifySubPage(
    store: MiscPrefsStore,
    state: MiscConfigState,
    onBack: () -> Unit,
) {
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var editingRule by rememberSaveable { mutableStateOf<String?>(null) }
    val keywords = remember(state.purifyDynamicKeywords) { MiscPrefs.parseTokens(state.purifyDynamicKeywords) }

    SubPageScaffold(title = "净化动态", onBack = onBack) { innerPadding, nestedMod ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(nestedMod),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
        ) {
            item(key = "dynamic_master") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    SwitchPreference(
                        title = "启用净化动态",
                        summary = "过滤广告、带货与抽奖推广动态",
                        checked = state.purifyDynamic,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_PURIFY_DYNAMIC, it) },
                    )
                    SwitchPreference(
                        title = "隐藏最常访问",
                        checked = state.purifyDynamicHideUpList,
                        enabled = state.purifyDynamic,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_PURIFY_DYNAMIC_HIDE_UP_LIST, it) },
                    )
                    SwitchPreference(
                        title = "隐藏动态话题",
                        checked = state.purifyDynamicHideTopic,
                        enabled = state.purifyDynamic,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_PURIFY_DYNAMIC_HIDE_TOPIC, it) },
                    )
                }
            }

            item(key = "dynamic_keywords") {
                RuleListSection(
                    title = "屏蔽关键词",
                    rules = keywords,
                    addLabel = "添加动态屏蔽词",
                    enabled = state.purifyDynamic,
                    onRemove = { target ->
                        store.setString(
                            MiscPrefs.KEY_PURIFY_DYNAMIC_KEYWORDS,
                            keywords.filterNot { it == target }.joinToString(","),
                        )
                    },
                    onClickRule = { existing ->
                        editingRule = existing
                        showAddDialog = true
                    },
                    onClickAdd = {
                        editingRule = null
                        showAddDialog = true
                    },
                )
            }
        }
    }

    AddFilterRuleDialog(
        show = showAddDialog,
        title = if (editingRule != null) "编辑/测试动态屏蔽词" else "添加动态屏蔽词",
        placeholder = "输入要屏蔽的词语或 UP 主",
        allowRegex = true,
        numericOnly = false,
        initialRule = editingRule,
        onDismiss = {
            showAddDialog = false
            editingRule = null
        },
        onConfirm = { newRule ->
            val base = editingRule?.let { old -> keywords.filterNot { it == old } } ?: keywords
            val next = (base + newRule).distinct()
            store.setString(MiscPrefs.KEY_PURIFY_DYNAMIC_KEYWORDS, next.joinToString(","))
        },
    )
}

/* ---------- 4. Comment Filter Sub-page ---------- */

@Composable
internal fun CommentFilterSubPage(
    store: MiscPrefsStore,
    state: MiscConfigState,
    onBack: () -> Unit,
) {
    var addDialogMode by rememberSaveable { mutableStateOf("") } // "kw" | "uid"
    var editingRule by rememberSaveable { mutableStateOf<String?>(null) }
    val keywords = remember(state.filterCommentKeywords) { MiscPrefs.parseTokens(state.filterCommentKeywords) }
    val uids = remember(state.filterCommentUids) { MiscPrefs.parseTokens(state.filterCommentUids) }

    SubPageScaffold(title = "过滤评论", onBack = onBack) { innerPadding, nestedMod ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(nestedMod),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
        ) {
            item(key = "comment_filter_master") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    SwitchPreference(
                        title = "启用过滤评论",
                        checked = state.filterComment,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_FILTER_COMMENT, it) },
                    )
                    SwitchPreference(
                        title = "屏蔽带货/推广评论",
                        checked = state.filterCommentBlockGoods,
                        enabled = state.filterComment,
                        onCheckedChange = { store.setBoolean(MiscPrefs.KEY_FILTER_COMMENT_BLOCK_GOODS, it) },
                    )
                    SliderPreference(
                        title = "最低评论等级",
                        value = state.filterCommentMinLevel.toFloat(),
                        valueRange = 0f..6f,
                        steps = 5,
                        valueText = if (state.filterCommentMinLevel == 0) "不限" else "LV${state.filterCommentMinLevel}",
                        enabled = state.filterComment,
                        onValueChange = { raw ->
                            store.setInt(MiscPrefs.KEY_FILTER_COMMENT_MIN_LEVEL, raw.roundToInt().coerceIn(0, 6))
                        },
                    )
                }
            }

            item(key = "comment_filter_keywords") {
                RuleListSection(
                    title = "屏蔽关键词",
                    rules = keywords,
                    addLabel = "添加评论屏蔽词",
                    enabled = state.filterComment,
                    onRemove = { target ->
                        store.setString(
                            MiscPrefs.KEY_FILTER_COMMENT_KEYWORDS,
                            keywords.filterNot { it == target }.joinToString(","),
                        )
                    },
                    onClickRule = { existing ->
                        editingRule = existing
                        addDialogMode = "kw"
                    },
                    onClickAdd = {
                        editingRule = null
                        addDialogMode = "kw"
                    },
                )
            }

            item(key = "comment_filter_uids") {
                RuleListSection(
                    title = "屏蔽 UID",
                    rules = uids,
                    addLabel = "添加屏蔽 UID",
                    enabled = state.filterComment,
                    onRemove = { target ->
                        store.setString(
                            MiscPrefs.KEY_FILTER_COMMENT_UIDS,
                            uids.filterNot { it == target }.joinToString(","),
                        )
                    },
                    onClickAdd = { addDialogMode = "uid" },
                )
            }
        }
    }

    AddFilterRuleDialog(
        show = addDialogMode == "kw",
        title = if (editingRule != null) "编辑/测试评论屏蔽词" else "添加评论屏蔽词",
        placeholder = "输入要屏蔽的词语",
        allowRegex = true,
        numericOnly = false,
        initialRule = editingRule,
        onDismiss = {
            addDialogMode = ""
            editingRule = null
        },
        onConfirm = { newRule ->
            val base = editingRule?.let { old -> keywords.filterNot { it == old } } ?: keywords
            val next = (base + newRule).distinct()
            store.setString(MiscPrefs.KEY_FILTER_COMMENT_KEYWORDS, next.joinToString(","))
        },
    )
    AddFilterRuleDialog(
        show = addDialogMode == "uid",
        title = "添加屏蔽 UID",
        placeholder = "输入数字 UID",
        allowRegex = false,
        numericOnly = true,
        onDismiss = { addDialogMode = "" },
        onConfirm = { newRule ->
            val next = (uids + newRule).distinct()
            store.setString(MiscPrefs.KEY_FILTER_COMMENT_UIDS, next.joinToString(","))
        },
    )
}

/* ---------- Shared Visual Rule List & Add Dialog ---------- */

@Composable
private fun RuleListSection(
    title: String,
    rules: List<String>,
    addLabel: String,
    enabled: Boolean,
    onRemove: (String) -> Unit,
    onClickRule: ((String) -> Unit)? = null,
    onClickAdd: () -> Unit,
) {
    Spacer(modifier = Modifier.height(8.dp))
    SmallTitle(text = if (rules.isEmpty()) title else "$title（${rules.size}）")
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
    ) {
        rules.forEach { rule ->
            val isRegex = rule.length >= 2 && rule.startsWith("/") && rule.endsWith("/")
            val display = if (isRegex) rule.substring(1, rule.length - 1) else rule
            BasicComponent(
                title = display,
                summary = if (isRegex) "正则 · 点击测试或编辑" else null,
                enabled = enabled,
                onClick = if (onClickRule != null) ({ onClickRule(rule) }) else null,
                endActions = {
                    IconButton(
                        onClick = { onRemove(rule) },
                        enabled = enabled,
                    ) {
                        Icon(
                            imageVector = MiuixIcons.Regular.Close,
                            contentDescription = "删除",
                            modifier = Modifier.size(18.dp),
                            tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                        )
                    }
                },
            )
        }
        ArrowPreference(
            title = addLabel,
            enabled = enabled,
            onClick = onClickAdd,
        )
    }
}

private sealed class RegexTestStatus {
    data object Idle : RegexTestStatus()
    data object ValidNoSample : RegexTestStatus()
    data class Matched(val snippet: String) : RegexTestStatus()
    data object NotMatched : RegexTestStatus()
    data class Invalid(val reason: String) : RegexTestStatus()
}

@Composable
private fun AddFilterRuleDialog(
    show: Boolean,
    title: String,
    placeholder: String,
    allowRegex: Boolean,
    numericOnly: Boolean,
    initialRule: String? = null,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val initIsRegex = initialRule != null && initialRule.length >= 2 &&
        initialRule.startsWith("/") && initialRule.endsWith("/")
    val initText = if (initIsRegex) initialRule.substring(1, initialRule.length - 1) else initialRule.orEmpty()

    var input by remember(show, initialRule) { mutableStateOf(initText) }
    var useRegex by remember(show, initialRule) { mutableStateOf(initIsRegex) }
    var testSample by remember(show, initialRule) { mutableStateOf("") }
    var errorMsg by remember(show, initialRule) { mutableStateOf("") }

    val regexStatus = remember(input, testSample, useRegex) {
        if (!useRegex) {
            RegexTestStatus.Idle
        } else {
            val pattern = input.trim().removePrefix("/").removeSuffix("/")
            if (pattern.isEmpty()) {
                RegexTestStatus.Idle
            } else {
                val compiled = runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }
                compiled.fold(
                    onSuccess = { regex ->
                        if (testSample.isEmpty()) {
                            RegexTestStatus.ValidNoSample
                        } else {
                            val hit = regex.find(testSample)
                            if (hit != null) {
                                RegexTestStatus.Matched(hit.value)
                            } else {
                                RegexTestStatus.NotMatched
                            }
                        }
                    },
                    onFailure = { err ->
                        val shortMsg = err.message?.lineSequence()?.firstOrNull()?.take(40) ?: "语法错误"
                        RegexTestStatus.Invalid(shortMsg)
                    },
                )
            }
        }
    }

    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f

    WindowDialog(
        show = show,
        title = title,
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            TextField(
                value = input,
                onValueChange = { raw ->
                    input = if (numericOnly) raw.filter(Char::isDigit) else raw
                    errorMsg = ""
                },
                modifier = Modifier.fillMaxWidth(),
                label = if (useRegex) "输入正则表达式" else placeholder,
                useLabelAsPlaceholder = true,
                singleLine = true,
            )
            if (errorMsg.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = errorMsg,
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (isDark) Color(0xFFF87171) else Color(0xFFDC2626),
                )
            }
            if (allowRegex) {
                Spacer(modifier = Modifier.height(6.dp))
                SwitchPreference(
                    title = "使用正则表达式",
                    checked = useRegex,
                    onCheckedChange = {
                        useRegex = it
                        errorMsg = ""
                    },
                )
                if (useRegex) {
                    Spacer(modifier = Modifier.height(6.dp))
                    TextField(
                        value = testSample,
                        onValueChange = { testSample = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = "输入测试文本实时验证",
                        useLabelAsPlaceholder = true,
                        singleLine = true,
                    )
                    if (regexStatus != RegexTestStatus.Idle) {
                        Spacer(modifier = Modifier.height(8.dp))
                        val (bg, fg, label) = when (regexStatus) {
                            RegexTestStatus.ValidNoSample -> Triple(
                                if (isDark) Color(0xFF1B3B2E) else Color(0xFFEAF8F1),
                                if (isDark) Color(0xFF6EE7B7) else Color(0xFF047857),
                                "正则语法有效，可输入测试文本验证",
                            )
                            is RegexTestStatus.Matched -> Triple(
                                if (isDark) Color(0xFF1B3B2E) else Color(0xFFD1F2E3),
                                if (isDark) Color(0xFF6EE7B7) else Color(0xFF047857),
                                "命中：\"${regexStatus.snippet}\"",
                            )
                            RegexTestStatus.NotMatched -> Triple(
                                if (isDark) Color(0xFF2C2C2E) else Color(0xFFF2F2F6),
                                MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                "未命中测试文本",
                            )
                            is RegexTestStatus.Invalid -> Triple(
                                if (isDark) Color(0xFF3F1D1D) else Color(0xFFFEE2E2),
                                if (isDark) Color(0xFFFCA5A5) else Color(0xFFB91C1C),
                                "语法错误：${regexStatus.reason}",
                            )
                            RegexTestStatus.Idle -> Triple(Color.Transparent, Color.Transparent, "")
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(9.dp))
                                .background(bg)
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = label,
                                style = MiuixTheme.textStyles.footnote1,
                                fontWeight = FontWeight.Medium,
                                color = fg,
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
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
                    text = if (initialRule != null) "保存" else "添加",
                    onClick = {
                        val trimmed = input.trim()
                        if (trimmed.isEmpty()) {
                            onDismiss()
                            return@TextButton
                        }
                        if (useRegex) {
                            val pattern = trimmed.removePrefix("/").removeSuffix("/")
                            val valid = runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.isSuccess
                            if (!valid) {
                                errorMsg = "正则表达式语法有误"
                                return@TextButton
                            }
                            onConfirm("/$pattern/")
                        } else {
                            onConfirm(trimmed)
                        }
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}

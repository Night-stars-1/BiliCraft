package io.github.bilimisc.config

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lightweight metadata-only ContentProvider that lets Bilibili report its live menu/tab items
 * (before filtering) so BiliMisc's standalone UI can offer exact per-item customization toggles
 * tailored to the user's installed Bilibili version and account.
 */
class CatalogProvider : ContentProvider() {
    companion object {
        const val AUTHORITY = "io.github.bilimisc.catalog"
        val URI: Uri = Uri.parse("content://$AUTHORITY")
        private const val PREFS_NAME = "bili_misc_catalog"

        const val METHOD_UPDATE = "update"
        const val KEY_MINE_SECTIONS = "mine_sections"
        const val KEY_HOME_TABS = "home_tabs"
        const val KEY_HOME_TOP_RIGHT = "home_top_right"
        const val KEY_BOTTOM_TABS = "bottom_tabs"
        const val KEY_SPACE_TABS = "space_tabs"
        const val KEY_FEATURE_HEALTH = "feature_health"
        const val EXTRA_JSON = "json"

        data class MineSectionCatalog(val title: String, val items: List<String>)

        data class FeatureCompatIssue(
            val level: Int, // 1 = partial match, 2 = unmatched
            val reason: String,
            val effect: String = "",
            val activeHooks: String = "",
            val missingTargets: String = "",
        )

        data class FeatureHealthReport(
            val hostVersion: String = "",
            val totalChecked: Int = 0,
            val issues: Map<String, FeatureCompatIssue> = emptyMap(),
        ) {
            fun issueOf(key: String): FeatureCompatIssue? = issues[key]

            val unmatchedCount: Int
                get() = issues.values.count { it.level >= 2 }

            val partialCount: Int
                get() = issues.values.count { it.level == 1 }

            val fullMatchedCount: Int
                get() = (totalChecked - unmatchedCount - partialCount).coerceAtLeast(0)

            val fullCoveragePercent: Float
                get() = if (totalChecked > 0) fullMatchedCount * 100f / totalChecked else 0f
        }

        fun loadMineSections(context: Context): List<MineSectionCatalog> {
            val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_MINE_SECTIONS, "") ?: ""
            if (raw.isEmpty()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val title = obj.optString("title")
                        val itemsArr = obj.optJSONArray("items") ?: continue
                        val items = buildList {
                            for (j in 0 until itemsArr.length()) {
                                val t = itemsArr.optString(j).trim()
                                if (t.isNotEmpty()) add(t)
                            }
                        }
                        if (items.isNotEmpty()) add(MineSectionCatalog(title, items))
                    }
                }
            }.getOrDefault(emptyList())
        }

        fun loadStringList(context: Context, key: String): List<String> {
            val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(key, "") ?: ""
            if (raw.isEmpty()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i).trim()
                        if (s.isNotEmpty()) add(s)
                    }
                }
            }.getOrDefault(emptyList())
        }

        fun encodeMineSections(sections: List<Pair<String, List<String>>>): String {
            val arr = JSONArray()
            for ((title, items) in sections) {
                val obj = JSONObject()
                obj.put("title", title)
                obj.put("items", JSONArray(items))
                arr.put(obj)
            }
            return arr.toString()
        }

        fun encodeFeatureHealth(
            hostVersion: String,
            totalChecked: Int,
            issues: Map<String, FeatureCompatIssue>,
        ): String {
            val root = JSONObject()
            root.put("hostVersion", hostVersion)
            root.put("totalChecked", totalChecked)
            val mapObj = JSONObject()
            for ((key, issue) in issues) {
                mapObj.put(
                    key,
                    JSONObject().apply {
                        put("level", issue.level)
                        put("reason", issue.reason)
                        if (issue.effect.isNotEmpty()) put("effect", issue.effect)
                        if (issue.activeHooks.isNotEmpty()) put("activeHooks", issue.activeHooks)
                        if (issue.missingTargets.isNotEmpty()) put("missingTargets", issue.missingTargets)
                    },
                )
            }
            root.put("issues", mapObj)
            return root.toString()
        }

        fun loadFeatureHealth(context: Context): FeatureHealthReport {
            val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_FEATURE_HEALTH, "") ?: ""
            if (raw.isEmpty()) return FeatureHealthReport()
            return runCatching {
                val root = JSONObject(raw)
                val ver = root.optString("hostVersion", "")
                val totalChecked = root.optInt("totalChecked", 0)
                val issuesObj = root.optJSONObject("issues")
                val map = LinkedHashMap<String, FeatureCompatIssue>()
                if (issuesObj != null) {
                    val keys = issuesObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val item = issuesObj.optJSONObject(k) ?: continue
                        val lvl = item.optInt("level", 0)
                        val reason = item.optString("reason", "")
                        if (lvl > 0 && reason.isNotEmpty()) {
                            map[k] = FeatureCompatIssue(
                                level = lvl,
                                reason = reason,
                                effect = item.optString("effect", ""),
                                activeHooks = item.optString("activeHooks", ""),
                                missingTargets = item.optString("missingTargets", ""),
                            )
                        }
                    }
                }
                FeatureHealthReport(hostVersion = ver, totalChecked = totalChecked, issues = map)
            }.getOrDefault(FeatureHealthReport())
        }
    }

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val ctx = context ?: return null
        val caller = callingPackage
        if (caller != null && caller != ctx.packageName && caller !in MiscPrefs.TARGET_PACKAGES) {
            return null
        }
        if (method != METHOD_UPDATE || arg.isNullOrEmpty() || extras == null) return null
        val json = extras.getString(EXTRA_JSON) ?: return null
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(arg, json)
            .apply()
        return Bundle().apply { putBoolean("ok", true) }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}

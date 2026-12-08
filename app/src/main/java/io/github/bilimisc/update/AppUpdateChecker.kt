package io.github.bilimisc.update

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

internal data class AppUpdate(
    val version: String,
    val releaseUrl: String,
    val releaseNotes: String,
    val downloadUrl: String?,
    val downloadSizeBytes: Long?,
)

internal object AppUpdateChecker {
    private const val REPO = "Night-stars-1/BiliCraft"
    private const val LATEST_RELEASE_URL = "https://api.github.com/repos/$REPO/releases/latest"
    private const val TIMEOUT_MS = 10_000
    private val versionPattern = Regex("v?(\\d+)\\.(\\d+)\\.(\\d+)")

    suspend fun check(currentVersion: String, useZygiskZip: Boolean): AppUpdate? = withContext(Dispatchers.IO) {
        val current = parseVersion(currentVersion)
        val release = fetchLatestRelease(currentVersion)
        val tag = release.optString("tag_name")
        val latest = parseVersion(tag)

        if (latest > current) {
            val filename = if (useZygiskZip) "BiliCraft-zygisk-$tag.zip" else "BiliCraft-$tag.apk"
            val asset = release.optJSONArray("assets")?.let { assets ->
                (0 until assets.length()).asSequence()
                    .mapNotNull(assets::optJSONObject)
                    .firstOrNull { it.optString("name") == filename && it.optString("state") == "uploaded" }
            }
            AppUpdate(
                version = "v${tag.removePrefix("v")}",
                releaseUrl = "https://github.com/$REPO/releases/tag/$tag",
                releaseNotes = (release.opt("body") as? String).orEmpty().trim(),
                downloadUrl = asset?.let { "https://github.com/$REPO/releases/download/$tag/$filename" },
                downloadSizeBytes = asset?.optLong("size")?.takeIf { it > 0L },
            )
        } else {
            null
        }
    }

    private fun fetchLatestRelease(currentVersion: String): JSONObject {
        val connection = (URI(LATEST_RELEASE_URL).toURL().openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "BiliCraft/$currentVersion")
        }
        try {
            val status = connection.responseCode
            if (status != HttpURLConnection.HTTP_OK) throw IOException("GitHub Releases returned HTTP $status")

            return connection.inputStream.bufferedReader().use { reader ->
                JSONObject(reader.readText())
            }
        } catch (error: JSONException) {
            throw IOException("Invalid GitHub Releases response", error)
        } finally {
            connection.disconnect()
        }
    }

    private fun parseVersion(version: String): Version {
        val match = versionPattern.matchEntire(version) ?: throw IOException("Invalid version: $version")
        val (major, minor, patch) = match.destructured
        return Version(
            major.toIntOrNull() ?: throw IOException("Invalid version: $version"),
            minor.toIntOrNull() ?: throw IOException("Invalid version: $version"),
            patch.toIntOrNull() ?: throw IOException("Invalid version: $version"),
        )
    }

    private data class Version(val major: Int, val minor: Int, val patch: Int) : Comparable<Version> {
        override fun compareTo(other: Version): Int = compareValuesBy(this, other, Version::major, Version::minor, Version::patch)
    }
}

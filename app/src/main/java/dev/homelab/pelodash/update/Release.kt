package dev.homelab.pelodash.update

import org.json.JSONException
import org.json.JSONObject

data class Release(
    val version: Version,
    val apkUrl: String,
    /** Lower-case hex, from GitHub's own record of the uploaded file. */
    val sha256: String,
    val sizeBytes: Long,
    val notes: String,
)

data class Version(val major: Int, val minor: Int, val patch: Int) : Comparable<Version> {
    override fun compareTo(other: Version) = compareValuesBy(this, other, Version::major, Version::minor, Version::patch)
    override fun toString() = "$major.$minor.$patch"

    companion object {
        private val pattern = Regex("""v?(\d{1,4})\.(\d{1,2})\.(\d{1,2})""")
        /** Null for anything but a plain release version, which also leaves out test builds. */
        fun parse(text: String): Version? =
            pattern.matchEntire(text)?.destructured?.let { (a, b, c) -> Version(a.toInt(), b.toInt(), c.toInt()) }
    }
}

/**
 * Reads GitHub's "latest release" answer. Null if it holds nothing safe to install: the APK must
 * come from [repo]'s own releases and carry a checksum.
 */
internal fun parseRelease(json: String, repo: String): Release? = try {
    val root = JSONObject(json)
    val version = Version.parse(root.getString("tag_name"))
    val assets = root.getJSONArray("assets")
    val apk = (0 until assets.length()).map(assets::getJSONObject).singleOrNull { it.getString("name").endsWith(".apk") }
    val url = apk?.getString("browser_download_url").orEmpty()
    val digest = apk?.optString("digest").orEmpty()
    if (version == null || apk == null || root.optBoolean("draft") || root.optBoolean("prerelease") ||
        !url.startsWith("https://github.com/$repo/releases/download/") || !Regex("sha256:[0-9a-f]{64}").matches(digest)
    ) {
        null
    } else {
        Release(version, url, digest.removePrefix("sha256:"), apk.getLong("size"), if (root.isNull("body")) "" else root.optString("body"))
    }
} catch (_: JSONException) {
    null
}

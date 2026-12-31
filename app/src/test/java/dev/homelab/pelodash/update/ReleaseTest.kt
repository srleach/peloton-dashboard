package dev.homelab.pelodash.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseTest {
    private val sha = "a".repeat(64)
    private fun json(
        tag: String = "v1.2.0", url: String = "https://github.com/me/app/releases/download/v1.2.0/app.apk",
        digest: String = "\"sha256:$sha\"", pre: Boolean = false,
    ) = """{"tag_name":"$tag","draft":false,"prerelease":$pre,"body":null,"assets":[
        {"name":"app.apk.sha256","browser_download_url":"x","size":1},
        {"name":"app.apk","browser_download_url":"$url","digest":$digest,"size":42}]}"""

    @Test fun readsTheApk() {
        assertEquals(
            Release(Version(1, 2, 0), "https://github.com/me/app/releases/download/v1.2.0/app.apk", sha, 42, ""),
            parseRelease(json(), "me/app"),
        )
    }

    @Test fun refusesAnythingUnexpected() {
        assertNull(parseRelease(json(url = "https://github.com/other/app/releases/download/v1.2.0/app.apk"), "me/app"))
        assertNull(parseRelease(json(url = "http://github.com/me/app/releases/download/v1.2.0/app.apk"), "me/app"))
        assertNull(parseRelease(json(digest = "null"), "me/app"))
        assertNull(parseRelease(json(tag = "v1.2.0-beta"), "me/app"))
        assertNull(parseRelease(json(pre = true), "me/app"))
        assertNull(parseRelease("""{"message":"Not Found"}""", "me/app"))
        assertNull(parseRelease("<html>", "me/app"))
    }

    @Test fun versionsCompareByNumber() {
        assertTrue(Version.parse("v1.10.0")!! > Version.parse("1.9.9")!!)
        assertNull(Version.parse("1.2"))
    }
}

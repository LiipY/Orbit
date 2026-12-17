package com.example.companion2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {
    @Test
    fun comparesVersionNumbersNotText() {
        assertTrue(Updates.isNewer("0.1.1", "0.1.0"))
        assertTrue(Updates.isNewer("v0.2.0", "0.1.9"))
        assertTrue(Updates.isNewer("0.1.10", "0.1.9"))  // 10 > 9, though "10" < "9" as text
        assertTrue(Updates.isNewer("1.0", "0.9.9"))
        assertFalse(Updates.isNewer("0.1.0", "0.1.0"))
        assertFalse(Updates.isNewer("0.1.0", "0.1.1"))
        assertFalse(Updates.isNewer("1.0.0", "1.0"))
    }

    @Test
    fun oddVersionsNeverCountAsNewer() {
        assertFalse(Updates.isNewer("", "0.1.0"))
        assertFalse(Updates.isNewer("nightly", "0.1.0"))
        assertFalse(Updates.isNewer("0.2.0-beta", "0.1.0"))
        assertNull(Updates.parse("1.2.x"))
        assertEquals(listOf(0, 1, 2), Updates.parse("v0.1.2"))
    }

    @Test
    fun parsesReleaseTagAndApkAsset() {
        val json = """
            {
              "tag_name": "v0.1.3",
              "assets": [
                {
                  "name": "checksums.txt",
                  "browser_download_url": "https://example.com/checksums.txt"
                },
                {
                  "name": "orbit-0.1.3.apk",
                  "browser_download_url": "https://example.com/orbit-0.1.3.apk"
                }
              ]
            }
        """.trimIndent()
        val info = Updates.parseRelease(json)
        assertEquals("0.1.3", info?.version)
        assertEquals("https://example.com/orbit-0.1.3.apk", info?.apkUrl)
    }

    @Test
    fun releaseWithoutApkStillParsesVersion() {
        val json = """{"tag_name": "v0.1.4", "assets": []}"""
        val info = Updates.parseRelease(json)
        assertEquals("0.1.4", info?.version)
        assertEquals("", info?.apkUrl)
    }
}

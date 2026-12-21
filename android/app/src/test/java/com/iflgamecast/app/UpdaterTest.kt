package com.iflgamecast.app

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Version comparison and release parsing for the in-app updater (the fixture is the real GitHub response for this repository). */
class UpdaterTest {
    private val releases = JSONArray(javaClass.getResource("/api/releases.json")!!.readText())

    @Test fun versionsCompareNumerically() {
        assertTrue(Releases.isNewer("0.10.0-alpha", "0.9.0-alpha"))        // not alphabetical
        assertTrue(Releases.isNewer("v0.3.0-alpha", "0.2.6-alpha"))
        assertTrue(Releases.isNewer("1.0.0", "0.9.9"))
        assertFalse(Releases.isNewer("0.3.0-alpha", "0.3.0-alpha"))
        assertFalse(Releases.isNewer("0.2.6-alpha", "0.3.0-alpha"))
    }

    @Test fun aStableReleaseBeatsItsOwnPreRelease() {
        assertTrue(Releases.isNewer("0.4.0", "0.4.0-alpha"))
        assertFalse(Releases.isNewer("0.4.0-alpha", "0.4.0"))
        assertTrue(Releases.isNewer("0.4.0-beta", "0.4.0-alpha"))
    }

    @Test fun numberedPreReleasesCompareNumerically() {
        assertTrue(Releases.isNewer("0.4.0-alpha.10", "0.4.0-alpha.9"))     // not alphabetical
        assertTrue(Releases.isNewer("0.4.0-alpha.2", "0.4.0-alpha"))
        assertTrue(Releases.isNewer("0.4.0-beta.1", "0.4.0-alpha.7"))
        assertEquals(0, Releases.compare("0.4.0-rc.1", "v0.4.0-rc.1"))
    }

    @Test fun shortAndOddVersionsDontCrash() {
        assertTrue(Releases.isNewer("2", "1.9.9"))
        assertEquals(0, Releases.compare("1.0", "1.0.0"))
        assertEquals(0, Releases.compare("", "0"))
    }

    @Test fun newestReleaseWithAnApkIsFound() {
        val r = Releases.newest(releases, includePre = true)
        assertNotNull(r)
        r!!
        assertTrue(r.apkName.endsWith(".apk"))
        assertTrue(r.apkUrl.startsWith(Releases.DOWNLOAD_PREFIX))
        assertTrue(r.apkBytes > 1_000_000)
        assertEquals(r.tag.removePrefix("v"), r.version)
        // every release in the list is at least as old as the one chosen
        for (i in 0 until releases.length()) assertTrue(Releases.compare(releases.getJSONObject(i).getString("tag_name"), r.version) <= 0)
    }

    @Test fun preReleasesAreSkippedWhenNotWanted() {
        // every release of this repository so far is a pre-release
        assertNull(Releases.newest(releases, includePre = false))
    }

    @Test fun checksumComesFromTheNotesOrTheDigest() {
        val hex = "9B47FA25E83405A0B878F739F067456D5066B932100C9A7CE76B1B2E80CBDA54"
        assertEquals(hex.lowercase(), Releases.checksum("", "Download\nSHA-256: `$hex`\n"))
        assertEquals(hex.lowercase(), Releases.checksum("sha256:$hex", "no checksum here"))
        assertNull(Releases.checksum("", "nothing"))
        assertNull(Releases.checksum("sha256:abc", "nothing"))            // wrong length is not trusted
        val r = Releases.newest(releases, true)!!
        assertNotNull("the release notes carry a SHA-256", r.sha256)
    }

    @Test fun notesAreTrimmedToWhatsNew() {
        val body = "Intro line.\n\n## Download\n`IFL-Gamecast-0.3.0-alpha.apk` (6.9 MB)\nSHA-256: `${"a".repeat(64)}`\n\n## What's new\n- **Retired players:** a [tab](https://x.y) of them\n\n## Notes\n- **Alpha:** rough edges\n\nFull changes: [CHANGELOG.md](https://x)"
        val h = Releases.highlights(body)
        assertTrue(h, h.contains("WHAT'S NEW"))
        assertTrue(h, h.contains("- Retired players: a tab of them"))
        assertFalse(h, h.contains("SHA-256") || h.contains("Download") || h.contains("rough edges") || h.contains("**") || h.contains("http"))
    }

    @Test fun longNotesAreCut() {
        val h = Releases.highlights("## What's new\n" + (1..200).joinToString("\n") { "- item number $it of the list" }, 300)
        assertTrue(h.length <= 305 && h.endsWith("…"))
    }

    @Test fun downloadsOutsideThisRepositoryAreRefused() {
        val json = """[{"tag_name":"v9.9.9","draft":false,"prerelease":false,"body":"","assets":[{"name":"evil.apk","size":10,"browser_download_url":"https://evil.example/x.apk"}]}]"""
        assertNull(Releases.newest(JSONArray(json), true))
    }
}

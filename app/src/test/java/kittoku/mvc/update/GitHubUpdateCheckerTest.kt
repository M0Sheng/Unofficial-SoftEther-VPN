package kittoku.mvc.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class GitHubUpdateCheckerTest {
    private val releasePath = "https://github.com/M0Sheng/Unofficial-SoftEther-VPN/releases/tag/"

    @Test fun picksHighestNumericVersionRegardlessOfFeedOrder() {
        val update = check("1.8.74", entry("${releasePath}v1.8.99") + entry("${releasePath}v1.8.100") +
            entry("${releasePath}v1.8.79"))
        assertEquals(GitHubUpdateChecker.Release("1.8.100", "${releasePath}v1.8.100"), update)
    }

    @Test fun doesNotOfferTheInstalledVersionOrAnOlderVersion() {
        val release = entry("${releasePath}v1.8.74")
        assertNull(check("1.8.74", release))
        assertNull(check("1.9.0", release))
    }

    @Test fun skipsUnpublishedApksAndUntrustedOrInvalidLinks() {
        val entries = entry("${releasePath}v2.0.0") +
            entry("https://github.com/another/repo/releases/tag/v3.0.0") +
            entry("https://github.com.example.org/M0Sheng/Unofficial-SoftEther-VPN/releases/tag/v3.0.0") +
            entry("${releasePath}v9.0.0?redirect=other") +
            entry("${releasePath}v99999999999.0.0") +
            entry("${releasePath}v1.8.74")
        val checked = mutableListOf<String>()
        val update = check("1.8.73", entries) {
            checked += it.version
            it.version == "1.8.74"
        }
        assertEquals("1.8.74", update?.version)
        assertEquals(listOf("2.0.0", "1.8.74"), checked)
    }

    @Test fun invalidFeedIsAnErrorRatherThanUpToDate() {
        assertThrows(IOException::class.java) {
            GitHubUpdateChecker.readReleaseVersions("<html>Unavailable</html>".byteInputStream())
        }
        assertThrows(IOException::class.java) { check("1.8.73", "") }
        assertThrows(IOException::class.java) {
            GitHubUpdateChecker.readReleaseVersions((" ".repeat(512 * 1024 + 1)).byteInputStream())
        }
    }

    @Test fun rejectsDocumentTypeDeclarations() {
        val xml = "<!DOCTYPE feed [<!ELEMENT feed ANY>]>" + feed(entry("${releasePath}v1.8.74"))
        assertThrows(IOException::class.java) {
            GitHubUpdateChecker.readReleaseVersions(xml.byteInputStream())
        }
    }

    private fun check(
        installed: String,
        entries: String,
        hasApk: (GitHubUpdateChecker.Release) -> Boolean = { true },
    ): GitHubUpdateChecker.Release? {
        val versions = GitHubUpdateChecker.readReleaseVersions(feed(entries).byteInputStream())
        return GitHubUpdateChecker.findUpdate(versions, installed, hasApk)
    }

    private fun feed(entries: String) = """<feed xmlns="http://www.w3.org/2005/Atom">$entries</feed>"""

    private fun entry(link: String) = """<entry><link rel="alternate" type="text/html" href="$link"/></entry>"""
}

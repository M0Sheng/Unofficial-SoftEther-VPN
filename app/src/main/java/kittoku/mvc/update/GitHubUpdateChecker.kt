package kittoku.mvc.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.ext.DefaultHandler2
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.xml.parsers.ParserConfigurationException
import javax.xml.parsers.SAXParserFactory

internal object GitHubUpdateChecker {
    data class Release(val version: String, val pageUrl: String)

    private const val RELEASES = "https://github.com/M0Sheng/Unofficial-SoftEther-VPN/releases"
    private const val TAG_PAGE = "$RELEASES/tag/v"
    private const val ATOM_NAMESPACE = "http://www.w3.org/2005/Atom"
    private const val TIMEOUT_MILLIS = 8_000
    private const val MAX_FEED_BYTES = 512 * 1024

    suspend fun check(installedVersion: String): Release? = withContext(Dispatchers.IO) {
        val connection = URL("$RELEASES.atom").openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.setRequestProperty("Accept", "application/atom+xml")
            connection.setRequestProperty("User-Agent", "Unofficial-SoftEther-VPN")
            if (connection.responseCode != HttpsURLConnection.HTTP_OK) {
                throw IOException("Unable to read the GitHub release feed (HTTP ${connection.responseCode})")
            }
            connection.inputStream.use { findUpdate(it, installedVersion) }
        } finally {
            connection.disconnect()
        }
    }

    internal fun findUpdate(feed: InputStream, installedVersion: String): Release? {
        val installed = Version.parse(installedVersion) ?: throw IOException("Unrecognized installed version")
        val bytes = feed.readNBytes(MAX_FEED_BYTES + 1)
        if (bytes.size > MAX_FEED_BYTES) throw IOException("GitHub release feed exceeds the size limit")

        val links = AtomReleases()
        try {
            val factory = SAXParserFactory.newInstance().apply {
                isNamespaceAware = true
                setFeature("http://xml.org/sax/features/external-general-entities", false)
                setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            }
            val reader = factory.newSAXParser().xmlReader
            reader.contentHandler = links
            reader.errorHandler = links
            reader.setProperty("http://xml.org/sax/properties/lexical-handler", links)
            reader.parse(InputSource(ByteArrayInputStream(bytes)))
        } catch (error: SAXException) {
            throw IOException("Invalid GitHub release feed", error)
        } catch (error: ParserConfigurationException) {
            throw IOException("Cannot read GitHub release feed", error)
        }

        val latest = links.latest ?: throw IOException("No recognized releases in the GitHub release feed")
        return latest.takeIf { it > installed }?.let { Release(it.toString(), "$TAG_PAGE$it") }
    }

    private class AtomReleases : DefaultHandler2() {
        private var depth = 0
        private var entry = false
        private var entryVersion: Version? = null
        private var hasReleaseNotes = false
        var latest: Version? = null
            private set

        override fun startDTD(name: String?, publicId: String?, systemId: String?) {
            throw SAXException("Release feed must not declare a document type")
        }

        override fun startElement(uri: String, localName: String, qName: String, attributes: Attributes) {
            when (++depth) {
                1 -> if (uri != ATOM_NAMESPACE || localName != "feed") throw SAXException("Expected an Atom feed")
                2 -> {
                    entry = uri == ATOM_NAMESPACE && localName == "entry"
                    entryVersion = null
                    hasReleaseNotes = false
                }
                3 -> if (entry && uri == ATOM_NAMESPACE) {
                    if (localName == "content") hasReleaseNotes = true
                    if (localName == "link" && attributes.getValue("rel") == "alternate") {
                        val href = attributes.getValue("href") ?: return
                        if (href.startsWith(TAG_PAGE)) entryVersion = Version.parse(href.removePrefix(TAG_PAGE))
                    }
                }
            }
        }

        override fun endElement(uri: String, localName: String, qName: String) {
            // The APK workflow publishes notes alongside its assets. Tag-only Atom entries have no content.
            if (depth == 2 && entry && hasReleaseNotes) {
                val candidate = entryVersion
                if (candidate != null && latest?.let { candidate > it } != false) latest = candidate
            }
            depth--
        }
    }

    private data class Version(val major: Int, val minor: Int, val patch: Int) : Comparable<Version> {
        override fun toString(): String = "$major.$minor.$patch"

        override fun compareTo(other: Version): Int = compareValuesBy(this, other, Version::major, Version::minor, Version::patch)

        companion object {
            private val format = Regex("(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)")

            fun parse(value: String): Version? {
                val (major, minor, patch) = format.matchEntire(value)?.destructured ?: return null
                return Version(major.toIntOrNull() ?: return null, minor.toIntOrNull() ?: return null, patch.toIntOrNull() ?: return null)
            }
        }
    }
}

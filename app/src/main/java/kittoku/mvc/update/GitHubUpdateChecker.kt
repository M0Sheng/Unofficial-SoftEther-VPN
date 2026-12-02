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
import java.net.URI
import java.net.URISyntaxException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.xml.parsers.ParserConfigurationException
import javax.xml.parsers.SAXParserFactory

internal object GitHubUpdateChecker {
    data class Release(val version: String, val pageUrl: String)

    private const val RELEASES = "https://github.com/M0Sheng/Unofficial-SoftEther-VPN/releases"
    private const val TAG_PAGE = "$RELEASES/tag/v"
    private val assetHosts = setOf("release-assets.githubusercontent.com", "objects.githubusercontent.com")
    private const val ATOM_NAMESPACE = "http://www.w3.org/2005/Atom"
    private const val TIMEOUT_MILLIS = 8_000
    private const val MAX_FEED_BYTES = 512 * 1024

    suspend fun check(installedVersion: String): Release? = withContext(Dispatchers.IO) {
        val versions = request("$RELEASES.atom", "GET") { connection ->
            connection.setRequestProperty("Accept", "application/atom+xml")
            val status = connection.responseCode
            if (status != HttpsURLConnection.HTTP_OK) {
                throw IOException("Unable to read the GitHub release feed (HTTP $status)")
            }
            connection.inputStream.use(::readReleaseVersions)
        }
        findUpdate(versions, installedVersion, ::hasUniversalApk)
    }

    private fun hasUniversalApk(release: Release): Boolean {
        val version = release.version
        val url = "$RELEASES/download/v$version/Unofficial-SoftEther-VPN-$version-universal.apk"
        // The feed can list a tag while the APK is still building. A HEAD probe never downloads it.
        return request(url, "HEAD") { connection ->
            when (val status = connection.responseCode) {
                HttpsURLConnection.HTTP_OK -> true
                HttpsURLConnection.HTTP_NOT_FOUND, HttpsURLConnection.HTTP_GONE -> false
                HttpsURLConnection.HTTP_MOVED_TEMP, 307, 308 -> {
                    val location = connection.getHeaderField("Location") ?: throw IOException("Missing GitHub asset location")
                    val target = try {
                        URI(location)
                    } catch (error: URISyntaxException) {
                        throw IOException("Invalid GitHub asset location", error)
                    }
                    if (target.scheme != "https" || target.host !in assetHosts) {
                        throw IOException("Unexpected GitHub asset location")
                    }
                    true
                }
                else -> throw IOException("Unable to check the GitHub APK (HTTP $status)")
            }
        }
    }

    private inline fun <T> request(url: String, method: String, read: (HttpsURLConnection) -> T): T {
        val connection = URL(url).openConnection() as HttpsURLConnection
        try {
            connection.requestMethod = method
            connection.instanceFollowRedirects = false
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.setRequestProperty("User-Agent", "Unofficial-SoftEther-VPN")
            return read(connection)
        } finally {
            connection.disconnect()
        }
    }

    internal fun findUpdate(
        versions: List<Version>,
        installedVersion: String,
        hasApk: (Release) -> Boolean,
    ): Release? {
        val installed = Version.parse(installedVersion) ?: throw IOException("Unrecognized installed version")
        return versions.asSequence().filter { it > installed }.sortedDescending()
            .map { Release(it.toString(), "$TAG_PAGE$it") }.firstOrNull(hasApk)
    }

    internal fun readReleaseVersions(feed: InputStream): List<Version> {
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

        if (links.versions.isEmpty()) throw IOException("No recognized versions in the GitHub release feed")
        return links.versions.toList()
    }

    private class AtomReleases : DefaultHandler2() {
        private var depth = 0
        private var entry = false
        val versions = mutableSetOf<Version>()

        override fun startDTD(name: String?, publicId: String?, systemId: String?) {
            throw SAXException("Release feed must not declare a document type")
        }

        override fun startElement(uri: String, localName: String, qName: String, attributes: Attributes) {
            when (++depth) {
                1 -> if (uri != ATOM_NAMESPACE || localName != "feed") throw SAXException("Expected an Atom feed")
                2 -> entry = uri == ATOM_NAMESPACE && localName == "entry"
                3 -> if (entry && uri == ATOM_NAMESPACE && localName == "link" && attributes.getValue("rel") == "alternate") {
                    val href = attributes.getValue("href") ?: return
                    if (href.startsWith(TAG_PAGE)) Version.parse(href.removePrefix(TAG_PAGE))?.let(versions::add)
                }
            }
        }

        override fun endElement(uri: String, localName: String, qName: String) {
            depth--
        }
    }

    internal data class Version(val major: Int, val minor: Int, val patch: Int) : Comparable<Version> {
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

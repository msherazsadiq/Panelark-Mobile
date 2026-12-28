package com.panelark.core

import com.panelark.PanelarkEvent
import kotlin.io.encoding.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

internal class HttpReply(val status: Int, val body: ByteArray, val etag: String?)

/** What differs between Android and iOS. Tests use their own. */
internal interface Platform {
    val name: String
    val appVersion: String
    suspend fun http(method: String, url: String, headers: Map<String, String>, body: ByteArray?): HttpReply
    /** Checks an ECDSA P-256 signature over the exact bytes. */
    fun isGenuine(bytes: ByteArray, signature: ByteArray, publicKey: ByteArray): Boolean
    suspend fun load(name: String): String?
    suspend fun save(name: String, text: String)
    fun openUrl(url: String)
    /** What to do when the phone itself blocks computers on the same network, or null when it does not. */
    fun localNetworkHelp(): String? = null
}

internal val json = Json { ignoreUnknownKeys = true; isLenient = false }
internal const val LIBRARY_VERSION = "0.1.0"

internal sealed interface Fetched {
    class New(val release: Release) : Fetched
    data object Same : Fetched
    class Failed(val reason: String) : Fetched
}

/** Gets published screens, checks them, and keeps the last good version on the phone. */
internal class Updates(
    private val platform: Platform,
    private val serverUrl: String,
    private val projectId: String,
    private val publicKey: String,
    private val previewToken: String?,
    private val ownComponents: Set<String>,
    private val tell: (PanelarkEvent) -> Unit,
) {
    private var version = 0
    private var etag: String? = null
    private val file = "panelark-" + projectId.filter { it.isLetterOrDigit() || it == '-' }

    suspend fun saved(): Release? {
        if (previewToken != null) return null
        val text = platform.load(file) ?: return null
        return when (val r = open(text)) {
            is Fetched.New -> r.release.also { version = it.version; etag = "\"$version\"" }
            else -> null
        }
    }

    suspend fun fetch(): Fetched {
        val url = if (previewToken != null) "$serverUrl/v1/preview/${encode(previewToken)}" else "$serverUrl/v1/projects/${encode(projectId)}/release"
        val reply = try {
            platform.http("GET", url, buildMap {
                etag?.let { put("If-None-Match", it) }
                if (previewToken == null) {
                    put("X-Panelark-App", platform.appVersion)
                    put("X-Panelark-Library", LIBRARY_VERSION)
                    put("X-Panelark-Platform", platform.name)
                    put("X-Panelark-Supports", (BUILT_IN + ownComponents).joinToString(","))
                }
            }, null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Fetched.Failed("The Panelark server could not be reached at $serverUrl." + if (isLocal(serverUrl)) platform.localNetworkHelp()?.let { " $it" }.orEmpty() else "")
        }
        if (reply.status == 304) return Fetched.Same
        if (reply.status == 404) return Fetched.Failed(if (previewToken != null) "This preview link is no longer in use. Scan the code again." else "Nothing has been published for the project \"$projectId\" yet.")
        if (reply.status != 200) return Fetched.Failed("The Panelark server answered with status ${reply.status}.")
        val text = reply.body.decodeToString()
        val result = open(text)
        if (result is Fetched.New) {
            if (previewToken == null && result.release.version == version) return Fetched.Same
            version = result.release.version
            etag = reply.etag ?: "\"$version\""
            if (previewToken == null) {
                platform.save(file, text)
                tell(PanelarkEvent.Updated(version))
            }
        } else if (result is Fetched.Failed) tell(PanelarkEvent.UpdateRefused(result.reason))
        return result
    }

    /** The signature is checked over the exact bytes before anything in them is read. */
    private fun open(text: String): Fetched {
        val (bytes, signature) = try {
            val e = json.parseToJsonElement(text) as JsonObject
            Base64.decode(e.text("payload")!!) to Base64.decode(e.text("signature")!!)
        } catch (e: Exception) {
            return Fetched.Failed("The answer from the server could not be read.")
        }
        val genuine = try { platform.isGenuine(bytes, signature, Base64.decode(publicKey)) } catch (e: Exception) { false }
        if (!genuine) return Fetched.Failed("The signature does not match the public key. Check that publicKey belongs to this project.")
        val release = try { parseRelease(json.parseToJsonElement(bytes.decodeToString()) as JsonObject) } catch (e: Exception) { null }
            ?: return Fetched.Failed("The published version has no screens this library can read.")
        if (previewToken == null) {
            if (release.isDraft) return Fetched.Failed("A draft was refused, because this is not a preview.")
            if (release.project != projectId) return Fetched.Failed("The answer belongs to another project.")
            if (release.version < version) return Fetched.Failed("Version ${release.version} is older than version $version on this phone.")
        }
        return Fetched.New(release)
    }
}

/** An address on the same network: a private IPv4 address, localhost or a .local name. */
internal fun isLocal(url: String): Boolean {
    val host = url.substringAfter("://").substringBefore('/').substringBefore(':').lowercase()
    val n = host.split('.').map { it.toIntOrNull() ?: return host == "localhost" || host.endsWith(".local") }
    return n.size == 4 && (n[0] == 10 || n[0] == 127 || (n[0] == 192 && n[1] == 168) || (n[0] == 172 && n[1] in 16..31) || (n[0] == 169 && n[1] == 254))
}

internal fun encode(text: String): String = buildString {
    for (b in text.encodeToByteArray()) {
        val c = b.toInt().and(0xFF)
        val ch = c.toChar()
        if (ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch in "-_~") append(ch)
        else if (ch == '.') append(if (text == "." || text == "..") "%2E" else ".")
        else append('%').append("0123456789ABCDEF"[c shr 4]).append("0123456789ABCDEF"[c and 15])
    }
}

/** Plain http is allowed only for a computer on the same desk or Wi-Fi. */
internal fun checkAddress(name: String, url: String): String {
    val clean = url.trim().trimEnd('/')
    if (clean.startsWith("https://")) return clean
    val host = clean.removePrefix("http://").substringBefore('/').substringBefore(':')
    val near = clean.startsWith("http://") && (host == "localhost" || host.endsWith(".local") || Regex("""(127|10)(\.\d{1,3}){3}|192\.168(\.\d{1,3}){2}|172\.(1[6-9]|2\d|3[01])(\.\d{1,3}){2}""").matches(host))
    require(near) { "$name has to start with https:// (http:// works only for a computer on your own network). It is \"$url\"." }
    return clean
}

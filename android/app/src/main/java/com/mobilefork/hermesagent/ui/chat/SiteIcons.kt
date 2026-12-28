package com.mobilefork.hermesagent.ui.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.mobilefork.hermesagent.data.HermesNetworkPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/** A website's icon. [seeThrough] when its corners are empty; one that is not can fill a whole circle. */
internal class SiteIcon(val picture: ImageBitmap, val seeThrough: Boolean)

/**
 * The small icon each website shows for itself, asked from that website and nobody else, and kept on the
 * phone so that it is asked for once.
 */
internal object SiteIcons {
    private const val FOLDER = "site-icons"
    private const val KEEP_MS = 30L * 24 * 60 * 60 * 1000
    private const val ASK_AGAIN_MS = 10L * 60 * 1000
    private const val MOST_PAGE_BYTES = 256 * 1024
    private const val MOST_ICON_BYTES = 512 * 1024
    private const val SIDE = 96
    // Some websites answer only to something that calls itself a browser, as the app's own browser does.
    private const val AGENT = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36"

    private val known = ConcurrentHashMap<String, SiteIcon>()
    private val missed = ConcurrentHashMap<String, Long>()
    private val asking = ConcurrentHashMap<String, Mutex>()

    /** Reads an address: its bytes, or null. Tests put their own website here. */
    internal var read: (address: String, most: Int) -> ByteArray? = ::readFrom

    /** What is in memory already, for the first frame. */
    fun ready(site: String): SiteIcon? = known[site]

    suspend fun of(context: Context, site: String): SiteIcon? {
        known[site]?.let { return it }
        if (!isWebsite(site)) return null
        return withContext(Dispatchers.IO) {
            // Two dots of the same website wait for one answer.
            asking.getOrPut(site) { Mutex() }.withLock {
                known[site] ?: load(context.applicationContext, site)?.also { known[site] = it }
            }
        }
    }

    private fun load(context: Context, site: String): SiteIcon? {
        val kept = File(File(context.cacheDir, FOLDER), "$site.png")
        if (kept.isFile && System.currentTimeMillis() - kept.lastModified() < KEEP_MS) {
            BitmapFactory.decodeFile(kept.path)?.let { return icon(it) }
        }
        if (HermesNetworkPolicy.isExternalNetworkBlocked(context, "https://$site/")) return null
        val now = SystemClock.elapsedRealtime()
        if (missed[site]?.let { now - it < ASK_AGAIN_MS } == true) return null
        val picture = ask(site)
        if (picture == null) {
            missed[site] = now
            return null
        }
        runCatching {
            kept.parentFile?.mkdirs()
            kept.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return icon(picture)
    }

    /** The icons the website names on its first page, the best size first; then the one every website may have. */
    private fun ask(site: String): Bitmap? {
        val home = "https://$site/"
        val named = read(home, MOST_PAGE_BYTES)?.let { namedIcons(String(it, Charsets.UTF_8), home) }.orEmpty()
        return (named.take(3) + (home + "favicon.ico")).distinct().firstNotNullOfOrNull { address -> read(address, MOST_ICON_BYTES)?.let(::decode) }
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        if (size.outWidth <= 1 || size.outHeight <= 1) return null
        val step = generateSequence(1) { it * 2 }.first { size.outWidth / (it * 2) < SIDE || size.outHeight / (it * 2) < SIDE }
        val whole = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = step }) ?: return null
        val longest = maxOf(whole.width, whole.height)
        if (longest <= SIDE) return whole
        return Bitmap.createScaledBitmap(whole, (whole.width * SIDE / longest).coerceAtLeast(1), (whole.height * SIDE / longest).coerceAtLeast(1), true)
    }

    private fun icon(picture: Bitmap): SiteIcon {
        val right = picture.width - 1
        val bottom = picture.height - 1
        val corners = listOf(0 to 0, right to 0, 0 to bottom, right to bottom)
        return SiteIcon(picture.asImageBitmap(), seeThrough = picture.width != picture.height || corners.any { (x, y) -> picture.getPixel(x, y) ushr 24 < 0x80 })
    }

    private fun readFrom(address: String, most: Int): ByteArray? = runCatching {
        val url = URL(address)
        // A name on the web that leads into the home network is not a website.
        if (InetAddress.getAllByName(url.host).any { it.isLoopbackAddress || it.isSiteLocalAddress || it.isLinkLocalAddress || it.isAnyLocalAddress }) return null
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 6_000
            connection.readTimeout = 6_000
            connection.setRequestProperty("User-Agent", AGENT)
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            connection.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val part = ByteArray(16 * 1024)
                while (out.size() < most) {
                    val count = input.read(part, 0, minOf(part.size, most - out.size()))
                    if (count < 0) break
                    out.write(part, 0, count)
                }
                out.toByteArray()
            }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    internal fun forget() {
        known.clear()
        missed.clear()
    }
}

private val LINK_TAG = Regex("""<link\b[^>]*+>""", RegexOption.IGNORE_CASE)
private val WEBSITE = Regex("""^(?=.{4,253}$)([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z][a-z0-9-]{1,62}$""")
private val AT_HOME = Regex("""\.(local|lan|home|internal|localhost|test|arpa|invalid|example)$""")

/** A name on the public web: no port, no bare number, nothing of the home network. */
internal fun isWebsite(site: String): Boolean = WEBSITE.matches(site) && !AT_HOME.containsMatchIn(site)

/** The icon addresses in a page's head: those sharp enough for a small dot first, the smallest of them leading. */
internal fun namedIcons(html: String, home: String): List<String> = LINK_TAG.findAll(html).mapNotNull { tag ->
    val rel = attribute(tag.value, "rel").lowercase().split(' ')
    val touch = rel.any { it.startsWith("apple-touch-icon") }
    val href = attribute(tag.value, "href").replace("&amp;", "&")
    // A drawing (SVG) is not a picture the phone reads by itself.
    if ((!touch && "icon" !in rel) || href.isBlank() || href.startsWith("data:") || href.substringBefore('?').endsWith(".svg", ignoreCase = true) || "svg" in attribute(tag.value, "type")) return@mapNotNull null
    val address = runCatching { URL(URL(home), href).toString() }.getOrNull()?.takeIf { it.startsWith("https://") } ?: return@mapNotNull null
    val side = Regex("""\d+""").findAll(attribute(tag.value, "sizes")).mapNotNull { it.value.toIntOrNull() }.maxOrNull() ?: if (touch) 180 else 32
    address to side
}.toList().sortedBy { (_, side) -> if (side >= 48) side else 10_000 - side }.map { it.first }.distinct()

private fun attribute(tag: String, name: String): String =
    Regex("""\b$name\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+))""", RegexOption.IGNORE_CASE).find(tag)
        ?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }.orEmpty().trim()

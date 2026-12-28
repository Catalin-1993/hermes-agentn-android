package com.mobilefork.hermesagent.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import com.example.data.model.LibraryItem
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/** The words that really stand in a file of the library, never made up: what cannot be read answers with nothing. */
internal object DocumentText {
    private const val MAX_TEXT_BYTES = 2_000_000L
    private const val MAX_ROWS = 2_000
    private val TEXT_KINDS = setOf(
        "txt", "md", "markdown", "csv", "tsv", "json", "xml", "yaml", "yml", "html", "htm", "log", "ini", "toml", "env", "sh", "py", "kt", "kts", "java", "js", "ts", "tsx", "jsx",
        "css", "sql", "c", "h", "cpp", "rs", "go", "rb", "php", "swift", "gradle", "properties", "srt", "vtt", "ics", "tex",
    )

    fun canRead(file: File, mime: String = ""): Boolean = file.extension.lowercase().let { it in TEXT_KINDS || it in setOf("docx", "xlsx", "pptx", "odt", "pdf") } || mime.startsWith("text/")

    /** Tables come out as rows of cells, so that a page can show them as a table. */
    fun table(file: File): List<List<String>>? = runCatching {
        when (file.extension.lowercase()) {
            "csv" -> separated(readText(file) ?: return null, if ((readText(file) ?: "").lineSequence().firstOrNull().orEmpty().count { it == ';' } > 1) ';' else ',')
            "tsv" -> separated(readText(file) ?: return null, '\t')
            "xlsx" -> sheet(file)
            else -> null
        }?.takeIf { rows -> rows.isNotEmpty() }
    }.getOrNull()

    fun of(file: File, mime: String = ""): String = runCatching {
        when (file.extension.lowercase()) {
            "docx" -> zipped(file, "word/document.xml") { paragraphs(it, paragraph = "p", words = "t") }
            "odt" -> zipped(file, "content.xml") { paragraphs(it, paragraph = "p", words = null) }
            "pptx" -> slides(file)
            "xlsx" -> sheet(file).joinToString("\n") { it.joinToString("\t").trimEnd() }
            "pdf" -> pdf(file)
            else -> if (canRead(file, mime)) readText(file).orEmpty() else ""
        }
    }.getOrDefault("").trim()

    fun of(item: LibraryItem): String = item.file()?.let { of(it, item.mimeType) }.orEmpty()

    private fun readText(file: File): String? {
        if (file.length() > MAX_TEXT_BYTES) return file.inputStream().use { String(it.readNBytesUpTo(MAX_TEXT_BYTES.toInt())) }
        val bytes = file.readBytes()
        // A file called .txt that holds something else is not shown as noise.
        if (bytes.take(4_000).count { it.toInt() == 0 } > 2 && !(bytes.size > 1 && (bytes[0].toInt() and 0xff) >= 0xfe)) return null
        return when {
            bytes.size > 1 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> String(bytes, Charsets.UTF_16LE).drop(1)
            bytes.size > 1 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> String(bytes, Charsets.UTF_16BE).drop(1)
            else -> String(bytes).removePrefix("\uFEFF")
        }
    }

    private fun InputStream.readNBytesUpTo(count: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (out.size() < count) {
            val read = read(buffer, 0, minOf(buffer.size, count - out.size()))
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun <T> zipped(file: File, name: String, read: (InputStream) -> T): T = ZipFile(file).use { zip -> zip.getInputStream(zip.getEntry(name)).use(read) }

    private fun parser(input: InputStream): XmlPullParser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser().apply { setInput(input, null) }

    /** The words of a written document, one line for each paragraph. [words] null means that all its text counts. */
    private fun paragraphs(input: InputStream, paragraph: String, words: String?): String {
        val xml = parser(input)
        val out = StringBuilder()
        var inWords = words == null
        var depth = 0
        while (xml.next() != XmlPullParser.END_DOCUMENT) {
            when (xml.eventType) {
                XmlPullParser.START_TAG -> when (xml.name) {
                    paragraph, "h" -> depth++
                    "tab" -> out.append('\t')
                    "br", "line-break" -> out.append('\n')
                    words -> inWords = true
                }
                XmlPullParser.TEXT -> if (inWords && depth > 0) out.append(xml.text)
                XmlPullParser.END_TAG -> when (xml.name) {
                    paragraph, "h" -> { depth--; out.append('\n') }
                    words -> inWords = false
                }
            }
        }
        return out.toString().replace(Regex("\n{3,}"), "\n\n")
    }

    private fun slides(file: File): String = ZipFile(file).use { zip ->
        zip.entries().asSequence().filter { Regex("ppt/slides/slide\\d+\\.xml").matches(it.name) }
            .sortedBy { it.name.filter(Char::isDigit).toInt() }
            .map { entry -> zip.getInputStream(entry).use { paragraphs(it, paragraph = "p", words = "t") }.trim() }
            .filter { it.isNotBlank() }.joinToString("\n\n")
    }

    /** The first sheet of a workbook. */
    private fun sheet(file: File): List<List<String>> = ZipFile(file).use { zip ->
        val shared = zip.getEntry("xl/sharedStrings.xml")?.let { entry -> zip.getInputStream(entry).use(::sharedWords) }.orEmpty()
        val first = zip.entries().asSequence().filter { Regex("xl/worksheets/sheet\\d+\\.xml").matches(it.name) }.minByOrNull { it.name.filter(Char::isDigit).toInt() } ?: return emptyList()
        val rows = ArrayList<List<String>>()
        zip.getInputStream(first).use { input ->
            val xml = parser(input)
            var row = ArrayList<String>()
            var kind = ""
            var column = 0
            var value = StringBuilder()
            var reading = false
            while (xml.next() != XmlPullParser.END_DOCUMENT && rows.size < MAX_ROWS) {
                when (xml.eventType) {
                    XmlPullParser.START_TAG -> when (xml.name) {
                        "row" -> row = ArrayList()
                        "c" -> {
                            kind = xml.getAttributeValue(null, "t").orEmpty()
                            column = xml.getAttributeValue(null, "r")?.takeWhile { it.isLetter() }?.fold(0) { at, letter -> at * 26 + (letter.uppercaseChar() - 'A' + 1) }?.minus(1) ?: row.size
                            value = StringBuilder()
                        }
                        "v", "t" -> reading = true
                    }
                    XmlPullParser.TEXT -> if (reading) value.append(xml.text)
                    XmlPullParser.END_TAG -> when (xml.name) {
                        "v", "t" -> reading = false
                        "c" -> {
                            while (row.size < column.coerceAtMost(200)) row += ""
                            row += if (kind == "s") shared.getOrElse(value.toString().toIntOrNull() ?: -1) { "" } else value.toString()
                        }
                        "row" -> rows += row
                    }
                }
            }
        }
        while (rows.isNotEmpty() && rows.last().all { it.isBlank() }) rows.removeAt(rows.lastIndex)
        rows
    }

    private fun sharedWords(input: InputStream): List<String> {
        val xml = parser(input)
        val out = ArrayList<String>()
        var word = StringBuilder()
        var reading = false
        while (xml.next() != XmlPullParser.END_DOCUMENT) {
            when (xml.eventType) {
                XmlPullParser.START_TAG -> if (xml.name == "si") word = StringBuilder() else if (xml.name == "t") reading = true
                XmlPullParser.TEXT -> if (reading) word.append(xml.text)
                XmlPullParser.END_TAG -> if (xml.name == "t") reading = false else if (xml.name == "si") out += word.toString()
            }
        }
        return out
    }

    internal fun separated(text: String, sign: Char): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var at = 0
        fun endCell() { row += cell.toString().trim(); cell.clear() }
        fun endRow() { endCell(); if (row.any { it.isNotEmpty() }) rows += row; row = ArrayList() }
        while (at < text.length && rows.size < MAX_ROWS) {
            val letter = text[at]
            when {
                quoted && letter == '"' && text.getOrNull(at + 1) == '"' -> { cell.append('"'); at++ }
                letter == '"' -> quoted = !quoted
                quoted -> cell.append(letter)
                letter == sign -> endCell()
                letter == '\n' -> endRow()
                letter != '\r' -> cell.append(letter)
            }
            at++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    /** Phones from Android 15 on can read a PDF's words; on older ones its pages are only pictures. */
    private fun pdf(file: File): String {
        if (Build.VERSION.SDK_INT < 35) return ""
        return PdfPages(file).use { pages -> (0 until pages.count.coerceAtMost(200)).map(pages::words).filter { it.isNotBlank() }.joinToString("\n\n") }
    }
}

/** The pages of a PDF, drawn one at a time, as the phone's reader allows. */
internal class PdfPages(file: File) : AutoCloseable {
    private val reader = PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY))
    val count: Int get() = reader.pageCount

    /** Its height for a width of one. */
    @Synchronized
    fun shape(index: Int): Float = reader.openPage(index).use { it.height.toFloat() / it.width.coerceAtLeast(1) }

    @Synchronized
    fun draw(index: Int, width: Int): Bitmap = reader.openPage(index).use { page ->
        val bitmap = Bitmap.createBitmap(width, (width.toFloat() * page.height / page.width.coerceAtLeast(1)).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        bitmap
    }

    @Synchronized
    fun words(index: Int): String {
        if (Build.VERSION.SDK_INT < 35) return ""
        return runCatching { reader.openPage(index).use { page -> page.textContents.joinToString("\n") { it.text } } }.getOrDefault("")
    }

    @Synchronized
    override fun close() = reader.close()
}

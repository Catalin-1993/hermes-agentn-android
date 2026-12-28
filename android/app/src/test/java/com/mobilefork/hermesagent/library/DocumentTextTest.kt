package com.mobilefork.hermesagent.library

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DocumentTextTest {
    private val dir = File.createTempFile("documents", "").let { it.delete(); it.mkdirs(); it }

    @After
    fun clean() { dir.deleteRecursively() }

    private fun zip(name: String, vararg parts: Pair<String, String>) = File(dir, name).apply {
        ZipOutputStream(outputStream()).use { out -> parts.forEach { (path, text) -> out.putNextEntry(ZipEntry(path)); out.write(text.toByteArray()); out.closeEntry() } }
    }

    @Test
    fun aWordDocumentGivesItsOwnWords() {
        val w = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\""
        val file = zip("a.docx", "word/document.xml" to "<w:document $w><w:body><w:p><w:r><w:t>Bună </w:t></w:r><w:r><w:t>ziua</w:t></w:r></w:p><w:p><w:r><w:instrText>PAGE</w:instrText></w:r><w:r><w:t>Al doilea</w:t></w:r></w:p></w:body></w:document>")
        assertEquals("Bună ziua\nAl doilea", DocumentText.of(file))
    }

    @Test
    fun aWorkbookGivesItsRowsWithEveryCellInItsColumn() {
        val file = zip(
            "a.xlsx",
            "xl/sharedStrings.xml" to "<sst><si><t>Nume</t></si><si><r><t>Pr</t></r><r><t>eț</t></r></si></sst>",
            "xl/worksheets/sheet1.xml" to "<worksheet><sheetData><row r=\"1\"><c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"C1\" t=\"s\"><v>1</v></c></row><row r=\"2\"><c r=\"A2\" t=\"inlineStr\"><is><t>Pix</t></is></c><c r=\"C2\"><v>3.5</v></c></row></sheetData></worksheet>",
        )
        assertEquals(listOf(listOf("Nume", "", "Preț"), listOf("Pix", "", "3.5")), DocumentText.table(file))
    }

    @Test
    fun slidesComeInTheirOrder() {
        fun slide(text: String) = "<p:sld xmlns:p=\"p\" xmlns:a=\"a\"><a:p><a:r><a:t>$text</a:t></a:r></a:p></p:sld>"
        val file = zip("a.pptx", "ppt/slides/slide10.xml" to slide("zece"), "ppt/slides/slide2.xml" to slide("doi"), "ppt/slides/slide1.xml" to slide("unu"))
        assertEquals("unu\n\ndoi\n\nzece", DocumentText.of(file))
    }

    @Test
    fun aTableOfWordsMayHoldCommasAndQuotes() {
        assertEquals(listOf(listOf("a", "b, c"), listOf("spune \"da\"", "")), DocumentText.separated("a,\"b, c\"\r\n\"spune \"\"da\"\"\",\n", ','))
        val file = File(dir, "a.csv").apply { writeText("nume;preț;loc\npix;3,5;raft") }
        assertEquals(listOf("pix", "3,5", "raft"), DocumentText.table(file)?.get(1))
    }

    @Test
    fun whatCannotBeReadSaysNothingInsteadOfNoise() {
        assertEquals("", DocumentText.of(File(dir, "a.pdf").apply { writeBytes(byteArrayOf(0x25, 0x50, 0x44, 0x46, 0, 1, 2, 0, 0, 0)) }))
        assertEquals("", DocumentText.of(File(dir, "b.docx").apply { writeText("nu e zip") }))
        assertEquals("", DocumentText.of(File(dir, "c.txt").apply { writeBytes(ByteArray(200)) }))
        assertEquals("", DocumentText.of(File(dir, "d.bin").apply { writeText("abc") }))
        assertNull(DocumentText.table(File(dir, "e.txt").apply { writeText("a,b") }))
        assertEquals("text", DocumentText.of(File(dir, "f.txt").apply { writeText("text\n") }))
    }
}

package eu.kanade.tachiyomi.ui.reader.epub

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

class TextPublicationTest {
    @TempDir
    lateinit var temp: File

    @Test
    fun chaptersAndEscaping() {
        val f = temp.resolve("test.epub")
        TextPublication.write(f, "书 & 画", "test", "第一章 晨\n风 & <雨>\n# 第二章\n晴天")
        ZipFile(f).use { z ->
            assertEquals("mimetype", z.entries().nextElement().name)
            assertEquals(0, z.getEntry("mimetype").method)
            val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            for (name in listOf("META-INF/container.xml", "book.opf", "nav.xhtml", "1.xhtml", "2.xhtml")) {
                val doc = z.getInputStream(z.getEntry(name)).use { parser.parse(it) }
                if (name == "1.xhtml") assertTrue(doc.documentElement.textContent.contains("风 & <雨>"))
                if (name == "book.opf") assertEquals(2, doc.getElementsByTagName("itemref").length)
            }
        }
    }

    @Test
    fun rejectEmptyOrBinaryText() {
        listOf("   ", "\u0000binary").forEach { input ->
            assertThrows(IllegalArgumentException::class.java) {
                TextPublication.write(temp.resolve("test.epub"), "test", "test", input)
            }
        }
    }
}

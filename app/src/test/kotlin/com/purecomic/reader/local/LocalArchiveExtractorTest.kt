package com.purecomic.reader.local

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LocalArchiveExtractorTest {
    private lateinit var tempRoot: File

    @Before
    fun setUp() {
        tempRoot = Files.createTempDirectory("purecomic_zip_test").toFile()
    }

    @After
    fun tearDown() {
        tempRoot.deleteRecursively()
    }

    @Test
    fun extractsMultiChapterCbzSortedNaturallyWithNoMedia() {
        val zipBytes = buildZip(
            "MyComic/第10话/10.jpg" to "img10",
            "MyComic/第10话/2.jpg" to "img2",
            "MyComic/第2话/1.png" to "c2p1",
            "__MACOSX/._junk.jpg" to "junk",
        )
        val target = File(tempRoot, "extract_ok")
        LocalArchiveExtractor.extractZipSafely(ByteArrayInputStream(zipBytes), target)
        val comic = LocalArchiveExtractor.scanComicDirectory(target, "MyComic")

        assertTrue(File(target, ".nomedia").exists())
        assertEquals(listOf("第2话", "第10话"), comic.chapters.map { it.title })
        assertEquals(
            listOf("MyComic/第10话/2.jpg", "MyComic/第10话/10.jpg"),
            comic.chapters[1].pageFiles,
        )
    }

    @Test
    fun blocksZipSlipPathTraversalAttack() {
        val zipBytes = buildZip(
            "../../evil.txt" to "pwned",
        )
        val target = File(tempRoot, "nested/extract_safe")
        val evilOutside = File(tempRoot, "evil.txt")

        var thrown: Throwable? = null
        try {
            LocalArchiveExtractor.extractZipSafely(ByteArrayInputStream(zipBytes), target)
        } catch (t: Throwable) {
            thrown = t
        }
        assertTrue("Expected SecurityException for Zip Slip entry, got $thrown", thrown is SecurityException)
        assertFalse("Evil file must never be created outside target dir", evilOutside.exists())
    }

    private fun buildZip(vararg entries: Pair<String, String>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }
}

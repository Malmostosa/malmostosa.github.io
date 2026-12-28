package com.malmostosa

import com.malmostosa.core.ExportParser
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Follower lists from an HTML export; incr_d.zip holds the same pages tests/test_merge.py reads (incremental_fixture.export_html). */
class HtmlExportTest {
    private val pages = HashMap<String, String>().apply {
        HtmlExportTest::class.java.getResourceAsStream("/incr_d.zip")!!.use { ExportParser.readZip(it) { path, text -> put(path.substringAfterLast("/"), text) } }
    }
    private fun res(name: String) = pages[name]!!

    @Test fun reads_followers_and_following() {
        val f = ExportParser.peopleFromHtml(res("followers_1.html"))
        assertEquals(listOf("a", "bb", "e"), f.keys.sorted())
        assertEquals(1798129140L, f["e"])                 // dic 24, 2026 4:19 pm, read as UTC
        val g = ExportParser.peopleFromHtml(res("following.html"))
        assertEquals(1798068360L, g["yy"])                // English month names too
    }

    @Test fun builder_marks_html_format() {
        val b = ExportParser.Builder()
        b.add("connections/followers_and_following/followers_1.html", res("followers_1.html"))
        b.add("connections/followers_and_following/following.html", res("following.html"))
        assertEquals("html", b.followFormat)
        val d = b.build()
        assertEquals(3, d.followers.size); assertEquals(3, d.following.size)
    }

    /** Optional: REAL_HTML_EXPORT=<zip>, REAL_HTML_COUNTS="followers,following" from the Python reader. Never committed. */
    @Test fun real_html_export() {
        val zip = System.getenv("REAL_HTML_EXPORT"); val counts = System.getenv("REAL_HTML_COUNTS")
        assumeTrue(zip != null && counts != null)
        val b = ExportParser.Builder()
        File(zip!!).inputStream().use { ExportParser.readZip(it, b::add) }
        val d = b.build()
        assertEquals(counts, "${d.followers.size},${d.following.size}")
    }
}

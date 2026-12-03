package com.daniellucas.dlnotes

import com.daniellucas.dlnotes.sync.LicenseManager
import com.daniellucas.dlnotes.ui.*
import org.junit.Assert.*
import org.junit.Test

class DLNotesCoreUnitTest {

    @Test
    fun namedBookmarks_parsesLegacyAndNamedFormats() {
        val legacy = parseNamedBookmarks("0, 4, 12")
        assertEquals(mapOf(0 to "", 4 to "", 12 to ""), legacy)

        val named = parseNamedBookmarks("0:Art. 37 CF|4:Prazos|12")
        assertEquals("Art. 37 CF", named[0])
        assertEquals("Prazos", named[4])
        assertEquals("", named[12])

        val roundTrip = serializeNamedBookmarks(mapOf(10 to "Resumo | Final", 2 to "Intro:1"))
        val parsed = parseNamedBookmarks(roundTrip)
        assertEquals("Intro-1", parsed[2])
        assertEquals("Resumo   Final", parsed[10])
    }

    @Test
    fun autoLinkHtml_linksPlainUrlsAndPreservesExistingAnchors() {
        val input = "Veja https://daniellucas2025.github.io e www.google.com."
        val linked = autoLinkHtml(input)
        assertTrue(linked.contains("""<a href="https://daniellucas2025.github.io">https://daniellucas2025.github.io</a>"""))
        assertTrue(linked.contains("""<a href="https://www.google.com">www.google.com</a>."""))

        val alreadyLinked = """<a href="https://example.com">https://example.com</a>"""
        assertEquals(alreadyLinked, autoLinkHtml(alreadyLinked))
    }

    @Test
    fun licenseOfflineCode_isDeterministicAndCaseInsensitive() {
        val c1 = LicenseManager.computeOfflineCode("Usuario@Exemplo.com")
        val c2 = LicenseManager.computeOfflineCode("  usuario@exemplo.com ")
        assertEquals(c1, c2)
        assertTrue(c1.matches(Regex("^DLN-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}$")))
    }

    @Test
    fun strokes_roundTripSerializationPreservesData() {
        val original = listOf(
            InkStroke(
                pen = PenType.HIGHLIGHTER,
                color = 0xFFFEF08A.toInt(),
                width = 24f,
                points = listOf(InkPoint(10f, 20f, 0.5f), InkPoint(120f, 20f, 0.8f)),
                alpha = 0.45f,
                recordedAtMs = 15400L
            )
        )
        val raw = serializeStrokes(original)
        assertTrue(raw.isNotBlank())
        val restored = deserializeStrokes(raw)
        assertEquals(1, restored.size)
        assertEquals(PenType.HIGHLIGHTER, restored[0].pen)
        assertEquals(0xFFFEF08A.toInt(), restored[0].color)
        assertEquals(2, restored[0].points.size)
        assertEquals(15400L, restored[0].recordedAtMs)
    }

    @Test
    fun extractTags_findsUniqueLowercaseHashtags() {
        val tags = extractTags("Estudar #Direito e #revisar hoje #Direito")
        assertEquals("direito revisar", tags)
    }

    @Test
    fun markdownTable_roundTripsRowsAndCols() {
        val rows = listOf(listOf("Artigo", "Prazo"), listOf("Art. 37", "30 dias"))
        val md = tableToMarkdown(rows)
        val parsed = parseMarkdownTable(md)
        assertNotNull(parsed)
        assertEquals(2, parsed!!.size)
        assertEquals(listOf("Artigo", "Prazo"), parsed[0])
        assertEquals(listOf("Art. 37", "30 dias"), parsed[1])
    }
}

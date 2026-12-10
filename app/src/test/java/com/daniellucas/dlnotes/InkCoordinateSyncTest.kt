package com.daniellucas.dlnotes

import com.daniellucas.dlnotes.ui.*
import org.junit.Assert.*
import org.junit.Test

class InkCoordinateSyncTest {

    @Test
    fun canonicalStroke_mapsIdenticallyFromTabletToPhone() {
        val tabletPageW = 1600f
        val tabletInset = 16f
        val phonePageW = 1080f
        val phoneInset = 24f

        // Frase grifada a 25%..75% da largura e 30% da altura de uma folha A4 (aspect 1:1.414) no tablet
        val tabletPageH = tabletPageW * 1.414f
        val startTablet = InkPoint(tabletInset + tabletPageW * 0.25f, tabletPageH * 0.30f, 0.8f)
        val endTablet = InkPoint(tabletInset + tabletPageW * 0.75f, tabletPageH * 0.30f, 0.8f)

        val canonical = docPointsToCanonicalStroke(
            pen = PenType.HIGHLIGHTER,
            color = 0xFFFFFF00.toInt(),
            widthPx = 28f,
            docPoints = listOf(startTablet, endTablet),
            alpha = 1f,
            filled = false,
            recordedAtMs = -1L,
            lineStyle = StrokeLineStyle.SOLID,
            pageContentWidthPx = tabletPageW,
            pageHorizontalInsetPx = tabletInset,
        )

        assertEquals(CANONICAL_INK_WIDTH, canonical.refWidth, 0.001f)
        assertEquals(250f, canonical.points[0].x, 0.01f)
        assertEquals(750f, canonical.points[1].x, 0.01f)

        // Renderizando no celular: deve cair exatamente em 25%..75% da largura e 30% da altura da folha A4 do celular
        val phonePageH = phonePageW * 1.414f
        val startPhone = strokePointToDoc(canonical.points[0], canonical, phonePageW, phoneInset)
        val endPhone = strokePointToDoc(canonical.points[1], canonical, phonePageW, phoneInset)

        assertEquals(phoneInset + phonePageW * 0.25f, startPhone.x, 0.05f)
        assertEquals(phoneInset + phonePageW * 0.75f, endPhone.x, 0.05f)
        assertEquals(phonePageH * 0.30f, startPhone.y, 0.05f)
        assertEquals(phonePageH * 0.30f, endPhone.y, 0.05f)
    }

    @Test
    fun legacyStroke_withoutRefWidth_preservesRawCoordinates() {
        val legacy = InkStroke(
            pen = PenType.BALLPOINT,
            color = 0xFF000000.toInt(),
            width = 5f,
            points = listOf(InkPoint(420f, 910f, 0.5f)),
            refWidth = 0f,
        )
        val mapped = strokePointToDoc(legacy.points[0], legacy, pageContentWidthPx = 1080f, pageHorizontalInsetPx = 24f)
        assertEquals(420f, mapped.x, 0.001f)
        assertEquals(910f, mapped.y, 0.001f)
    }

    @Test
    fun eraseHitTest_hitsTabletNormalizedStrokeOnPhone() {
        val tabletPageW = 1600f
        val tabletInset = 16f
        val phonePageW = 1080f
        val phoneInset = 24f

        val canonical = docPointsToCanonicalStroke(
            pen = PenType.HIGHLIGHTER,
            color = 0xFFFFFF00.toInt(),
            widthPx = 24f,
            docPoints = listOf(
                InkPoint(tabletInset + 400f, 800f, 0.5f),
                InkPoint(tabletInset + 1200f, 800f, 0.5f),
            ),
            alpha = 1f,
            filled = false,
            recordedAtMs = -1L,
            lineStyle = StrokeLineStyle.SOLID,
            pageContentWidthPx = tabletPageW,
            pageHorizontalInsetPx = tabletInset,
        )

        val midPhoneX = phoneInset + phonePageW * 0.50f
        val midPhoneY = 800f * (phonePageW / tabletPageW)
        val remaining = eraseHitTest(
            strokes = listOf(canonical),
            x = midPhoneX,
            y = midPhoneY,
            radius = 26f,
            areaMode = true,
            highlighterOnly = true,
            pageContentWidthPx = phonePageW,
            pageHorizontalInsetPx = phoneInset,
        )
        assertTrue("Borracha no celular deve acertar o grifo feito no tablet na posição escalada", remaining.isEmpty())
    }

    @Test
    fun wavyUnderline_generatesSmoothOscillatingSamples() {
        val pts = listOf(InkPoint(0f, 100f, 0.5f), InkPoint(120f, 100f, 0.5f))
        val samples = buildWavySampleOffsets(pts, amplitude = 4f, wavelength = 20f)
        assertTrue(samples.size >= 20)
        assertTrue(samples.any { it.y > 102f })
        assertTrue(samples.any { it.y < 98f })
    }

    @Test
    fun pdfTextSelection_mergesLinesExpandsSentenceAndBuildsAiUrls() {
        val words = listOf(
            PdfTextWord(0, "Art.", PdfNormRect(0.10f, 0.20f, 0.16f, 0.22f)),
            PdfTextWord(1, "37.", PdfNormRect(0.17f, 0.20f, 0.22f, 0.22f)),
            PdfTextWord(2, "A", PdfNormRect(0.24f, 0.20f, 0.26f, 0.22f)),
            PdfTextWord(3, "administração", PdfNormRect(0.27f, 0.20f, 0.45f, 0.22f)),
            PdfTextWord(4, "pública.", PdfNormRect(0.10f, 0.25f, 0.24f, 0.27f)),
        )
        assertEquals(3, findNearestPdfWordIndex(words, 0.35f, 0.21f))
        val (s, e) = expandPdfSelectionToSentence(words, 3)
        assertEquals(2, s)
        assertEquals(4, e)

        val sel = PdfTextSelection(0, words, s, e)
        assertEquals("A administração pública.", sel.selectedText)
        assertEquals(2, sel.lineRects.size)

        assertTrue(buildPdfWebSearchUrl(PdfWebSearchProvider.CHATGPT, sel.selectedText).startsWith("https://chatgpt.com/?q="))
        assertTrue(buildPdfWebSearchUrl(PdfWebSearchProvider.GEMINI, sel.selectedText).startsWith("https://gemini.google.com/app?q="))
        assertTrue(buildPdfWebSearchUrl(PdfWebSearchProvider.GOOGLE, sel.selectedText).startsWith("https://www.google.com/search?q="))
        assertTrue(buildPdfWebSearchUrl(PdfWebSearchProvider.BING, sel.selectedText).startsWith("https://www.bing.com/search?q="))
        assertTrue(buildPdfWebSearchUrl(PdfWebSearchProvider.DICTIONARY, sel.selectedText).contains("significado+de+"))
        assertEquals(4, findClosestPdfWordForDrag(words, 0.90f, 0.95f))
    }

    @Test
    fun pdfInternalLinks_resolvesHitAndIgnoresMiss() {
        val links = listOf(
            PdfInternalLink(PdfNormRect(0.10f, 0.20f, 0.50f, 0.24f), targetSrcPage = 11, uri = null),
            PdfInternalLink(PdfNormRect(0.10f, 0.80f, 0.45f, 0.84f), targetSrcPage = null, uri = "https://example.com"),
        )
        assertEquals(11, findPdfLinkAt(links, 0.30f, 0.22f)?.targetSrcPage)
        assertEquals("https://example.com", findPdfLinkAt(links, 0.25f, 0.82f)?.uri)
        assertNull(findPdfLinkAt(links, 0.90f, 0.50f))
    }

    @Test
    fun hiddenInkLayer_isProtectedFromEraser() {
        val mainStroke = InkStroke(PenType.BALLPOINT, 0xFF000000.toInt(), 4f, listOf(InkPoint(100f, 100f, 0.5f), InkPoint(140f, 100f, 0.5f)), layerId = 0)
        val answerStroke = InkStroke(PenType.BALLPOINT, 0xFF2563EB.toInt(), 4f, listOf(InkPoint(100f, 100f, 0.5f), InkPoint(140f, 100f, 0.5f)), layerId = 1)
        val afterErase = eraseHitTest(
            strokes = listOf(mainStroke, answerStroke),
            x = 120f,
            y = 100f,
            radius = 24f,
            areaMode = true,
            hiddenLayers = setOf(1),
        )
        assertEquals(1, afterErase.size)
        assertEquals(1, afterErase.first().layerId)
    }
}

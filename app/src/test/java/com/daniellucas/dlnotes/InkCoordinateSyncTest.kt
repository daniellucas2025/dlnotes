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
}

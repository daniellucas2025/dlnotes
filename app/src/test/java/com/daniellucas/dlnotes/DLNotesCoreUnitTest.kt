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

    @Test
    fun mindMapTreeOps_addChildAddSiblingAndDeleteWorkProperly() {
        val root = com.daniellucas.dlnotes.mindmap.MindMapNode(id = "root", text = "Direito")
        val child1 = com.daniellucas.dlnotes.mindmap.MindMapNode(id = "c1", text = "Constitucional")
        val withChild = com.daniellucas.dlnotes.mindmap.MindMapTreeOps.addChild(root, "root", child1)
        assertEquals(1, withChild.children.size)

        val sibling = com.daniellucas.dlnotes.mindmap.MindMapNode(id = "c2", text = "Administrativo")
        val withSibling = com.daniellucas.dlnotes.mindmap.MindMapTreeOps.addSibling(withChild, "c1", sibling)
        assertEquals(2, withSibling.children.size)
        assertEquals("Administrativo", withSibling.children[1].text)

        val afterDelete = com.daniellucas.dlnotes.mindmap.MindMapTreeOps.deleteNodes(withSibling, setOf("c1"))
        assertEquals(1, afterDelete.children.size)
        assertEquals("c2", afterDelete.children[0].id)
    }

    @Test
    fun mindMapFlashcards_generatesCardsFromTopicsAndNotes() {
        val leaf = com.daniellucas.dlnotes.mindmap.MindMapNode(id = "n2", text = "Art. 5º", noteBody = "Direitos e garantias fundamentais")
        val branch = com.daniellucas.dlnotes.mindmap.MindMapNode(id = "n1", text = "Constitucional", children = listOf(leaf))
        val root = com.daniellucas.dlnotes.mindmap.MindMapNode(id = "r", text = "Estudos", children = listOf(branch))

        val cards = buildMindMapFlashcards(root)
        assertEquals(3, cards.size)
        assertEquals("Mapa Mental", cards[0].category)
        assertTrue(cards[0].answer.contains("Constitucional"))
        assertTrue(cards[2].answer.contains("Direitos e garantias fundamentais"))
    }

    @Test
    fun workspaceList_parsesDeduplicatesAndFallsBackToPessoal() {
        assertEquals(listOf("Pessoal", "Estudos", "Trabalho"), parseWorkspaceList("Pessoal, Estudos, pessoal, , Trabalho"))
        assertEquals(listOf("Pessoal"), parseWorkspaceList("   ,  "))
    }

    @Test
    fun attachments_studyTapeAndTableRoundTripSerialization() {
        val original: List<NoteAttachment> = listOf(
            NoteAttachment.StudyTapeItem(pageIndex = 2, xNorm = 0.2f, yNorm = 0.4f, widthNorm = 0.35f, heightDp = 28f, revealed = false),
            NoteAttachment.TableItem(pageIndex = 1, rows = listOf(listOf("Tema", "Resumo"), listOf("Atos", "Autoexecutoriedade")))
        )
        val raw = serializeAttachments(original)
        val restored = deserializeAttachments(raw)
        assertEquals(2, restored.size)
        val tape = restored[0] as NoteAttachment.StudyTapeItem
        assertEquals(2, tape.pageIndex)
        assertFalse(tape.revealed)
        val table = restored[1] as NoteAttachment.TableItem
        assertEquals(2, table.rows.size)
        assertEquals("Autoexecutoriedade", table.rows[1][1])
    }

    @Test
    fun noteVersionHistory_roundTripsSnapshotsProperly() {
        val snaps = listOf(
            com.daniellucas.dlnotes.data.NoteVersionSnapshot(
                id = "s1",
                savedAt = 1700000000000L,
                title = "Resumo Aula 01",
                content = "<p>Texto inicial</p>",
                plain = "Texto inicial",
                paper = "RULED"
            )
        )
        val raw = com.daniellucas.dlnotes.data.NoteVersionHistoryStore.serializeSnapshots(snaps)
        val restored = com.daniellucas.dlnotes.data.NoteVersionHistoryStore.parseSnapshots(raw)
        assertEquals(1, restored.size)
        assertEquals("Resumo Aula 01", restored[0].title)
        assertEquals("RULED", restored[0].paper)
    }

    @Test
    fun userNoteTemplates_roundTripsTemplatesProperly() {
        val list = listOf(
            com.daniellucas.dlnotes.data.UserNoteTemplate(
                id = "t1",
                name = "Ficha de Jurisprudência",
                content = "<p>Tema / Julgado</p>",
                plain = "Tema / Julgado",
                paper = "GRID"
            )
        )
        val raw = com.daniellucas.dlnotes.data.UserNoteTemplatesStore.serializeTemplates(list)
        val restored = com.daniellucas.dlnotes.data.UserNoteTemplatesStore.parseTemplates(raw)
        assertEquals(1, restored.size)
        assertEquals("Ficha de Jurisprudência", restored[0].name)
        assertEquals("GRID", restored[0].paper)
    }

    @Test
    fun studyTapeHitTest_detectsMiddleOfStraightLineAndRejectsFarPoints() {
        val tape = InkStroke(
            pen = PenType.TAPE,
            color = 0xFFEC4899.toInt(),
            width = 24f,
            points = listOf(InkPoint(100f, 200f, 0.5f), InkPoint(500f, 200f, 0.5f)),
            alpha = 0.96f
        )
        assertTrue(isPointNearTapeStroke(tape, 300f, 205f))
        assertFalse(isPointNearTapeStroke(tape, 300f, 290f))
        val nonTape = tape.copy(pen = PenType.BALLPOINT)
        assertFalse(isPointNearTapeStroke(nonTape, 300f, 200f))
    }

    @Test
    fun pdfSearchNormalization_handlesAccentsAndCaseInsensitivity() {
        assertEquals("constituicao federal", normalizeForSearch("Constituição Federal"))
        assertEquals("acao direta", normalizeForSearch("Ação Direta"))
    }

    @Test
    fun mindMapFlashcards_skipsLeafNodesWithoutNotes() {
        val leafEmpty = com.daniellucas.dlnotes.mindmap.MindMapNode(id = "l1", text = "Sem nota")
        val root = com.daniellucas.dlnotes.mindmap.MindMapNode(id = "r", text = "Raiz", children = listOf(leafEmpty))
        val cards = buildMindMapFlashcards(root)
        assertEquals(1, cards.size)
        assertEquals("Raiz", cards[0].prompt)
    }

    @Test
    fun outlineHeadings_extractsHtmlAndMarkdownHeadings() {
        val html = "<h1>Capítulo 1</h1><p>Texto</p><h2>Seção 1.1</h2><h3>Detalhe</h3>"
        val headings = extractOutlineHeadingsFromHtml(html)
        assertEquals(3, headings.size)
        assertEquals(1, headings[0].level)
        assertEquals("Capítulo 1", headings[0].text)
        assertEquals(2, headings[1].level)
        assertEquals(3, headings[2].level)

        val mdHeadings = extractOutlineHeadingsFromHtml("", "# Título\n## Subtítulo")
        assertEquals(2, mdHeadings.size)
        assertEquals("Título", mdHeadings[0].text)
    }

    @Test
    fun mindMapIndentedList_parsesNestedHierarchyProperly() {
        val input = """
            - Direito Administrativo
              - Atos Administrativos
                - Atributos
              - Poderes
            - Direito Constitucional
        """.trimIndent()
        val roots = com.daniellucas.dlnotes.mindmap.MindMapImportExport.parseIndentedTextToNodes(input)
        assertEquals(2, roots.size)
        assertEquals("Direito Administrativo", roots[0].text)
        assertEquals(2, roots[0].children.size)
        assertEquals("Atributos", roots[0].children[0].children[0].text)
        assertEquals("Direito Constitucional", roots[1].text)
    }

    @Test
    fun findLineStartOffset_returnsStartOfClickedLine() {
        val sample = "Linha 0\nLinha 1\nLinha 2"
        assertEquals(0, findLineStartOffset(sample, 0))
        assertEquals(8, findLineStartOffset(sample, 1))
        assertEquals(16, findLineStartOffset(sample, 2))
        assertEquals(sample.length, findLineStartOffset(sample, 10))
    }

    @Test
    fun straightenSelectedStrokes_levelsTiltedHandwriting() {
        val tilted = listOf(
            InkStroke(
                pen = PenType.BALLPOINT,
                color = 0xFF000000.toInt(),
                width = 4f,
                points = listOf(
                    InkPoint(0f, 100f, 0.5f),
                    InkPoint(100f, 120f, 0.5f),
                    InkPoint(200f, 140f, 0.5f),
                )
            )
        )
        val aligned = straightenSelectedStrokes(tilted, setOf(0))
        val ys = aligned[0].points.map { it.y }
        val spread = (ys.maxOrNull() ?: 0f) - (ys.minOrNull() ?: 0f)
        assertTrue("Expected leveled strokes, spread was $spread", spread < 2f)
    }

    @Test
    fun virtualPaperTemplateFor_mapsPdfInsertedPageCodesProperly() {
        assertEquals(com.daniellucas.dlnotes.data.PaperTemplate.BLANK, virtualPaperTemplateFor(-1))
        assertEquals(com.daniellucas.dlnotes.data.PaperTemplate.LINED, virtualPaperTemplateFor(-2))
        assertEquals(com.daniellucas.dlnotes.data.PaperTemplate.GRID, virtualPaperTemplateFor(-3))
        assertEquals(com.daniellucas.dlnotes.data.PaperTemplate.DOTTED, virtualPaperTemplateFor(-4))
        assertEquals(com.daniellucas.dlnotes.data.PaperTemplate.CORNELL, virtualPaperTemplateFor(-5))
    }

    @Test
    fun virtualPaperShortLabel_returnsReadableNames() {
        assertEquals("Lisa", virtualPaperShortLabel(-1))
        assertEquals("Pautada", virtualPaperShortLabel(-2))
        assertEquals("Quadriculada", virtualPaperShortLabel(-3))
        assertEquals("Pontilhada", virtualPaperShortLabel(-4))
        assertEquals("Cornell", virtualPaperShortLabel(-5))
    }

    @Test
    fun computeStudyStreak_calculatesCurrentAndBestStreakAccurately() {
        val days = setOf(
            "2026-11-20", "2026-11-21", "2026-11-22", "2026-11-23", // best = 4
            "2026-12-03", "2026-12-04", "2026-12-05"               // current = 3
        )
        val (current, best) = computeStudyStreak(days, "2026-12-05")
        assertEquals(3, current)
        assertEquals(4, best)
    }

    @Test
    fun snapPointToRulerEdge_snapsHorizontalStrokeToNearestEdge() {
        val (sx, sy) = snapPointToRulerEdge(
            x = 200f,
            y = 468f, // 12px acima da borda superior (500 - 44 = 456)
            centerX = 200f,
            centerY = 500f,
            angleDeg = 0f,
            halfThicknessPx = 44f,
            snapThresholdPx = 36f
        )
        assertEquals(200f, sx, 0.01f)
        assertEquals(456f, sy, 0.01f)
    }

    @Test
    fun normalizeAndMaterializeElementStrokes_preservesDimensionsAndOffsets() {
        val raw = listOf(
            InkStroke(
                pen = PenType.BALLPOINT,
                color = 0xFF000000.toInt(),
                width = 4f,
                points = listOf(InkPoint(120f, 200f, 0.5f), InkPoint(180f, 250f, 0.5f))
            )
        )
        val (norm, w, h) = normalizeStrokesForElement(raw)
        assertEquals(60f, w, 0.01f)
        assertEquals(50f, h, 0.01f)
        assertEquals(0f, norm[0].points[0].x, 0.01f)
        assertEquals(0f, norm[0].points[0].y, 0.01f)

        val placed = materializeElementStrokes(norm, 30f, 40f)
        assertEquals(30f, placed[0].points[0].x, 0.01f)
        assertEquals(90f, placed[0].points[1].x, 0.01f)
        assertEquals(90f, placed[0].points[1].y, 0.01f)
    }

    @Test
    fun findBacklinksForNote_detectsIdLinksAndWikiRefsWhileIgnoringSelfAndTrash() {
        val target = com.daniellucas.dlnotes.data.Note(id = "note-target", title = "Direito Tributário")
        val refById = com.daniellucas.dlnotes.data.Note(
            id = "note-a",
            title = "Resumo CTN",
            attachments = "[{\"type\":\"link\",\"targetNoteId\":\"note-target\"}]"
        )
        val refByWiki = com.daniellucas.dlnotes.data.Note(
            id = "note-b",
            title = "Revisão Geral",
            content = "Ver também [[Direito Tributário]]"
        )
        val trashed = com.daniellucas.dlnotes.data.Note(
            id = "note-c",
            title = "Apagada",
            content = "dlnotes://note/note-target",
            deletedAt = 123456L
        )
        val unrelated = com.daniellucas.dlnotes.data.Note(id = "note-d", title = "Outra", content = "Nada")
        val result = findBacklinksForNote(target.id, target.title, listOf(target, refById, refByWiki, trashed, unrelated))
        assertEquals(setOf("note-a", "note-b"), result.map { it.id }.toSet())
    }

    @Test
    fun extractTextFromCursorParagraph_startsReadingFromCursorParagraph() {
        val text = "Primeiro parágrafo.\n\nSegundo parágrafo importante.\nTerceiro parágrafo."
        val cursorInSecond = text.indexOf("importante")
        val (paraIdx, slice) = extractTextFromCursorParagraph(text, cursorInSecond)
        assertEquals(1, paraIdx)
        assertTrue(slice.startsWith("Segundo parágrafo importante."))
        assertTrue(slice.contains("Terceiro parágrafo."))
    }

    @Test
    fun splitNoteParagraphs_ignoresBlankLines() {
        val paras = splitNoteParagraphs("  Linha 1 \n\n\n Linha 2 \n   \nLinha 3")
        assertEquals(listOf("Linha 1", "Linha 2", "Linha 3"), paras)
    }

    @Test
    fun computeAutoScrollDeltaPx_scalesLinearlyWithSpeedAndDensity() {
        val slow = computeAutoScrollDeltaPx(speedMultiplier = 0.5f, frameMs = 50L, densityScale = 2f)
        val normal = computeAutoScrollDeltaPx(speedMultiplier = 1.0f, frameMs = 50L, densityScale = 2f)
        val fast = computeAutoScrollDeltaPx(speedMultiplier = 2.0f, frameMs = 50L, densityScale = 2f)
        assertTrue(slow > 0f)
        assertEquals(normal, slow * 2f, 0.01f)
        assertEquals(fast, normal * 2f, 0.01f)
    }

    @Test
    fun tableItem_serializationPreservesPositionAndCustomColumnRowSizes() {
        val table = NoteAttachment.TableItem(
            id = "tbl-1",
            pageIndex = 2,
            rows = listOf(listOf("Matéria", "Peso"), listOf("Dir. Const.", "2")),
            xNorm = 0.12f,
            yNorm = 0.35f,
            widthFraction = 0.78f,
            colWeights = listOf(1.8f, 0.7f),
            rowHeights = listOf(44f, 62f),
            styleTheme = "GREEN"
        )
        val raw = serializeAttachments(listOf(table))
        val parsed = deserializeAttachments(raw).filterIsInstance<NoteAttachment.TableItem>().single()
        assertEquals(0.12f, parsed.xNorm, 0.001f)
        assertEquals(0.35f, parsed.yNorm, 0.001f)
        assertEquals(0.78f, parsed.widthFraction, 0.001f)
        assertEquals(listOf(1.8f, 0.7f), parsed.colWeights)
        assertEquals(listOf(44f, 62f), parsed.rowHeights)
        assertEquals("GREEN", parsed.styleTheme)
    }

    @Test
    fun textHistoryBuffer_undoesAndRedoesRichTextEditsProperly() {
        val hist = TextHistoryBuffer(maxEntries = 10)
        hist.reset("<p>Inicial</p>")
        assertFalse(hist.canUndo)

        hist.record("<p>Inicial editado</p>")
        hist.record("<p>Inicial editado mais</p>")
        assertTrue(hist.canUndo)
        assertFalse(hist.canRedo)

        val afterUndo1 = hist.undo("<p>Inicial editado mais</p>")
        assertEquals("<p>Inicial editado</p>", afterUndo1)
        assertTrue(hist.canRedo)

        val afterUndo2 = hist.undo(afterUndo1!!)
        assertEquals("<p>Inicial</p>", afterUndo2)
        assertFalse(hist.canUndo)

        val afterRedo = hist.redo(afterUndo2!!)
        assertEquals("<p>Inicial editado</p>", afterRedo)
    }

    @Test
    fun textHistoryBuffer_clearsRedoWhenNewEditArrives() {
        val hist = TextHistoryBuffer(maxEntries = 5)
        hist.reset("v1")
        hist.record("v2")
        val u = hist.undo("v2")
        assertEquals("v1", u)
        assertTrue(hist.canRedo)
        hist.record("v3")
        assertFalse(hist.canRedo)
        assertEquals("v1", hist.undo("v3"))
    }

    @Test
    fun primaryMindMapLayouts_containsEightDistinctCleanFormats() {
        val layouts = com.daniellucas.dlnotes.mindmap.PrimaryMindMapLayouts
        assertEquals(8, layouts.size)
        assertEquals(8, layouts.distinct().size)
        assertTrue(com.daniellucas.dlnotes.mindmap.MindMapLayoutType.CLASSIC in layouts)
        assertTrue(com.daniellucas.dlnotes.mindmap.MindMapLayoutType.ORG_CHART in layouts)
        assertTrue(com.daniellucas.dlnotes.mindmap.MindMapLayoutType.TIMELINE in layouts)
    }
}

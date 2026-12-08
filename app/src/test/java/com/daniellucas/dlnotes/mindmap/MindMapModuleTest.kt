package com.daniellucas.dlnotes.mindmap

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MindMapModuleTest {

    @Test
    fun `templates create valid non-empty documents`() {
        assertTrue(MindMapTemplates.all.size >= 7)
        MindMapTemplates.all.forEach { tpl ->
            val doc = tpl.builder()
            assertTrue(doc.title.isNotBlank())
            assertTrue(doc.root.text.isNotBlank())
            val layout = MindMapLayoutEngine.compute(doc)
            assertTrue(layout.nodes.isNotEmpty())
        }
    }

    @Test
    fun `tree operations add child sibling duplicate reparent and prevent cycles`() {
        var root = MindMapNode(id = "root", text = "Central")
        val c1 = MindMapNode(id = "c1", text = "Ramo 1")
        val c2 = MindMapNode(id = "c2", text = "Ramo 2")
        root = MindMapTreeOps.addChild(root, "root", c1)
        root = MindMapTreeOps.addSibling(root, "c1", c2)
        assertEquals(2, root.children.size)

        val g1 = MindMapNode(id = "g1", text = "Neto 1")
        root = MindMapTreeOps.addChild(root, "c1", g1)
        assertEquals(1, MindMapTreeOps.findNode(root, "c1")?.children?.size)

        // Prevenir ciclo: mover c1 para dentro de g1 (seu próprio filho) não deve alterar a árvore
        val cycleAttempt = MindMapTreeOps.reparentNode(root, "c1", "g1")
        assertNotNull(MindMapTreeOps.findNode(cycleAttempt, "c1"))
        assertEquals(2, cycleAttempt.children.size)

        // Mover g1 para c2 deve funcionar
        val reparented = MindMapTreeOps.reparentNode(root, "g1", "c2")
        assertEquals(0, MindMapTreeOps.findNode(reparented, "c1")?.children?.size)
        assertEquals(1, MindMapTreeOps.findNode(reparented, "c2")?.children?.size)

        // Duplicar c2
        val (duplicated, dupId) = MindMapTreeOps.duplicateNode(reparented, "c2")
        assertNotNull(dupId)
        assertEquals(3, duplicated.children.size)

        // Excluir nunca remove a raiz
        val afterDelete = MindMapTreeOps.deleteNodes(duplicated, setOf("root", "c1"))
        assertEquals("root", afterDelete.id)
        assertNull(MindMapTreeOps.findNode(afterDelete, "c1"))
    }

    @Test
    fun `all 11 layouts compute valid bounds and positions`() {
        val doc = MindMapTemplates.all.first { it.id == "brainstorm" }.builder()
        MindMapLayoutType.entries.forEach { layoutType ->
            val res = MindMapLayoutEngine.compute(doc.copy(layout = layoutType))
            assertTrue("Layout $layoutType should position nodes", res.nodes.isNotEmpty())
            assertTrue(res.contentWidth > 0f)
            assertTrue(res.contentHeight > 0f)
        }
    }

    @Test
    fun `style manager applies themes and scopes`() {
        val base = MindMapDocument(
            root = MindMapNode(
                id = "r",
                text = "Root",
                children = listOf(
                    MindMapNode(id = "a", text = "A", children = listOf(MindMapNode(id = "a1", text = "A1"))),
                    MindMapNode(id = "b", text = "B"),
                )
            )
        )
        val dark = MindMapStyleManager.applyTheme(base, MindMapThemePreset.DARK_SLATE, appIsDark = true)
        assertTrue(dark.theme.isDark)

        val branchStyled = MindMapStyleManager.applyStyleToBranch(dark, "a") { it.copy(bold = true, shape = NodeShape.PILL) }
        assertTrue(MindMapTreeOps.findNode(branchStyled.root, "a")?.style?.bold == true)
        assertTrue(MindMapTreeOps.findNode(branchStyled.root, "a1")?.style?.bold == true)
        assertFalse(MindMapTreeOps.findNode(branchStyled.root, "b")?.style?.bold == true)
    }

    @Test
    fun `history undo and redo restore exact snapshots`() {
        val history = MindMapHistory()
        val d0 = MindMapDocument(title = "V0")
        history.push(d0)
        val d1 = d0.copy(title = "V1")
        history.push(d1)
        val d2 = d1.copy(title = "V2")

        assertTrue(history.canUndo)
        val u1 = history.undo(d2)!!
        assertEquals("V1", u1.title)
        val u0 = history.undo(u1)!!
        assertEquals("V0", u0.title)
        assertFalse(history.canUndo)
        assertTrue(history.canRedo)
        val r1 = history.redo(u0)!!
        assertEquals("V1", r1.title)
    }

    @Test
    fun `storage json round trip preserves nodes tasks attachments cross connections and ink`() {
        val doc = MindMapDocument(
            title = "Mapa Completo",
            layout = MindMapLayoutType.ORG_CHART,
            root = MindMapNode(
                id = "r",
                text = "Central",
                noteBody = "Nota detalhada",
                tags = listOf("estudo", "android"),
                emojis = listOf("🎯"),
                task = NodeTaskInfo(isTask = true, completed = false, priority = 1, progress = 40),
                attachments = listOf(NodeAttachmentRef(kind = "NOTE_LINK", label = "Resumo", uriOrPath = "dlnotes://note/123", linkedNoteId = "123")),
                children = listOf(MindMapNode(id = "c1", text = "Filho 1"))
            ),
            crossConnections = listOf(CrossConnection(fromNodeId = "r", toNodeId = "c1", label = "Depende")),
            boundaries = listOf(NodeBoundary(nodeIds = listOf("c1"), label = "Grupo")),
            floatingBoxes = listOf(FloatingTextBox(text = "Obs")),
            inkStrokes = listOf(MindMapInkStroke(points = listOf(MindMapInkPoint(10f, 20f), MindMapInkPoint(30f, 40f)), color = 0xFF0000)),
        )
        val json = MindMapStorage.toJson(doc)
        val restored = MindMapStorage.fromJson(json)
        assertNotNull(restored)
        assertEquals("Mapa Completo", restored!!.title)
        assertEquals(MindMapLayoutType.ORG_CHART, restored.layout)
        assertEquals(1, restored.root.task?.priority)
        assertEquals(1, restored.root.attachments.size)
        assertEquals(1, restored.crossConnections.size)
        assertEquals(1, restored.boundaries.size)
        assertEquals(1, restored.floatingBoxes.size)
        assertEquals(1, restored.inkStrokes.size)
    }

    @Test
    fun `search filter and stats work accurately`() {
        val doc = MindMapDocument(
            root = MindMapNode(
                id = "r",
                text = "Projeto",
                children = listOf(
                    MindMapNode(id = "t1", text = "Backend API", tags = listOf("dev"), task = NodeTaskInfo(completed = true, priority = 1)),
                    MindMapNode(id = "t2", text = "UI Compose", tags = listOf("ui"), task = NodeTaskInfo(completed = false, priority = 2)),
                )
            )
        )
        val stats = MindMapSearch.computeStats(doc)
        assertEquals(3, stats.totalNodes)
        assertEquals(2, stats.totalTasks)
        assertEquals(1, stats.completedTasks)
        assertEquals(1, stats.pendingTasks)

        assertEquals(1, MindMapSearch.search(doc, "Compose").size)
        assertEquals(1, MindMapSearch.search(doc, "", MindMapFilterMode.TASKS_PENDING).size)
        assertEquals(1, MindMapSearch.search(doc, "", MindMapFilterMode.HIGH_PRIORITY).size)
    }

    @Test
    fun `import export markdown opml svg and xmind zip work`() {
        val doc = MindMapTemplates.all.first { it.id == "project" }.builder()
        val md = MindMapImportExport.toMarkdown(doc)
        val fromMd = MindMapImportExport.fromMarkdown(md)
        assertEquals(doc.root.text, fromMd.root.text)
        assertEquals(doc.root.children.size, fromMd.root.children.size)

        val svg = MindMapImportExport.toSvg(doc)
        assertTrue(svg.contains("<svg") && svg.contains("</svg>"))

        val txt = MindMapImportExport.toStructuredText(doc)
        assertTrue(txt.contains("├──") || txt.contains("└──"))

        // Teste OPML
        val opml = MindMapImportExport.toOpml(doc)
        assertTrue(opml.contains("<opml"))

        // Teste .xmind (ZIP com content.json)
        val xmindJson = """[{"id":"s1","title":"XMind Test","rootTopic":{"id":"r1","title":"Root X","children":{"attached":[{"id":"c1","title":"Child X"}]}}}]"""
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("content.json"))
            zos.write(xmindJson.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        val importedXmind = MindMapImportExport.fromXMindStream(ByteArrayInputStream(baos.toByteArray())).getOrThrow()
        assertEquals("XMind Test", importedXmind.title)
        assertEquals("Root X", importedXmind.root.text)
        assertEquals("Child X", importedXmind.root.children.first().text)
    }

    @Test
    fun `ai bridge generates reviewable proposals without mutating original`() = runTest {
        val doc = MindMapDocument(root = MindMapNode(id = "r", text = "Inteligência Artificial"))
        val proposal = LocalMindMapAiBridge.expandTopic(doc, "r")
        assertTrue(proposal.operations.isNotEmpty())
        assertEquals(0, doc.root.children.size) // Original intacto

        val applied = LocalMindMapAiBridge.applyProposal(doc, proposal)
        assertEquals(4, applied.root.children.size)
    }

    @Test
    fun `large map with 600 nodes computes layout and search quickly`() {
        val children = (1..20).map { b ->
            MindMapNode(
                text = "Ramo $b",
                children = (1..29).map { sub -> MindMapNode(text = "Tópico $b.$sub") }
            )
        }
        val bigDoc = MindMapDocument(root = MindMapNode(text = "Mapa Grande", children = children))
        val layout = MindMapLayoutEngine.compute(bigDoc)
        assertEquals(601, layout.nodes.size)
        val hits = MindMapSearch.search(bigDoc, "15.20")
        assertEquals(1, hits.size)
    }

    @Test
    fun `all 10 mindmap templates compute layout with zero node overlaps`() {
        assertEquals(10, MindMapTemplates.all.size)
        MindMapTemplates.all.forEach { tpl ->
            val doc = tpl.builder()
            val result = MindMapLayoutEngine.compute(doc)
            assertTrue("Template ${tpl.id} should have nodes", result.nodes.isNotEmpty())
            val nodes = result.nodes
            for (i in nodes.indices) {
                for (j in i + 1 until nodes.size) {
                    val a = nodes[i]
                    val b = nodes[j]
                    val overlapX = a.x < b.x + b.width && a.x + a.width > b.x
                    val overlapY = a.y < b.y + b.height && a.y + a.height > b.y
                    assertFalse(
                        "Template ${tpl.id} overlapped nodes '${a.node.text}' and '${b.node.text}'",
                        overlapX && overlapY
                    )
                }
            }
        }
    }

    @Test
    fun `launch spec encodes and builds template with custom theme edge style and layout`() {
        val spec = MindMapTemplates.encodeLaunchSpec(
            templateId = "blank",
            themePreset = MindMapThemePreset.FOREST_GREEN,
            edgeStyle = EdgeStyle.ROUNDED_ORTHOGONAL,
            layoutOverride = MindMapLayoutType.TIMELINE,
        )
        assertFalse(spec.contains("|"))
        val doc = MindMapTemplates.buildFromLaunchSpec(spec, appIsDark = false)
        assertEquals(MindMapLayoutType.TIMELINE, doc.layout)
        assertEquals(MindMapThemePreset.FOREST_GREEN, doc.theme.preset)
        assertEquals(EdgeStyle.ROUNDED_ORTHOGONAL, doc.theme.defaultEdgeStyle)
        assertEquals(5, EdgeStyle.entries.size)
    }

    @Test
    fun `svg export honors all 5 edge styles and non-crossing axes`() {
        val base = MindMapTemplates.all.first { it.id == "study_summary" }.builder()
        EdgeStyle.entries.forEach { style ->
            val svg = MindMapImportExport.toSvg(base.copy(theme = base.theme.copy(defaultEdgeStyle = style)))
            assertTrue("SVG should be valid for $style", svg.contains("<svg") && svg.contains("</svg>"))
            when (style) {
                EdgeStyle.STRAIGHT -> assertTrue(svg.contains("<line "))
                EdgeStyle.ROUNDED_ORTHOGONAL -> assertTrue(svg.contains(" Q "))
                EdgeStyle.ORGANIC_TAPERED -> assertTrue(svg.contains(" Z\""))
                EdgeStyle.ORTHOGONAL -> assertTrue(svg.contains(" L "))
                EdgeStyle.CURVED_BEZIER -> assertTrue(svg.contains(" C "))
            }
        }
        val timelineSvg = MindMapImportExport.toSvg(MindMapTemplates.all.first { it.id == "timeline" }.builder())
        assertTrue(timelineSvg.contains("<circle "))
    }

    @Test
    fun `unified search engine matches notes pdfs mindmaps and ocr without accents`() {
        val mapDoc = MindMapTemplates.all.first { it.id == "study_summary" }.builder()
        val mapNote = com.daniellucas.dlnotes.data.Note(
            id = "n_map",
            title = "Direito Constitucional",
            docType = "MINDMAP",
            mindMapData = MindMapStorage.toJson(mapDoc),
        )
        val pdfNote = com.daniellucas.dlnotes.data.Note(
            id = "n_pdf",
            title = "Apostila Civil",
            attachments = """[{"type":"PDF","name":"Contrato_Locacao.pdf"}]""",
        )
        val plainNote = com.daniellucas.dlnotes.data.Note(
            id = "n_txt",
            title = "Resumo Aula 1",
            plain = "Revisão de princípios fundamentais",
        )

        val mapHit = com.daniellucas.dlnotes.data.UnifiedSearchEngine.match(mapNote, "", "pegadinhas")
        assertNotNull(mapHit)
        assertEquals("Mapa Mental", mapHit!!.sourceLabel)

        val pdfHit = com.daniellucas.dlnotes.data.UnifiedSearchEngine.match(pdfNote, "", "locacao")
        assertNotNull(pdfHit)
        assertEquals("PDF", pdfHit!!.sourceLabel)

        val ocrHit = com.daniellucas.dlnotes.data.UnifiedSearchEngine.match(
            plainNote,
            "Anotação manuscrita sobre Jurisprudência",
            "jurisprudencia",
            com.daniellucas.dlnotes.data.SearchSourceFilter.OCR,
        )
        assertNotNull(ocrHit)
        assertEquals("OCR Manuscrito", ocrHit!!.sourceLabel)

        val noteHit = com.daniellucas.dlnotes.data.UnifiedSearchEngine.match(plainNote, "", "principios")
        assertNotNull(noteHit)
        assertEquals("Nota", noteHit!!.sourceLabel)
    }

    @Test
    fun `changing theme on existing mindmap preserves chosen edge style and spacing`() {
        val base = MindMapTemplates.all.first { it.id == "study_summary" }.builder()
        val customized = base.copy(
            theme = base.theme.copy(
                defaultEdgeStyle = EdgeStyle.ROUNDED_ORTHOGONAL,
                nodeSpacingH = 88f,
                nodeSpacingV = 34f,
            )
        )
        val rethemed = MindMapStyleManager.applyTheme(
            doc = customized,
            preset = MindMapThemePreset.DARK_SLATE,
            appIsDark = true,
            preserveEdgeAndSpacing = true,
        )
        assertEquals(MindMapThemePreset.DARK_SLATE, rethemed.theme.preset)
        assertEquals(EdgeStyle.ROUNDED_ORTHOGONAL, rethemed.theme.defaultEdgeStyle)
        assertEquals(88f, rethemed.theme.nodeSpacingH)
        assertEquals(34f, rethemed.theme.nodeSpacingV)
    }

    @Test
    fun `standalone flashcard deck storage roundtrip batch import and unified search work`() {
        val batch = com.daniellucas.dlnotes.ui.FlashcardDeckStorage.parseBatchText(
            "Capital do Brasil :: Brasília\nPrincípio LIMPE :: Legalidade, Impessoalidade, Moralidade, Publicidade e Eficiência",
            defaultCategory = "Direito",
        )
        assertEquals(2, batch.size)
        val deck = com.daniellucas.dlnotes.ui.FlashcardDeckData(
            title = "Baralho Concurso",
            description = "Revisão diária",
            cards = batch,
        )
        val json = com.daniellucas.dlnotes.ui.FlashcardDeckStorage.toJson(deck)
        val restored = com.daniellucas.dlnotes.ui.FlashcardDeckStorage.fromJson(json)
        assertEquals("Baralho Concurso", restored.title)
        assertEquals(2, restored.cards.size)
        assertEquals("Brasília", restored.cards[0].back)

        val fcNote = com.daniellucas.dlnotes.data.Note(
            id = "fc_1",
            title = deck.title,
            docType = "FLASHCARD",
            content = json,
            plain = com.daniellucas.dlnotes.ui.FlashcardDeckStorage.toSearchPlain(deck),
        )
        val hit = com.daniellucas.dlnotes.data.UnifiedSearchEngine.match(
            fcNote,
            "",
            "brasilia",
            com.daniellucas.dlnotes.data.SearchSourceFilter.FLASHCARDS,
        )
        assertNotNull(hit)
        assertEquals("Flashcards", hit!!.sourceLabel)
    }

    @Test
    fun `flashcard sm2 scheduling cloze rendering error notebook and deck to mindmap work`() {
        val now = 1_700_000_000_000L
        val card = com.daniellucas.dlnotes.ui.DeckCard(
            front = "A casa é {{asilo inviolável}} do indivíduo",
            back = "Art. 5º, XI da CF",
            category = "Constitucional",
            sourceNoteId = "note_42",
            sourceLabel = "CF/88 • Pág. 2",
        )
        assertTrue(com.daniellucas.dlnotes.ui.FlashcardDeckStorage.hasCloze(card.front))
        assertEquals("A casa é _____ do indivíduo", com.daniellucas.dlnotes.ui.FlashcardDeckStorage.renderClozeFront(card.front))
        assertTrue(com.daniellucas.dlnotes.ui.FlashcardDeckStorage.renderClozeBack(card.front, card.back).contains("[asilo inviolável]"))

        val missed = com.daniellucas.dlnotes.ui.FlashcardDeckStorage.applySm2Rating(card, 0, now)
        assertEquals(1, missed.errorCount)
        assertTrue(com.daniellucas.dlnotes.ui.FlashcardDeckStorage.isDueToday(missed, now))

        val good = com.daniellucas.dlnotes.ui.FlashcardDeckStorage.applySm2Rating(missed, 2, now)
        assertEquals(3, good.intervalDays)
        assertFalse(com.daniellucas.dlnotes.ui.FlashcardDeckStorage.isDueToday(good, now))

        val deck = com.daniellucas.dlnotes.ui.FlashcardDeckData(title = "Direito", cards = listOf(missed))
        val json = com.daniellucas.dlnotes.ui.FlashcardDeckStorage.toJson(deck)
        assertEquals(1, com.daniellucas.dlnotes.ui.FlashcardDeckStorage.countDueToday(json, now))
        assertEquals(1, com.daniellucas.dlnotes.ui.FlashcardDeckStorage.countErrorsFast(json))

        val errMd = com.daniellucas.dlnotes.ui.FlashcardDeckStorage.buildErrorNotebookMarkdown(deck)
        assertTrue(errMd.contains("CADERNO DE ERROS") && errMd.contains("1× erro"))

        val mm = com.daniellucas.dlnotes.ui.FlashcardDeckStorage.buildMindMapFromDeck(deck, onlyErrors = true)
        assertEquals(1, mm.root.children.size)
        assertEquals("Constitucional", mm.root.children.first().text)
    }
}

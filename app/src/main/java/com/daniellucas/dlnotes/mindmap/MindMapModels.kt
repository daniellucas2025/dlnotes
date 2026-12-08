package com.daniellucas.dlnotes.mindmap

import java.util.UUID

enum class MindMapLayoutType(val label: String, val description: String) {
    CLASSIC("Clássico", "Centro no meio, ramos nos dois lados"),
    HORIZONTAL_RIGHT("Fluxo à Direita", "Abre da esquerda para a direita"),
    VERTICAL_DOWN("Fluxo Vertical", "De cima para baixo"),
    LOGICAL("Mapa Lógico", "Estrutura lógica direcional"),
    HIERARCHY_TREE("Árvore Hierárquica", "Árvore estruturada por níveis"),
    ORG_CHART("Organograma", "De cima para baixo com linhas retas"),
    FISHBONE("Espinha de Peixe", "Causas e efeitos (Ishikawa)"),
    TIMELINE("Linha do Tempo", "Sequência cronológica horizontal"),
    MATRIX("Matriz / Grade", "Organização em quadrantes"),
    COMPARISON("Comparação", "Dois lados paralelos (prós × contras)"),
    TREE_DIAGRAM("Lista em Árvore", "Tópicos indentados em cascata"),
}

/** 8 estruturas visualmente distintas exibidas na galeria limpa de Mapas Mentais. */
val PrimaryMindMapLayouts: List<MindMapLayoutType> = listOf(
    MindMapLayoutType.CLASSIC,
    MindMapLayoutType.HORIZONTAL_RIGHT,
    MindMapLayoutType.ORG_CHART,
    MindMapLayoutType.TIMELINE,
    MindMapLayoutType.FISHBONE,
    MindMapLayoutType.COMPARISON,
    MindMapLayoutType.MATRIX,
    MindMapLayoutType.TREE_DIAGRAM,
)

enum class NodeShape(val label: String) {
    ROUNDED_RECT("Arredondado"),
    PILL("Cápsula"),
    RECTANGLE("Retângulo"),
    UNDERLINE("Sublinhado"),
    ELLIPSE("Elipse"),
    DIAMOND("Losango"),
    HEXAGON("Hexágono"),
}

enum class EdgeStyle(val label: String) {
    CURVED_BEZIER("Curva Suave"),
    STRAIGHT("Reta"),
    ROUNDED_ORTHOGONAL("Cotovelo Curvo"),
    ORTHOGONAL("Ortogonal 90°"),
    ORGANIC_TAPERED("Orgânica"),
}

enum class NodeAlignment(val label: String) {
    START("Esquerda"),
    CENTER("Centro"),
    END("Direita"),
}

enum class MindMapThemePreset(val label: String, val isDark: Boolean) {
    SYSTEM_AUTO("Automático do App", false),
    LIGHT_CLEAN("Claro Minimalista", false),
    DARK_SLATE("Escuro Profundo", true),
    ONE_UI_BLUE("Azul Moderno", false),
    FOREST_GREEN("Verde Floresta", false),
    SUNSET_AMBER("Âmbar Quente", false),
    ROYAL_PURPLE("Roxo Real", true),
    HIGH_CONTRAST("Alto Contraste", true),
    CUSTOM("Personalizado", false),
}

data class NodeStyle(
    val fillColor: Int? = null,
    val borderColor: Int? = null,
    val borderWidthDp: Float = 1.6f,
    val branchColor: Int? = null,
    val textColor: Int? = null,
    val fontSizeSp: Float = 14f,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val fontFamily: String = "DEFAULT",
    val alignment: NodeAlignment = NodeAlignment.CENTER,
    val shape: NodeShape = NodeShape.ROUNDED_RECT,
    val alpha: Float = 1f,
    val elevationDp: Float = 2f,
    val paddingH: Float = 16f,
    val paddingV: Float = 10f,
    val fixedWidthDp: Float? = null,
    val fixedHeightDp: Float? = null,
    val preferredSide: Int = 0, // -1 = esquerda, 0 = automático, 1 = direita
)

data class NodeTaskInfo(
    val isTask: Boolean = true,
    val completed: Boolean = false,
    val priority: Int = 0, // 0 = nenhuma, 1 = alta, 2 = média, 3 = baixa
    val progress: Int = 0, // 0..100
    val startDateMs: Long? = null,
    val dueDateMs: Long? = null,
    val completedAtMs: Long? = null,
    val progressMarker: String = "",
)

data class NodeAttachmentRef(
    val id: String = UUID.randomUUID().toString(),
    val kind: String, // "IMAGE" | "PDF" | "FILE" | "NOTE_LINK" | "WEB_LINK"
    val label: String,
    val uriOrPath: String,
    val linkedNoteId: String? = null,
)

data class MindMapNode(
    val id: String = UUID.randomUUID().toString(),
    val text: String = "Novo tópico",
    val noteBody: String = "",
    val comments: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val markers: List<String> = emptyList(),
    val emojis: List<String> = emptyList(),
    val stickers: List<String> = emptyList(),
    val iconName: String? = null,
    val collapsed: Boolean = false,
    val style: NodeStyle = NodeStyle(),
    val task: NodeTaskInfo? = null,
    val attachments: List<NodeAttachmentRef> = emptyList(),
    val manualOffsetX: Float = 0f,
    val manualOffsetY: Float = 0f,
    val children: List<MindMapNode> = emptyList(),
)

data class CrossConnection(
    val id: String = UUID.randomUUID().toString(),
    val fromNodeId: String,
    val toNodeId: String,
    val label: String = "",
    val color: Int = 0xFF7C3AED.toInt(),
    val dashed: Boolean = true,
    val controlOffsetX: Float = 0f,
    val controlOffsetY: Float = -60f,
)

data class NodeBoundary(
    val id: String = UUID.randomUUID().toString(),
    val nodeIds: List<String>,
    val label: String = "",
    val color: Int = 0xFF2563EB.toInt(),
    val fillAlpha: Float = 0.12f,
)

data class BranchSummary(
    val id: String = UUID.randomUUID().toString(),
    val parentNodeId: String,
    val childIds: List<String>,
    val label: String = "Resumo",
    val color: Int = 0xFF059669.toInt(),
)

data class FloatingTextBox(
    val id: String = UUID.randomUUID().toString(),
    val text: String = "Anotação flutuante",
    val x: Float = 120f,
    val y: Float = 120f,
    val bgColor: Int = 0xFFFFF59D.toInt(),
    val textColor: Int = 0xFF1E293B.toInt(),
)

data class MindMapInkPoint(
    val x: Float,
    val y: Float,
    val pressure: Float = 0.5f,
)

data class MindMapInkStroke(
    val id: String = UUID.randomUUID().toString(),
    val points: List<MindMapInkPoint>,
    val color: Int,
    val width: Float = 4f,
    val penTypeName: String = "BALLPOINT",
    val alpha: Float = 1f,
)

data class MindMapThemeConfig(
    val preset: MindMapThemePreset = MindMapThemePreset.ONE_UI_BLUE,
    val isDark: Boolean = false,
    val canvasBgColor: Int = 0xFFF8FAFC.toInt(),
    val defaultEdgeStyle: EdgeStyle = EdgeStyle.CURVED_BEZIER,
    val defaultEdgeWidth: Float = 2.8f,
    val paletteColors: List<Int> = DefaultBranchPalette,
    val shadowEnabled: Boolean = true,
    val nodeSpacingH: Float = 64f,
    val nodeSpacingV: Float = 24f,
)

data class MindMapDocument(
    val id: String = UUID.randomUUID().toString(),
    val schemaVersion: Int = 1,
    val title: String = "Novo Mapa Mental",
    val layout: MindMapLayoutType = MindMapLayoutType.CLASSIC,
    val theme: MindMapThemeConfig = MindMapThemeConfig(),
    val root: MindMapNode = MindMapNode(
        text = "Tópico Central",
        style = NodeStyle(
            fillColor = 0xFF2563EB.toInt(),
            textColor = 0xFFFFFFFF.toInt(),
            fontSizeSp = 17f,
            bold = true,
            shape = NodeShape.ROUNDED_RECT,
            paddingH = 22f,
            paddingV = 14f,
        ),
    ),
    val crossConnections: List<CrossConnection> = emptyList(),
    val boundaries: List<NodeBoundary> = emptyList(),
    val summaries: List<BranchSummary> = emptyList(),
    val floatingBoxes: List<FloatingTextBox> = emptyList(),
    val inkStrokes: List<MindMapInkStroke> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

val DefaultBranchPalette = listOf(
    0xFF2563EB.toInt(), // Azul
    0xFF7C3AED.toInt(), // Roxo
    0xFF059669.toInt(), // Esmeralda
    0xFFD97706.toInt(), // Âmbar
    0xFFDC2626.toInt(), // Vermelho
    0xFF0891B2.toInt(), // Ciano
    0xFFDB2777.toInt(), // Rosa
    0xFF4F46E5.toInt(), // Índigo
)

/** Utilitários puros e imutáveis para manipulação da árvore de tópicos. */
object MindMapTreeOps {

    fun findNode(root: MindMapNode, id: String): MindMapNode? {
        if (root.id == id) return root
        for (c in root.children) {
            findNode(c, id)?.let { return it }
        }
        return null
    }

    fun findParent(root: MindMapNode, targetId: String): MindMapNode? {
        for (c in root.children) {
            if (c.id == targetId) return root
            findParent(c, targetId)?.let { return it }
        }
        return null
    }

    fun collectAllNodes(root: MindMapNode): List<MindMapNode> {
        val out = mutableListOf<MindMapNode>()
        fun walk(n: MindMapNode) {
            out += n
            n.children.forEach(::walk)
        }
        walk(root)
        return out
    }

    fun collectSubtreeIds(node: MindMapNode): Set<String> {
        val ids = mutableSetOf<String>()
        fun walk(n: MindMapNode) {
            ids += n.id
            n.children.forEach(::walk)
        }
        walk(node)
        return ids
    }

    fun updateNode(root: MindMapNode, id: String, transform: (MindMapNode) -> MindMapNode): MindMapNode {
        if (root.id == id) return transform(root)
        var changed = false
        val newChildren = root.children.map { child ->
            val updated = updateNode(child, id, transform)
            if (updated !== child) changed = true
            updated
        }
        return if (changed) root.copy(children = newChildren) else root
    }

    fun updateAll(root: MindMapNode, transform: (MindMapNode) -> MindMapNode): MindMapNode {
        val mapped = root.children.map { updateAll(it, transform) }
        return transform(root.copy(children = mapped))
    }

    fun updateSubtree(root: MindMapNode, subtreeRootId: String, transform: (MindMapNode) -> MindMapNode): MindMapNode {
        if (root.id == subtreeRootId) return updateAll(root, transform)
        return root.copy(children = root.children.map { updateSubtree(it, subtreeRootId, transform) })
    }

    fun addChild(
        root: MindMapNode,
        parentId: String,
        newNode: MindMapNode,
        palette: List<Int> = DefaultBranchPalette,
    ): MindMapNode {
        val parent = findNode(root, parentId) ?: return root
        val isRootParent = parentId == root.id
        val branchColor = if (isRootParent) {
            newNode.style.branchColor ?: palette[parent.children.size % palette.size]
        } else {
            newNode.style.branchColor ?: parent.style.branchColor ?: palette[0]
        }
        val styled = newNode.copy(
            style = newNode.style.copy(branchColor = branchColor)
        )
        return updateNode(root, parentId) { p ->
            val reorganized = p.children.map { it.copy(manualOffsetX = 0f, manualOffsetY = 0f) }
            p.copy(collapsed = false, children = reorganized + styled)
        }
    }

    fun addSibling(
        root: MindMapNode,
        siblingId: String,
        newNode: MindMapNode,
        palette: List<Int> = DefaultBranchPalette,
    ): MindMapNode {
        val parent = findParent(root, siblingId) ?: return addChild(root, root.id, newNode, palette)
        val idx = parent.children.indexOfFirst { it.id == siblingId }
        val isRootParent = parent.id == root.id
        val branchColor = if (isRootParent) {
            newNode.style.branchColor ?: palette[parent.children.size % palette.size]
        } else {
            newNode.style.branchColor ?: parent.style.branchColor ?: palette[0]
        }
        val existingSibling = parent.children.getOrNull(idx)
        val inheritedSide = if (isRootParent) (existingSibling?.style?.preferredSide ?: 0) else 0
        val styled = newNode.copy(
            style = newNode.style.copy(
                branchColor = branchColor,
                preferredSide = if (newNode.style.preferredSide != 0) newNode.style.preferredSide else inheritedSide,
            )
        )
        return updateNode(root, parent.id) { p ->
            val list = p.children.map { it.copy(manualOffsetX = 0f, manualOffsetY = 0f) }.toMutableList()
            val insertAt = if (idx >= 0) (idx + 1).coerceAtMost(list.size) else list.size
            list.add(insertAt, styled)
            p.copy(children = list)
        }
    }

    fun deleteNodes(root: MindMapNode, idsToDelete: Set<String>): MindMapNode {
        val filtered = idsToDelete - root.id // Nunca remove a raiz
        if (filtered.isEmpty()) return root
        fun prune(node: MindMapNode): MindMapNode {
            val remaining = node.children
                .filterNot { it.id in filtered }
                .map(::prune)
            return node.copy(children = remaining)
        }
        return prune(root)
    }

    fun cloneSubtreeWithNewIds(node: MindMapNode): MindMapNode {
        return node.copy(
            id = UUID.randomUUID().toString(),
            children = node.children.map(::cloneSubtreeWithNewIds)
        )
    }

    fun duplicateNode(root: MindMapNode, nodeId: String): Pair<MindMapNode, String?> {
        if (nodeId == root.id) return root to null
        val target = findNode(root, nodeId) ?: return root to null
        val parent = findParent(root, nodeId) ?: return root to null
        val copy = cloneSubtreeWithNewIds(target)
        val nextRoot = updateNode(root, parent.id) { p ->
            val idx = p.children.indexOfFirst { it.id == nodeId }
            val list = p.children.toMutableList()
            val insertAt = if (idx >= 0) idx + 1 else list.size
            list.add(insertAt, copy)
            p.copy(children = list)
        }
        return nextRoot to copy.id
    }

    /** Move [nodeId] para ser filho de [newParentId] (impede ciclos e mover a raiz). */
    fun reparentNode(root: MindMapNode, nodeId: String, newParentId: String, insertIndex: Int? = null): MindMapNode {
        if (nodeId == root.id || nodeId == newParentId) return root
        val moving = findNode(root, nodeId) ?: return root
        val subtreeIds = collectSubtreeIds(moving)
        if (newParentId in subtreeIds) return root // Evita ciclo
        val without = deleteNodes(root, setOf(nodeId))
        val targetParent = findNode(without, newParentId) ?: return root
        val branchColor = if (newParentId == without.id) {
            moving.style.branchColor ?: DefaultBranchPalette[targetParent.children.size % DefaultBranchPalette.size]
        } else {
            targetParent.style.branchColor ?: moving.style.branchColor
        }
        val recolored = moving.copy(
            manualOffsetX = 0f,
            manualOffsetY = 0f,
            style = moving.style.copy(branchColor = branchColor)
        )
        return updateNode(without, newParentId) { p ->
            val list = p.children.toMutableList()
            val idx = insertIndex?.coerceIn(0, list.size) ?: list.size
            val sideToUse = if (newParentId == without.id) {
                list.getOrNull((idx - 1).coerceAtLeast(0))?.style?.preferredSide ?: recolored.style.preferredSide
            } else 0
            list.add(idx, recolored.copy(style = recolored.style.copy(preferredSide = sideToUse)))
            p.copy(collapsed = false, children = list)
        }
    }

    /**
     * Reposiciona [nodeId] instantaneamente sem cruzamento nem sobreposição:
     * - Se for o tópico central, move o mapa inteiro.
     * - Se for ramo de nível 1 no layout Clássico e cruzar para o outro lado (esquerda ↔ direita),
     *   muda de lado e entra na ordem vertical exata onde foi solto.
     * - Em qualquer nível/estrutura, reordena entre os irmãos conforme a coordenada final onde foi solto
     *   e zera offsets manuais para que o motor de layout mantenha 0 cruzamentos e 0 sobreposições.
     */
    fun repositionNodeCleanly(
        root: MindMapNode,
        layoutType: MindMapLayoutType,
        layout: MindMapLayoutResult,
        nodeId: String,
        dx: Float,
        dy: Float,
    ): MindMapNode {
        if (nodeId == root.id) {
            return root.copy(
                manualOffsetX = root.manualOffsetX + dx,
                manualOffsetY = root.manualOffsetY + dy,
            )
        }
        val parent = findParent(root, nodeId) ?: return root
        val curPos = layout.nodeById[nodeId] ?: return root
        val dropCenterX = curPos.x + dx + curPos.width / 2f
        val dropCenterY = curPos.y + dy + curPos.height / 2f

        if (parent.id == root.id && layoutType == MindMapLayoutType.CLASSIC) {
            val rootPos = layout.nodeById[root.id]
            val rootCenterX = (rootPos?.x ?: 0f) + (rootPos?.width ?: 0f) / 2f
            val targetSide = if (dropCenterX < rootCenterX) -1 else 1

            val stamped = parent.children.map { c ->
                val side = if (c.id == nodeId) {
                    targetSide
                } else {
                    c.style.preferredSide.takeIf { it == -1 || it == 1 }
                        ?: (layout.nodeById[c.id]?.side?.let { if (it < 0) -1 else 1 } ?: 1)
                }
                c.copy(
                    manualOffsetX = 0f,
                    manualOffsetY = 0f,
                    style = c.style.copy(preferredSide = side),
                )
            }
            fun centerYOf(c: MindMapNode): Float =
                if (c.id == nodeId) dropCenterY
                else layout.nodeById[c.id]?.let { it.y + it.height / 2f } ?: 0f

            val rightSide = stamped.filter { it.style.preferredSide >= 0 }.let { list ->
                if (targetSide >= 0) list.sortedBy(::centerYOf) else list
            }
            val leftSide = stamped.filter { it.style.preferredSide < 0 }.let { list ->
                if (targetSide < 0) list.sortedBy(::centerYOf) else list
            }
            return root.copy(children = rightSide + leftSide)
        }

        val horizontalSiblings = when (layoutType) {
            MindMapLayoutType.VERTICAL_DOWN,
            MindMapLayoutType.HIERARCHY_TREE,
            MindMapLayoutType.ORG_CHART,
            MindMapLayoutType.TIMELINE -> parent.id == root.id || layoutType != MindMapLayoutType.TIMELINE
            MindMapLayoutType.COMPARISON,
            MindMapLayoutType.MATRIX -> parent.id == root.id
            MindMapLayoutType.FISHBONE -> parent.id == root.id
            else -> false
        }

        fun sortKey(c: MindMapNode): Float {
            if (c.id == nodeId) return if (horizontalSiblings) dropCenterX else dropCenterY
            val p = layout.nodeById[c.id] ?: return 0f
            return if (horizontalSiblings) (p.x + p.width / 2f) else (p.y + p.height / 2f)
        }

        return updateNode(root, parent.id) { p ->
            val sorted = p.children
                .map { it.copy(manualOffsetX = 0f, manualOffsetY = 0f) }
                .sortedBy(::sortKey)
            p.copy(children = sorted)
        }
    }

    /** Transforma [nodeId] em irmão de [targetSiblingId] (antes ou depois). */
    fun moveNodeAsSibling(
        root: MindMapNode,
        nodeId: String,
        targetSiblingId: String,
        after: Boolean,
    ): MindMapNode {
        if (nodeId == root.id || targetSiblingId == root.id || nodeId == targetSiblingId) return root
        val parent = findParent(root, targetSiblingId) ?: return root
        val moving = findNode(root, nodeId) ?: return root
        if (targetSiblingId in collectSubtreeIds(moving)) return root
        val without = deleteNodes(root, setOf(nodeId))
        val updatedParent = findNode(without, parent.id) ?: return root
        val adjustedIdx = updatedParent.children.indexOfFirst { it.id == targetSiblingId }
        if (adjustedIdx < 0) return root
        val insertIdx = if (after) adjustedIdx + 1 else adjustedIdx
        return reparentNode(root, nodeId, parent.id, insertIndex = insertIdx)
    }

    /** Reordena [nodeId] entre seus irmãos (-1 = cima/esquerda, +1 = baixo/direita). */
    fun moveSiblingOrder(root: MindMapNode, nodeId: String, delta: Int): MindMapNode {
        val parent = findParent(root, nodeId) ?: return root
        val idx = parent.children.indexOfFirst { it.id == nodeId }
        if (idx < 0) return root
        val target = (idx + delta).coerceIn(0, parent.children.lastIndex)
        if (target == idx) return root
        return updateNode(root, parent.id) { p ->
            val list = p.children.toMutableList()
            val item = list.removeAt(idx)
            list.add(target, item)
            p.copy(children = list)
        }
    }

    fun setAllCollapsed(root: MindMapNode, collapsed: Boolean): MindMapNode {
        fun walk(n: MindMapNode): MindMapNode {
            return n.copy(
                collapsed = if (n.children.isNotEmpty()) collapsed else false,
                children = n.children.map(::walk),
            )
        }
        return walk(root)
    }

    fun setSubtreeCollapsed(root: MindMapNode, targetId: String, collapsed: Boolean): MindMapNode {
        return updateNode(root, targetId) { target -> setAllCollapsed(target, collapsed) }
    }

    fun extractPlainSearchText(doc: MindMapDocument): String {
        val sb = StringBuilder()
        sb.appendLine(doc.title)
        collectAllNodes(doc.root).forEach { n ->
            sb.append(n.text)
            if (n.noteBody.isNotBlank()) sb.append(" ").append(n.noteBody)
            if (n.tags.isNotEmpty()) sb.append(" ").append(n.tags.joinToString(" ") { "#$it" })
            sb.appendLine()
        }
        doc.floatingBoxes.forEach { sb.appendLine(it.text) }
        return sb.toString().trim()
    }
}

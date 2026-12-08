package com.daniellucas.dlnotes.mindmap

/** Gerenciador de temas, paletas e aplicação de estilos em tópico, ramificação ou mapa inteiro. */
object MindMapStyleManager {

    fun configForPreset(preset: MindMapThemePreset, appIsDark: Boolean): MindMapThemeConfig {
        return when (preset) {
            MindMapThemePreset.SYSTEM_AUTO -> if (appIsDark) {
                MindMapThemeConfig(
                    preset = preset,
                    isDark = true,
                    canvasBgColor = 0xFF0F172A.toInt(),
                    defaultEdgeStyle = EdgeStyle.CURVED_BEZIER,
                    paletteColors = DefaultBranchPalette,
                )
            } else {
                MindMapThemeConfig(
                    preset = preset,
                    isDark = false,
                    canvasBgColor = 0xFFF8FAFC.toInt(),
                    defaultEdgeStyle = EdgeStyle.CURVED_BEZIER,
                    paletteColors = DefaultBranchPalette,
                )
            }
            MindMapThemePreset.LIGHT_CLEAN -> MindMapThemeConfig(
                preset = preset,
                isDark = false,
                canvasBgColor = 0xFFFFFFFF.toInt(),
                defaultEdgeStyle = EdgeStyle.CURVED_BEZIER,
                paletteColors = listOf(0xFF1E293B.toInt(), 0xFF2563EB.toInt(), 0xFF059669.toInt(), 0xFFD97706.toInt()),
            )
            MindMapThemePreset.DARK_SLATE -> MindMapThemeConfig(
                preset = preset,
                isDark = true,
                canvasBgColor = 0xFF0B1120.toInt(),
                defaultEdgeStyle = EdgeStyle.CURVED_BEZIER,
                paletteColors = listOf(0xFF60A5FA.toInt(), 0xFFA78BFA.toInt(), 0xFF34D399.toInt(), 0xFFFBBF24.toInt(), 0xFFF87171.toInt()),
            )
            MindMapThemePreset.ONE_UI_BLUE -> MindMapThemeConfig(
                preset = preset,
                isDark = false,
                canvasBgColor = 0xFFF1F5F9.toInt(),
                defaultEdgeStyle = EdgeStyle.CURVED_BEZIER,
                paletteColors = DefaultBranchPalette,
            )
            MindMapThemePreset.FOREST_GREEN -> MindMapThemeConfig(
                preset = preset,
                isDark = false,
                canvasBgColor = 0xFFF0FDF4.toInt(),
                defaultEdgeStyle = EdgeStyle.ORGANIC_TAPERED,
                paletteColors = listOf(0xFF047857.toInt(), 0xFF0D9488.toInt(), 0xFF65A30D.toInt(), 0xFF0284C7.toInt()),
            )
            MindMapThemePreset.SUNSET_AMBER -> MindMapThemeConfig(
                preset = preset,
                isDark = false,
                canvasBgColor = 0xFFFFFBEB.toInt(),
                defaultEdgeStyle = EdgeStyle.CURVED_BEZIER,
                paletteColors = listOf(0xFFD97706.toInt(), 0xFFEA580C.toInt(), 0xFFE11D48.toInt(), 0xFF9333EA.toInt()),
            )
            MindMapThemePreset.ROYAL_PURPLE -> MindMapThemeConfig(
                preset = preset,
                isDark = true,
                canvasBgColor = 0xFF1E1035.toInt(),
                defaultEdgeStyle = EdgeStyle.CURVED_BEZIER,
                paletteColors = listOf(0xFFC084FC.toInt(), 0xFF818CF8.toInt(), 0xFFF472B6.toInt(), 0xFF38BDF8.toInt()),
            )
            MindMapThemePreset.HIGH_CONTRAST -> MindMapThemeConfig(
                preset = preset,
                isDark = true,
                canvasBgColor = 0xFF000000.toInt(),
                defaultEdgeStyle = EdgeStyle.STRAIGHT,
                defaultEdgeWidth = 3.5f,
                paletteColors = listOf(0xFFFFFF00.toInt(), 0xFF00FFFF.toInt(), 0xFF00FF00.toInt(), 0xFFFF00FF.toInt()),
            )
            MindMapThemePreset.CUSTOM -> MindMapThemeConfig(preset = MindMapThemePreset.CUSTOM)
        }
    }

    fun applyTheme(
        doc: MindMapDocument,
        preset: MindMapThemePreset,
        appIsDark: Boolean,
        preserveEdgeAndSpacing: Boolean = false,
    ): MindMapDocument {
        val baseCfg = configForPreset(preset, appIsDark)
        val cfg = if (preserveEdgeAndSpacing) {
            baseCfg.copy(
                defaultEdgeStyle = doc.theme.defaultEdgeStyle,
                defaultEdgeWidth = doc.theme.defaultEdgeWidth,
                nodeSpacingH = doc.theme.nodeSpacingH,
                nodeSpacingV = doc.theme.nodeSpacingV,
            )
        } else baseCfg
        val rootColor = cfg.paletteColors.firstOrNull() ?: DefaultBranchPalette[0]
        fun styleSubtree(n: MindMapNode, depth: Int, branchCol: Int): MindMapNode {
            val shape = if (depth == 1) NodeShape.ROUNDED_RECT else n.style.shape
            val fontSp = if (depth == 1) 15f else 13.5f
            return n.copy(
                style = n.style.copy(
                    branchColor = branchCol,
                    fillColor = null,
                    borderColor = null,
                    textColor = null,
                    shape = shape,
                    fontSizeSp = fontSp,
                ),
                children = n.children.map { styleSubtree(it, depth + 1, branchCol) },
            )
        }
        val updatedRoot = doc.root.copy(
            style = doc.root.style.copy(
                fillColor = rootColor,
                borderColor = null,
                textColor = null,
                shape = NodeShape.PILL,
                fontSizeSp = 17f,
            ),
            children = doc.root.children.mapIndexed { idx, child ->
                val cCol = cfg.paletteColors[idx % cfg.paletteColors.size]
                styleSubtree(child, 1, cCol)
            }
        )
        return doc.copy(theme = cfg, root = updatedRoot, updatedAt = System.currentTimeMillis())
    }

    fun applyStyleToNode(doc: MindMapDocument, nodeId: String, transform: (NodeStyle) -> NodeStyle): MindMapDocument {
        return doc.copy(
            root = MindMapTreeOps.updateNode(doc.root, nodeId) { it.copy(style = transform(it.style)) },
            updatedAt = System.currentTimeMillis()
        )
    }

    fun applyStyleToBranch(doc: MindMapDocument, branchRootId: String, transform: (NodeStyle) -> NodeStyle): MindMapDocument {
        return doc.copy(
            root = MindMapTreeOps.updateSubtree(doc.root, branchRootId) { it.copy(style = transform(it.style)) },
            updatedAt = System.currentTimeMillis()
        )
    }

    fun applyStyleToMap(doc: MindMapDocument, transform: (NodeStyle) -> NodeStyle): MindMapDocument {
        return doc.copy(
            root = MindMapTreeOps.updateAll(doc.root) { it.copy(style = transform(it.style)) },
            updatedAt = System.currentTimeMillis()
        )
    }
}

package com.daniellucas.dlnotes.mindmap

enum class MindMapTemplateCategory(val label: String) {
    ALL("Todos"),
    STUDY("Estudos"),
    PROJECTS("Projetos"),
    ORGANIZATION("Organização"),
}

data class MindMapTemplate(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: MindMapTemplateCategory,
    val layout: MindMapLayoutType,
    val defaultEdgeStyle: EdgeStyle = EdgeStyle.CURVED_BEZIER,
    val accentHex: Int = 0xFF2563EB.toInt(),
    val builder: () -> MindMapDocument,
)

object MindMapTemplates {

    val all: List<MindMapTemplate> = listOf(
        MindMapTemplate(
            id = "blank",
            title = "Em Branco",
            subtitle = "Comece do zero e escolha a estrutura inicial",
            category = MindMapTemplateCategory.ALL,
            layout = MindMapLayoutType.CLASSIC,
            defaultEdgeStyle = EdgeStyle.CURVED_BEZIER,
            accentHex = 0xFF2563EB.toInt(),
        ) {
            MindMapDocument(
                title = "Novo Mapa Mental",
                layout = MindMapLayoutType.CLASSIC,
                theme = MindMapThemeConfig(defaultEdgeStyle = EdgeStyle.CURVED_BEZIER),
                root = MindMapNode(
                    text = "Tópico Central",
                    style = NodeStyle(
                        fillColor = 0xFF2563EB.toInt(),
                        textColor = 0xFFFFFFFF.toInt(),
                        bold = true,
                        fontSizeSp = 17f,
                        shape = NodeShape.PILL,
                    ),
                ),
            )
        },

        MindMapTemplate(
            id = "study_summary",
            title = "Resumo de Estudos",
            subtitle = "Conceito, regras, exceções e questões de prova",
            category = MindMapTemplateCategory.STUDY,
            layout = MindMapLayoutType.CLASSIC,
            defaultEdgeStyle = EdgeStyle.CURVED_BEZIER,
            accentHex = 0xFF4F46E5.toInt(),
        ) {
            val root = MindMapNode(
                text = "Tema da Matéria",
                style = NodeStyle(
                    fillColor = 0xFF4F46E5.toInt(),
                    textColor = 0xFFFFFFFF.toInt(),
                    bold = true,
                    fontSizeSp = 17f,
                    shape = NodeShape.PILL,
                ),
                children = listOf(
                    MindMapNode(
                        text = "Conceito Central",
                        style = NodeStyle(branchColor = 0xFF2563EB.toInt(), preferredSide = 1),
                        children = listOf(
                            MindMapNode(text = "Definição principal", style = NodeStyle(branchColor = 0xFF2563EB.toInt())),
                            MindMapNode(text = "Palavras-chave", style = NodeStyle(branchColor = 0xFF2563EB.toInt())),
                        ),
                    ),
                    MindMapNode(
                        text = "Regras & Pontos-Chave",
                        style = NodeStyle(branchColor = 0xFF059669.toInt(), preferredSide = 1),
                        children = listOf(
                            MindMapNode(text = "Regra geral", style = NodeStyle(branchColor = 0xFF059669.toInt())),
                            MindMapNode(text = "Requisitos", style = NodeStyle(branchColor = 0xFF059669.toInt())),
                        ),
                    ),
                    MindMapNode(
                        text = "Exceções & Atenção",
                        style = NodeStyle(branchColor = 0xFFD97706.toInt(), preferredSide = -1),
                        children = listOf(
                            MindMapNode(text = "Casos especiais", style = NodeStyle(branchColor = 0xFFD97706.toInt())),
                            MindMapNode(text = "Pegadinhas comuns", style = NodeStyle(branchColor = 0xFFD97706.toInt())),
                        ),
                    ),
                    MindMapNode(
                        text = "Exemplos & Revisão",
                        style = NodeStyle(branchColor = 0xFF7C3AED.toInt(), preferredSide = -1),
                        children = listOf(
                            MindMapNode(text = "Exemplo prático", style = NodeStyle(branchColor = 0xFF7C3AED.toInt())),
                            MindMapNode(
                                text = "Resolver questões",
                                style = NodeStyle(branchColor = 0xFF7C3AED.toInt()),
                                task = NodeTaskInfo(isTask = true, priority = 2),
                            ),
                        ),
                    ),
                ),
            )
            MindMapDocument(
                title = "Resumo de Estudos",
                layout = MindMapLayoutType.CLASSIC,
                theme = MindMapThemeConfig(defaultEdgeStyle = EdgeStyle.CURVED_BEZIER),
                root = root,
            )
        },

        MindMapTemplate(
            id = "brainstorm",
            title = "Brainstorming Criativo",
            subtitle = "Exploração radial equilibrada em 4 frentes",
            category = MindMapTemplateCategory.PROJECTS,
            layout = MindMapLayoutType.CLASSIC,
            defaultEdgeStyle = EdgeStyle.ORGANIC_TAPERED,
            accentHex = 0xFF0891B2.toInt(),
        ) {
            val root = MindMapNode(
                text = "Ideia Central",
                style = NodeStyle(
                    fillColor = 0xFF0891B2.toInt(),
                    textColor = 0xFFFFFFFF.toInt(),
                    bold = true,
                    fontSizeSp = 17f,
                    shape = NodeShape.PILL,
                ),
                children = listOf(
                    MindMapNode(
                        text = "Objetivo",
                        style = NodeStyle(branchColor = 0xFF2563EB.toInt(), preferredSide = 1),
                        children = listOf(
                            MindMapNode(text = "O que resolver", style = NodeStyle(branchColor = 0xFF2563EB.toInt())),
                            MindMapNode(text = "Resultado esperado", style = NodeStyle(branchColor = 0xFF2563EB.toInt())),
                        ),
                    ),
                    MindMapNode(
                        text = "Ideias Principais",
                        style = NodeStyle(branchColor = 0xFF059669.toInt(), preferredSide = 1),
                        children = listOf(
                            MindMapNode(text = "Caminho A", style = NodeStyle(branchColor = 0xFF059669.toInt())),
                            MindMapNode(text = "Caminho B", style = NodeStyle(branchColor = 0xFF059669.toInt())),
                        ),
                    ),
                    MindMapNode(
                        text = "Recursos",
                        style = NodeStyle(branchColor = 0xFFD97706.toInt(), preferredSide = -1),
                        children = listOf(
                            MindMapNode(text = "Tempo & Ferramentas", style = NodeStyle(branchColor = 0xFFD97706.toInt())),
                        ),
                    ),
                    MindMapNode(
                        text = "Próximos Passos",
                        style = NodeStyle(branchColor = 0xFF7C3AED.toInt(), preferredSide = -1),
                        children = listOf(
                            MindMapNode(
                                text = "Definir primeira ação",
                                style = NodeStyle(branchColor = 0xFF7C3AED.toInt()),
                                task = NodeTaskInfo(isTask = true, priority = 1),
                            ),
                        ),
                    ),
                ),
            )
            MindMapDocument(
                title = "Brainstorming",
                layout = MindMapLayoutType.CLASSIC,
                theme = MindMapThemeConfig(defaultEdgeStyle = EdgeStyle.ORGANIC_TAPERED),
                root = root,
            )
        },

        MindMapTemplate(
            id = "step_flow",
            title = "Esquema Passo a Passo",
            subtitle = "Fluxo limpo da esquerda para a direita",
            category = MindMapTemplateCategory.STUDY,
            layout = MindMapLayoutType.HORIZONTAL_RIGHT,
            defaultEdgeStyle = EdgeStyle.ROUNDED_ORTHOGONAL,
            accentHex = 0xFF059669.toInt(),
        ) {
            val root = MindMapNode(
                text = "Capítulo / Processo",
                style = NodeStyle(
                    fillColor = 0xFF059669.toInt(),
                    textColor = 0xFFFFFFFF.toInt(),
                    bold = true,
                    fontSizeSp = 17f,
                    shape = NodeShape.ROUNDED_RECT,
                ),
                children = listOf(
                    MindMapNode(
                        text = "1. Base / Introdução",
                        style = NodeStyle(branchColor = 0xFF2563EB.toInt()),
                        children = listOf(
                            MindMapNode(text = "Contexto inicial", style = NodeStyle(branchColor = 0xFF2563EB.toInt())),
                            MindMapNode(text = "Termos essenciais", style = NodeStyle(branchColor = 0xFF2563EB.toInt())),
                        ),
                    ),
                    MindMapNode(
                        text = "2. Desenvolvimento",
                        style = NodeStyle(branchColor = 0xFF059669.toInt()),
                        children = listOf(
                            MindMapNode(text = "Tópico principal A", style = NodeStyle(branchColor = 0xFF059669.toInt())),
                            MindMapNode(text = "Tópico principal B", style = NodeStyle(branchColor = 0xFF059669.toInt())),
                        ),
                    ),
                    MindMapNode(
                        text = "3. Conclusão & Síntese",
                        style = NodeStyle(branchColor = 0xFF7C3AED.toInt()),
                        children = listOf(
                            MindMapNode(text = "Resumo final", style = NodeStyle(branchColor = 0xFF7C3AED.toInt())),
                        ),
                    ),
                ),
            )
            MindMapDocument(
                title = "Esquema Passo a Passo",
                layout = MindMapLayoutType.HORIZONTAL_RIGHT,
                theme = MindMapThemeConfig(defaultEdgeStyle = EdgeStyle.ROUNDED_ORTHOGONAL),
                root = root,
            )
        },

        MindMapTemplate(
            id = "project",
            title = "Planejamento & Metas",
            subtitle = "Etapas com checklists prontos para acompanhar",
            category = MindMapTemplateCategory.PROJECTS,
            layout = MindMapLayoutType.HORIZONTAL_RIGHT,
            defaultEdgeStyle = EdgeStyle.CURVED_BEZIER,
            accentHex = 0xFF2563EB.toInt(),
        ) {
            val root = MindMapNode(
                text = "Meu Projeto",
                style = NodeStyle(
                    fillColor = 0xFF2563EB.toInt(),
                    textColor = 0xFFFFFFFF.toInt(),
                    bold = true,
                    fontSizeSp = 17f,
                    shape = NodeShape.ROUNDED_RECT,
                ),
                children = listOf(
                    MindMapNode(
                        text = "1. Planejamento",
                        style = NodeStyle(branchColor = 0xFF2563EB.toInt()),
                        children = listOf(
                            MindMapNode(
                                text = "Definir metas",
                                style = NodeStyle(branchColor = 0xFF2563EB.toInt()),
                                task = NodeTaskInfo(completed = true, progress = 100),
                            ),
                            MindMapNode(
                                text = "Listar prioridades",
                                style = NodeStyle(branchColor = 0xFF2563EB.toInt()),
                                task = NodeTaskInfo(completed = false, progress = 50, priority = 1),
                            ),
                        ),
                    ),
                    MindMapNode(
                        text = "2. Execução",
                        style = NodeStyle(branchColor = 0xFF059669.toInt()),
                        children = listOf(
                            MindMapNode(
                                text = "Etapa principal",
                                style = NodeStyle(branchColor = 0xFF059669.toInt()),
                                task = NodeTaskInfo(priority = 1),
                            ),
                            MindMapNode(
                                text = "Revisão de qualidade",
                                style = NodeStyle(branchColor = 0xFF059669.toInt()),
                                task = NodeTaskInfo(priority = 2),
                            ),
                        ),
                    ),
                    MindMapNode(
                        text = "3. Entrega",
                        style = NodeStyle(branchColor = 0xFF7C3AED.toInt()),
                        children = listOf(
                            MindMapNode(
                                text = "Finalizar e validar",
                                style = NodeStyle(branchColor = 0xFF7C3AED.toInt()),
                                task = NodeTaskInfo(priority = 2),
                            ),
                        ),
                    ),
                ),
            )
            MindMapDocument(
                title = "Planejamento & Metas",
                layout = MindMapLayoutType.HORIZONTAL_RIGHT,
                theme = MindMapThemeConfig(defaultEdgeStyle = EdgeStyle.CURVED_BEZIER),
                root = root,
            )
        },

        MindMapTemplate(
            id = "orgchart",
            title = "Organograma / Hierarquia",
            subtitle = "Estrutura vertical limpa de níveis e grupos",
            category = MindMapTemplateCategory.ORGANIZATION,
            layout = MindMapLayoutType.ORG_CHART,
            defaultEdgeStyle = EdgeStyle.ROUNDED_ORTHOGONAL,
            accentHex = 0xFF334155.toInt(),
        ) {
            val root = MindMapNode(
                text = "Nível Principal",
                style = NodeStyle(
                    fillColor = 0xFF334155.toInt(),
                    textColor = 0xFFFFFFFF.toInt(),
                    bold = true,
                    fontSizeSp = 16f,
                    shape = NodeShape.ROUNDED_RECT,
                ),
                children = listOf(
                    MindMapNode(
                        text = "Grupo A",
                        style = NodeStyle(branchColor = 0xFF2563EB.toInt()),
                        children = listOf(
                            MindMapNode(text = "Item A1", style = NodeStyle(branchColor = 0xFF2563EB.toInt())),
                            MindMapNode(text = "Item A2", style = NodeStyle(branchColor = 0xFF2563EB.toInt())),
                        ),
                    ),
                    MindMapNode(
                        text = "Grupo B",
                        style = NodeStyle(branchColor = 0xFF059669.toInt()),
                        children = listOf(
                            MindMapNode(text = "Item B1", style = NodeStyle(branchColor = 0xFF059669.toInt())),
                            MindMapNode(text = "Item B2", style = NodeStyle(branchColor = 0xFF059669.toInt())),
                        ),
                    ),
                    MindMapNode(
                        text = "Grupo C",
                        style = NodeStyle(branchColor = 0xFF7C3AED.toInt()),
                        children = listOf(
                            MindMapNode(text = "Item C1", style = NodeStyle(branchColor = 0xFF7C3AED.toInt())),
                        ),
                    ),
                ),
            )
            MindMapDocument(
                title = "Organograma",
                layout = MindMapLayoutType.ORG_CHART,
                theme = MindMapThemeConfig(defaultEdgeStyle = EdgeStyle.ROUNDED_ORTHOGONAL),
                root = root,
            )
        },

        MindMapTemplate(
            id = "timeline",
            title = "Linha do Tempo",
            subtitle = "Cronologia horizontal sem cruzamentos",
            category = MindMapTemplateCategory.STUDY,
            layout = MindMapLayoutType.TIMELINE,
            defaultEdgeStyle = EdgeStyle.STRAIGHT,
            accentHex = 0xFF4F46E5.toInt(),
        ) {
            val root = MindMapNode(
                text = "Cronologia",
                style = NodeStyle(
                    fillColor = 0xFF4F46E5.toInt(),
                    textColor = 0xFFFFFFFF.toInt(),
                    bold = true,
                    fontSizeSp = 16f,
                    shape = NodeShape.PILL,
                ),
                children = listOf(
                    MindMapNode(
                        text = "Etapa 1 — Início",
                        style = NodeStyle(branchColor = 0xFF2563EB.toInt()),
                        children = listOf(
                            MindMapNode(text = "Marco inicial", style = NodeStyle(branchColor = 0xFF2563EB.toInt())),
                        ),
                    ),
                    MindMapNode(
                        text = "Etapa 2 — Evolução",
                        style = NodeStyle(branchColor = 0xFF059669.toInt()),
                        children = listOf(
                            MindMapNode(text = "Evento central", style = NodeStyle(branchColor = 0xFF059669.toInt())),
                        ),
                    ),
                    MindMapNode(
                        text = "Etapa 3 — Virada",
                        style = NodeStyle(branchColor = 0xFFD97706.toInt()),
                        children = listOf(
                            MindMapNode(text = "Mudança chave", style = NodeStyle(branchColor = 0xFFD97706.toInt())),
                        ),
                    ),
                    MindMapNode(
                        text = "Etapa 4 — Conclusão",
                        style = NodeStyle(branchColor = 0xFF7C3AED.toInt()),
                        children = listOf(
                            MindMapNode(text = "Resultado final", style = NodeStyle(branchColor = 0xFF7C3AED.toInt())),
                        ),
                    ),
                ),
            )
            MindMapDocument(
                title = "Linha do Tempo",
                layout = MindMapLayoutType.TIMELINE,
                theme = MindMapThemeConfig(defaultEdgeStyle = EdgeStyle.STRAIGHT),
                root = root,
            )
        },

        MindMapTemplate(
            id = "comparison",
            title = "Comparação (Prós × Contras)",
            subtitle = "Dois lados paralelos para comparar opções",
            category = MindMapTemplateCategory.ORGANIZATION,
            layout = MindMapLayoutType.COMPARISON,
            defaultEdgeStyle = EdgeStyle.CURVED_BEZIER,
            accentHex = 0xFF0891B2.toInt(),
        ) {
            val root = MindMapNode(
                text = "Tema / Decisão",
                style = NodeStyle(
                    fillColor = 0xFF0891B2.toInt(),
                    textColor = 0xFFFFFFFF.toInt(),
                    bold = true,
                    fontSizeSp = 16f,
                    shape = NodeShape.PILL,
                ),
                children = listOf(
                    MindMapNode(
                        text = "Pontos Positivos",
                        style = NodeStyle(branchColor = 0xFF059669.toInt()),
                        children = listOf(
                            MindMapNode(text = "Vantagem 1", style = NodeStyle(branchColor = 0xFF059669.toInt())),
                            MindMapNode(text = "Vantagem 2", style = NodeStyle(branchColor = 0xFF059669.toInt())),
                        ),
                    ),
                    MindMapNode(
                        text = "Pontos de Atenção",
                        style = NodeStyle(branchColor = 0xFFDC2626.toInt()),
                        children = listOf(
                            MindMapNode(text = "Risco / Limite 1", style = NodeStyle(branchColor = 0xFFDC2626.toInt())),
                            MindMapNode(text = "Risco / Limite 2", style = NodeStyle(branchColor = 0xFFDC2626.toInt())),
                        ),
                    ),
                ),
            )
            MindMapDocument(
                title = "Comparação",
                layout = MindMapLayoutType.COMPARISON,
                theme = MindMapThemeConfig(defaultEdgeStyle = EdgeStyle.CURVED_BEZIER),
                root = root,
            )
        },

        MindMapTemplate(
            id = "swot",
            title = "Matriz 2×2 / SWOT",
            subtitle = "4 quadrantes bem espaçados para análise",
            category = MindMapTemplateCategory.PROJECTS,
            layout = MindMapLayoutType.MATRIX,
            defaultEdgeStyle = EdgeStyle.ROUNDED_ORTHOGONAL,
            accentHex = 0xFF7C3AED.toInt(),
        ) {
            val root = MindMapNode(
                text = "Análise 2×2",
                style = NodeStyle(
                    fillColor = 0xFF7C3AED.toInt(),
                    textColor = 0xFFFFFFFF.toInt(),
                    bold = true,
                    fontSizeSp = 16f,
                    shape = NodeShape.ROUNDED_RECT,
                ),
                children = listOf(
                    MindMapNode(
                        text = "Forças",
                        style = NodeStyle(branchColor = 0xFF059669.toInt()),
                        children = listOf(
                            MindMapNode(text = "Diferencial principal", style = NodeStyle(branchColor = 0xFF059669.toInt())),
                        ),
                    ),
                    MindMapNode(
                        text = "Fraquezas",
                        style = NodeStyle(branchColor = 0xFFDC2626.toInt()),
                        children = listOf(
                            MindMapNode(text = "Ponto a melhorar", style = NodeStyle(branchColor = 0xFFDC2626.toInt())),
                        ),
                    ),
                    MindMapNode(
                        text = "Oportunidades",
                        style = NodeStyle(branchColor = 0xFF2563EB.toInt()),
                        children = listOf(
                            MindMapNode(text = "Tendência favorável", style = NodeStyle(branchColor = 0xFF2563EB.toInt())),
                        ),
                    ),
                    MindMapNode(
                        text = "Ameaças",
                        style = NodeStyle(branchColor = 0xFFD97706.toInt()),
                        children = listOf(
                            MindMapNode(text = "Fator externo", style = NodeStyle(branchColor = 0xFFD97706.toInt())),
                        ),
                    ),
                ),
            )
            MindMapDocument(
                title = "Matriz 2×2",
                layout = MindMapLayoutType.MATRIX,
                theme = MindMapThemeConfig(defaultEdgeStyle = EdgeStyle.ROUNDED_ORTHOGONAL),
                root = root,
            )
        },

        MindMapTemplate(
            id = "ishikawa",
            title = "Causa e Efeito",
            subtitle = "Espinha de peixe limpa para investigar causas",
            category = MindMapTemplateCategory.ORGANIZATION,
            layout = MindMapLayoutType.FISHBONE,
            defaultEdgeStyle = EdgeStyle.STRAIGHT,
            accentHex = 0xFFDC2626.toInt(),
        ) {
            val root = MindMapNode(
                text = "Problema / Efeito",
                style = NodeStyle(
                    fillColor = 0xFFDC2626.toInt(),
                    textColor = 0xFFFFFFFF.toInt(),
                    bold = true,
                    fontSizeSp = 16f,
                    shape = NodeShape.ROUNDED_RECT,
                ),
                children = listOf(
                    MindMapNode(
                        text = "Processos",
                        style = NodeStyle(branchColor = 0xFF2563EB.toInt()),
                        children = listOf(
                            MindMapNode(text = "Etapa crítica", style = NodeStyle(branchColor = 0xFF2563EB.toInt())),
                        ),
                    ),
                    MindMapNode(
                        text = "Pessoas",
                        style = NodeStyle(branchColor = 0xFF059669.toInt()),
                        children = listOf(
                            MindMapNode(text = "Comunicação", style = NodeStyle(branchColor = 0xFF059669.toInt())),
                        ),
                    ),
                    MindMapNode(
                        text = "Ferramentas",
                        style = NodeStyle(branchColor = 0xFFD97706.toInt()),
                        children = listOf(
                            MindMapNode(text = "Recursos técnicos", style = NodeStyle(branchColor = 0xFFD97706.toInt())),
                        ),
                    ),
                    MindMapNode(
                        text = "Ambiente",
                        style = NodeStyle(branchColor = 0xFF7C3AED.toInt()),
                        children = listOf(
                            MindMapNode(text = "Fator externo", style = NodeStyle(branchColor = 0xFF7C3AED.toInt())),
                        ),
                    ),
                ),
            )
            MindMapDocument(
                title = "Causa e Efeito",
                layout = MindMapLayoutType.FISHBONE,
                theme = MindMapThemeConfig(defaultEdgeStyle = EdgeStyle.STRAIGHT),
                root = root,
            )
        },
    )

    /** Codifica modelo + tema + estilo de linha + layout inicial num único parâmetro de rota seguro. */
    fun encodeLaunchSpec(
        templateId: String,
        themePreset: MindMapThemePreset = MindMapThemePreset.SYSTEM_AUTO,
        edgeStyle: EdgeStyle? = null,
        layoutOverride: MindMapLayoutType? = null,
    ): String {
        val parts = listOf(
            templateId,
            themePreset.name,
            edgeStyle?.name.orEmpty(),
            layoutOverride?.name.orEmpty(),
        )
        return parts.joinToString("~")
    }

    /** Constrói o documento pronto a partir da especificação escolhida na galeria de criação. */
    fun buildFromLaunchSpec(spec: String?, appIsDark: Boolean): MindMapDocument {
        val parts = spec.orEmpty().split("~", "|")
        val tplId = parts.getOrNull(0)?.takeIf { it.isNotBlank() } ?: "blank"
        val preset = parts.getOrNull(1)?.takeIf { it.isNotBlank() }
            ?.let { runCatching { MindMapThemePreset.valueOf(it) }.getOrNull() }
            ?: MindMapThemePreset.SYSTEM_AUTO
        val edgeOverride = parts.getOrNull(2)?.takeIf { it.isNotBlank() }
            ?.let { runCatching { EdgeStyle.valueOf(it) }.getOrNull() }
        val layoutOverride = parts.getOrNull(3)?.takeIf { it.isNotBlank() }
            ?.let { runCatching { MindMapLayoutType.valueOf(it) }.getOrNull() }

        val tpl = all.firstOrNull { it.id == tplId } ?: all.first()
        val baseDoc = tpl.builder()
        val themed = MindMapStyleManager.applyTheme(baseDoc, preset, appIsDark)
        val finalEdge = edgeOverride ?: tpl.defaultEdgeStyle
        val finalLayout = layoutOverride ?: baseDoc.layout
        return themed.copy(
            layout = finalLayout,
            theme = themed.theme.copy(defaultEdgeStyle = finalEdge),
        )
    }
}

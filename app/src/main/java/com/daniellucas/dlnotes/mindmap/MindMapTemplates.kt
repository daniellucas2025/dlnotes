package com.daniellucas.dlnotes.mindmap

data class MindMapTemplate(
    val id: String,
    val title: String,
    val subtitle: String,
    val layout: MindMapLayoutType,
    val builder: () -> MindMapDocument,
)

object MindMapTemplates {
    val all: List<MindMapTemplate> = listOf(
        MindMapTemplate(
            id = "blank",
            title = "Em branco",
            subtitle = "Comece do zero com um tópico central",
            layout = MindMapLayoutType.CLASSIC,
        ) {
            MindMapDocument(title = "Novo Mapa Mental", layout = MindMapLayoutType.CLASSIC)
        },
        MindMapTemplate(
            id = "brainstorm",
            title = "Brainstorming",
            subtitle = "Ideias rápidas divididas em 4 eixos",
            layout = MindMapLayoutType.CLASSIC,
        ) {
            val root = MindMapNode(
                text = "Ideia Central",
                style = NodeStyle(fillColor = 0xFF2563EB.toInt(), textColor = 0xFFFFFFFF.toInt(), bold = true, fontSizeSp = 17f),
                children = listOf(
                    MindMapNode(text = "Problema", style = NodeStyle(branchColor = 0xFFDC2626.toInt()), children = listOf(
                        MindMapNode(text = "Dor principal", style = NodeStyle(branchColor = 0xFFDC2626.toInt())),
                        MindMapNode(text = "Impacto", style = NodeStyle(branchColor = 0xFFDC2626.toInt())),
                    )),
                    MindMapNode(text = "Soluções", style = NodeStyle(branchColor = 0xFF059669.toInt()), children = listOf(
                        MindMapNode(text = "Ideia A", style = NodeStyle(branchColor = 0xFF059669.toInt())),
                        MindMapNode(text = "Ideia B", style = NodeStyle(branchColor = 0xFF059669.toInt())),
                    )),
                    MindMapNode(text = "Recursos", style = NodeStyle(branchColor = 0xFFD97706.toInt())),
                    MindMapNode(text = "Próximos passos", style = NodeStyle(branchColor = 0xFF7C3AED.toInt()), task = NodeTaskInfo(isTask = true, priority = 1)),
                )
            )
            MindMapDocument(title = "Brainstorming", layout = MindMapLayoutType.CLASSIC, root = root)
        },
        MindMapTemplate(
            id = "project",
            title = "Planejamento de Projeto",
            subtitle = "Fases, entregas e tarefas com progresso",
            layout = MindMapLayoutType.HORIZONTAL_RIGHT,
        ) {
            val root = MindMapNode(
                text = "Projeto",
                style = NodeStyle(fillColor = 0xFF0891B2.toInt(), textColor = 0xFFFFFFFF.toInt(), bold = true, fontSizeSp = 17f),
                children = listOf(
                    MindMapNode(text = "1. Descoberta", style = NodeStyle(branchColor = 0xFF2563EB.toInt()), children = listOf(
                        MindMapNode(text = "Requisitos", style = NodeStyle(branchColor = 0xFF2563EB.toInt()), task = NodeTaskInfo(completed = true, progress = 100)),
                        MindMapNode(text = "Escopo", style = NodeStyle(branchColor = 0xFF2563EB.toInt()), task = NodeTaskInfo(completed = false, progress = 50, priority = 1)),
                    )),
                    MindMapNode(text = "2. Execução", style = NodeStyle(branchColor = 0xFF059669.toInt()), children = listOf(
                        MindMapNode(text = "Implementação", style = NodeStyle(branchColor = 0xFF059669.toInt()), task = NodeTaskInfo(priority = 1)),
                        MindMapNode(text = "Validação", style = NodeStyle(branchColor = 0xFF059669.toInt()), task = NodeTaskInfo(priority = 2)),
                    )),
                    MindMapNode(text = "3. Entrega", style = NodeStyle(branchColor = 0xFF7C3AED.toInt())),
                )
            )
            MindMapDocument(title = "Planejamento de Projeto", layout = MindMapLayoutType.HORIZONTAL_RIGHT, root = root)
        },
        MindMapTemplate(
            id = "ishikawa",
            title = "Espinha de Peixe (Ishikawa)",
            subtitle = "Análise de causas raízes (6M)",
            layout = MindMapLayoutType.FISHBONE,
        ) {
            val root = MindMapNode(
                text = "Efeito / Problema",
                style = NodeStyle(fillColor = 0xFFDC2626.toInt(), textColor = 0xFFFFFFFF.toInt(), bold = true, fontSizeSp = 16f),
                children = listOf(
                    MindMapNode(text = "Método", style = NodeStyle(branchColor = 0xFF2563EB.toInt()), children = listOf(MindMapNode(text = "Causa 1", style = NodeStyle(branchColor = 0xFF2563EB.toInt())))),
                    MindMapNode(text = "Material", style = NodeStyle(branchColor = 0xFF059669.toInt()), children = listOf(MindMapNode(text = "Causa 2", style = NodeStyle(branchColor = 0xFF059669.toInt())))),
                    MindMapNode(text = "Mão de Obra", style = NodeStyle(branchColor = 0xFFD97706.toInt())),
                    MindMapNode(text = "Máquina", style = NodeStyle(branchColor = 0xFF7C3AED.toInt())),
                )
            )
            MindMapDocument(title = "Diagrama de Ishikawa", layout = MindMapLayoutType.FISHBONE, root = root)
        },
        MindMapTemplate(
            id = "orgchart",
            title = "Organograma",
            subtitle = "Hierarquia de equipe ou departamentos",
            layout = MindMapLayoutType.ORG_CHART,
        ) {
            val root = MindMapNode(
                text = "Diretoria",
                style = NodeStyle(fillColor = 0xFF334155.toInt(), textColor = 0xFFFFFFFF.toInt(), bold = true, fontSizeSp = 16f),
                children = listOf(
                    MindMapNode(text = "Produto", style = NodeStyle(branchColor = 0xFF2563EB.toInt()), children = listOf(
                        MindMapNode(text = "Design", style = NodeStyle(branchColor = 0xFF2563EB.toInt())),
                        MindMapNode(text = "Pesquisa", style = NodeStyle(branchColor = 0xFF2563EB.toInt())),
                    )),
                    MindMapNode(text = "Engenharia", style = NodeStyle(branchColor = 0xFF059669.toInt()), children = listOf(
                        MindMapNode(text = "Mobile", style = NodeStyle(branchColor = 0xFF059669.toInt())),
                        MindMapNode(text = "Backend", style = NodeStyle(branchColor = 0xFF059669.toInt())),
                    )),
                )
            )
            MindMapDocument(title = "Organograma", layout = MindMapLayoutType.ORG_CHART, root = root)
        },
        MindMapTemplate(
            id = "timeline",
            title = "Linha do Tempo",
            subtitle = "Marcos cronológicos e entregas",
            layout = MindMapLayoutType.TIMELINE,
        ) {
            val root = MindMapNode(
                text = "Cronograma",
                style = NodeStyle(fillColor = 0xFF4F46E5.toInt(), textColor = 0xFFFFFFFF.toInt(), bold = true, fontSizeSp = 16f),
                children = listOf(
                    MindMapNode(text = "Fase 1 — Início", style = NodeStyle(branchColor = 0xFF2563EB.toInt())),
                    MindMapNode(text = "Fase 2 — Meio", style = NodeStyle(branchColor = 0xFF059669.toInt())),
                    MindMapNode(text = "Fase 3 — Conclusão", style = NodeStyle(branchColor = 0xFFD97706.toInt())),
                )
            )
            MindMapDocument(title = "Linha do Tempo", layout = MindMapLayoutType.TIMELINE, root = root)
        },
        MindMapTemplate(
            id = "swot",
            title = "Matriz SWOT / Comparação",
            subtitle = "Análise em quadrantes ou colunas",
            layout = MindMapLayoutType.MATRIX,
        ) {
            val root = MindMapNode(
                text = "Análise SWOT",
                style = NodeStyle(fillColor = 0xFF7C3AED.toInt(), textColor = 0xFFFFFFFF.toInt(), bold = true, fontSizeSp = 16f),
                children = listOf(
                    MindMapNode(text = "Forças", style = NodeStyle(branchColor = 0xFF059669.toInt())),
                    MindMapNode(text = "Fraquezas", style = NodeStyle(branchColor = 0xFFDC2626.toInt())),
                    MindMapNode(text = "Oportunidades", style = NodeStyle(branchColor = 0xFF2563EB.toInt())),
                    MindMapNode(text = "Ameaças", style = NodeStyle(branchColor = 0xFFD97706.toInt())),
                )
            )
            MindMapDocument(title = "Matriz SWOT", layout = MindMapLayoutType.MATRIX, root = root)
        },
    )
}

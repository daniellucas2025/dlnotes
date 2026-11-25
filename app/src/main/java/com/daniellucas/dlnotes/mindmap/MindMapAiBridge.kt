package com.daniellucas.dlnotes.mindmap

import java.util.UUID

/**
 * Camada de preparação para Inteligência Artificial sobre mapas mentais.
 * Todas as operações geram uma proposta ([MindMapAiProposal]) revisável antes de alterar o documento.
 */
sealed class MindMapAiOperation {
    data class AddChildTopics(val parentNodeId: String, val topics: List<String>) : MindMapAiOperation()
    data class AddBranchSummary(val parentNodeId: String, val summaryText: String) : MindMapAiOperation()
    data class AddCrossRelation(val fromNodeId: String, val toNodeId: String, val label: String) : MindMapAiOperation()
    data class ReplaceWithGeneratedTree(val newRoot: MindMapNode, val suggestedLayout: MindMapLayoutType? = null) : MindMapAiOperation()
}

data class MindMapAiProposal(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val description: String,
    val operations: List<MindMapAiOperation>,
)

interface MindMapAiProvider {
    suspend fun generateFromText(title: String, sourceText: String): MindMapAiProposal
    suspend fun expandTopic(doc: MindMapDocument, nodeId: String): MindMapAiProposal
    suspend fun summarizeBranch(doc: MindMapDocument, nodeId: String): MindMapAiProposal
}

/**
 * Implementação local estruturada (sem depender de API externa) que também serve de contrato
 * para futuros provedores de IA conectados (Gemini / OpenAI / local).
 */
object LocalMindMapAiBridge : MindMapAiProvider {

    override suspend fun generateFromText(title: String, sourceText: String): MindMapAiProposal {
        val parsed = MindMapImportExport.fromMarkdown(sourceText, title.ifBlank { "Mapa Gerado" })
        return MindMapAiProposal(
            title = "Estruturar texto em Mapa Mental",
            description = "Converte parágrafos, títulos e listas do documento em tópicos hierárquicos.",
            operations = listOf(MindMapAiOperation.ReplaceWithGeneratedTree(parsed.root)),
        )
    }

    override suspend fun expandTopic(doc: MindMapDocument, nodeId: String): MindMapAiProposal {
        val node = MindMapTreeOps.findNode(doc.root, nodeId)
        val base = node?.text ?: "Tópico"
        val suggestions = listOf(
            "Definição de $base",
            "Pontos-chave",
            "Exemplos práticos",
            "Próximas ações",
        )
        return MindMapAiProposal(
            title = "Expandir \"$base\"",
            description = "Sugere 4 subtópicos estruturados para aprofundar este ramo.",
            operations = listOf(MindMapAiOperation.AddChildTopics(nodeId, suggestions)),
        )
    }

    override suspend fun summarizeBranch(doc: MindMapDocument, nodeId: String): MindMapAiProposal {
        val node = MindMapTreeOps.findNode(doc.root, nodeId)
        val count = node?.let { MindMapTreeOps.collectSubtreeIds(it).size - 1 } ?: 0
        val summary = "Resumo: ${node?.text ?: ""} ($count subtópico(s))"
        return MindMapAiProposal(
            title = "Resumir ramificação",
            description = "Adiciona um resumo estrutural dos subtópicos deste nó.",
            operations = listOf(MindMapAiOperation.AddBranchSummary(nodeId, summary)),
        )
    }

    /** Aplica uma proposta aprovada pelo usuário sem destruir dados não afetados. */
    fun applyProposal(doc: MindMapDocument, proposal: MindMapAiProposal): MindMapDocument {
        var cur = doc
        val palette = cur.theme.paletteColors.ifEmpty { DefaultBranchPalette }
        proposal.operations.forEach { op ->
            cur = when (op) {
                is MindMapAiOperation.AddChildTopics -> {
                    var nextRoot = cur.root
                    op.topics.forEach { t ->
                        nextRoot = MindMapTreeOps.addChild(nextRoot, op.parentNodeId, MindMapNode(text = t), palette)
                    }
                    cur.copy(root = nextRoot)
                }
                is MindMapAiOperation.AddBranchSummary -> {
                    val parent = MindMapTreeOps.findNode(cur.root, op.parentNodeId)
                    val childIds = parent?.children?.map { it.id }.orEmpty()
                    if (childIds.isNotEmpty()) {
                        cur.copy(summaries = cur.summaries + BranchSummary(parentNodeId = op.parentNodeId, childIds = childIds, label = op.summaryText))
                    } else cur
                }
                is MindMapAiOperation.AddCrossRelation -> {
                    cur.copy(crossConnections = cur.crossConnections + CrossConnection(fromNodeId = op.fromNodeId, toNodeId = op.toNodeId, label = op.label))
                }
                is MindMapAiOperation.ReplaceWithGeneratedTree -> {
                    cur.copy(
                        root = op.newRoot,
                        layout = op.suggestedLayout ?: cur.layout,
                    )
                }
            }
        }
        return cur.copy(updatedAt = System.currentTimeMillis())
    }
}

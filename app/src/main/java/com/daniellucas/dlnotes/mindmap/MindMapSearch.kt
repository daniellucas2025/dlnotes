package com.daniellucas.dlnotes.mindmap

enum class MindMapFilterMode(val label: String) {
    ALL("Todos"),
    TASKS_ONLY("Apenas tarefas"),
    TASKS_PENDING("Tarefas pendentes"),
    TASKS_DONE("Tarefas concluídas"),
    HIGH_PRIORITY("Alta prioridade"),
    WITH_ATTACHMENTS("Com anexos/links"),
    WITH_NOTES("Com notas"),
}

data class MindMapStats(
    val totalNodes: Int,
    val maxDepth: Int,
    val totalTasks: Int,
    val completedTasks: Int,
    val pendingTasks: Int,
    val totalAttachments: Int,
    val totalCrossConnections: Int,
    val totalTags: Int,
)

/** Motor de busca, filtragem e estatísticas para mapas mentais. */
object MindMapSearch {

    fun search(
        doc: MindMapDocument,
        query: String,
        filter: MindMapFilterMode = MindMapFilterMode.ALL,
        tagFilter: String? = null,
    ): List<MindMapNode> {
        val q = query.trim().lowercase()
        return MindMapTreeOps.collectAllNodes(doc.root).filter { n ->
            val matchesQuery = q.isBlank() ||
                n.text.lowercase().contains(q) ||
                n.noteBody.lowercase().contains(q) ||
                n.tags.any { it.lowercase().contains(q) } ||
                n.comments.any { it.lowercase().contains(q) }

            val matchesFilter = when (filter) {
                MindMapFilterMode.ALL -> true
                MindMapFilterMode.TASKS_ONLY -> n.task != null
                MindMapFilterMode.TASKS_PENDING -> n.task != null && !n.task.completed
                MindMapFilterMode.TASKS_DONE -> n.task != null && n.task.completed
                MindMapFilterMode.HIGH_PRIORITY -> n.task?.priority == 1
                MindMapFilterMode.WITH_ATTACHMENTS -> n.attachments.isNotEmpty()
                MindMapFilterMode.WITH_NOTES -> n.noteBody.isNotBlank() || n.comments.isNotEmpty()
            }

            val matchesTag = tagFilter.isNullOrBlank() || n.tags.any { it.equals(tagFilter, ignoreCase = true) }
            matchesQuery && matchesFilter && matchesTag
        }
    }

    fun computeStats(doc: MindMapDocument): MindMapStats {
        var totalNodes = 0
        var maxDepth = 0
        var totalTasks = 0
        var completedTasks = 0
        var totalAttachments = 0
        val tags = mutableSetOf<String>()

        fun walk(n: MindMapNode, depth: Int) {
            totalNodes++
            if (depth > maxDepth) maxDepth = depth
            val t = n.task
            if (t != null) {
                totalTasks++
                if (t.completed) completedTasks++
            }
            totalAttachments += n.attachments.size
            tags += n.tags
            n.children.forEach { walk(it, depth + 1) }
        }
        walk(doc.root, 0)

        return MindMapStats(
            totalNodes = totalNodes,
            maxDepth = maxDepth,
            totalTasks = totalTasks,
            completedTasks = completedTasks,
            pendingTasks = (totalTasks - completedTasks).coerceAtLeast(0),
            totalAttachments = totalAttachments,
            totalCrossConnections = doc.crossConnections.size,
            totalTags = tags.size,
        )
    }
}

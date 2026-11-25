package com.daniellucas.dlnotes.mindmap

/** Gerenciador de histórico (Desfazer / Refazer) com limite de memória configurável. */
class MindMapHistory(private val maxSteps: Int = 60) {
    private val undoStack = ArrayDeque<MindMapDocument>()
    private val redoStack = ArrayDeque<MindMapDocument>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun push(snapshot: MindMapDocument) {
        if (undoStack.lastOrNull() == snapshot) return
        undoStack.addLast(snapshot)
        while (undoStack.size > maxSteps) undoStack.removeFirst()
        redoStack.clear()
    }

    fun undo(current: MindMapDocument): MindMapDocument? {
        if (undoStack.isEmpty()) return null
        val prev = undoStack.removeLast()
        redoStack.addLast(current)
        return prev
    }

    fun redo(current: MindMapDocument): MindMapDocument? {
        if (redoStack.isEmpty()) return null
        val next = redoStack.removeLast()
        undoStack.addLast(current)
        return next
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}

package app.marumaru.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/** The first post has its own editor. Later posts retain their identity even when a sibling is removed. */
internal class ThreadParts(restored: List<String>) {
    class Part(text: String) {
        var value by mutableStateOf(TextFieldValue(text, TextRange(text.length)))
        var removed by mutableStateOf(false)
        val focus = FocusRequester()
        var focused = false
        var removeFocused = false

        // Don't leave half a surrogate pair in the accessibility label.
        val undoPreview: String get() {
            val text = value.text
            if (text.length <= 48) return text
            return text.take(if (text[47].isHighSurrogate()) 47 else 48) + "…"
        }
    }

    val rows = mutableStateListOf<Part>().apply { restored.forEach { add(Part(it)) } }
    val texts get() = rows.filterNot { it.removed }.map { it.value.text }
    var focusNext by mutableStateOf<Part?>(null)
        private set

    fun append() {
        val part = Part("")
        rows.add(part)
        focusNext = part
    }

    /** Each written part keeps its own Undo in place. Neither drafts nor publishing include removed rows. */
    fun remove(part: Part): Part? {
        val index = rows.indexOf(part)
        if (index < 0 || part.removed) return null
        val nearby = rows.subList(index + 1, rows.size).firstOrNull { !it.removed }
            ?: rows.subList(0, index).lastOrNull { !it.removed }
        if (part.value.text.isEmpty()) rows.removeAt(index) else part.removed = true
        if (focusNext === part) focusNext = null
        return nearby
    }

    fun undo(part: Part) {
        if (part !in rows || !part.removed) return
        part.removed = false
        focusNext = part
    }

    fun forgetRemoved() {
        rows.removeAll { it.removed }
    }
}

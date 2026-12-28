package app.marumaru

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import app.marumaru.net.json
import app.marumaru.ui.screens.ThreadParts
import app.marumaru.ui.state.SavedDraft
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreadPartsTest {
    @Test fun undoPreviewPreservesSurrogatePairsAndUndoRetainsTheCompleteText() {
        val prefix = "a".repeat(47)
        val original = prefix + "🌺 more"
        val editor = ThreadParts(listOf(original, "b".repeat(46) + "🌺", "c".repeat(46) + "🌺 more"))
        val (first, second, third) = editor.rows
        editor.remove(first)
        editor.remove(second)
        editor.remove(third)
        assertEquals(prefix + "…", first.undoPreview)
        assertEquals("b".repeat(46) + "🌺", second.undoPreview)
        assertEquals("c".repeat(46) + "🌺…", third.undoPreview)
        editor.undo(first)
        assertEquals(listOf(original), editor.texts)
    }

    @Test fun restoreMiddleAndLastIndependentlyWithSelectionAndOrder() {
        val editor = ThreadParts(listOf("Second", "Third", "Fourth"))
        val (second, third, fourth) = editor.rows
        val written = TextFieldValue(" Two\nlines 🌺 ", selection = TextRange(2, 7))
        second.value = written
        assertSame(third, editor.remove(second))
        assertSame(third, editor.remove(fourth))
        assertEquals(listOf("Third"), editor.texts)
        third.value = TextFieldValue("Updated")
        editor.undo(second)
        assertSame(second, editor.focusNext)
        assertEquals(written, second.value)
        editor.undo(fourth)
        assertSame(fourth, editor.focusNext)
        val saved = SavedDraft("First", parts = editor.texts)
        val reopened = json.decodeFromString<SavedDraft>(json.encodeToString(saved))
        assertEquals(listOf(written.text, "Updated", "Fourth"), ThreadParts(reopened.parts).texts)
    }

    @Test fun blankAndSubmittedPartsCannotBeRestoredOrAffectAnotherDraft() {
        val first = ThreadParts(listOf("Same"))
        val other = ThreadParts(listOf("Same"))
        first.append()
        val blank = first.rows.last()
        assertSame(blank, first.focusNext)
        first.remove(blank)
        first.undo(blank)
        assertEquals(1, first.rows.size)
        val removed = first.rows.first()
        first.remove(removed)
        other.undo(removed)
        assertTrue(first.texts.isEmpty())
        assertEquals(listOf("Same"), other.texts)
        first.forgetRemoved()
        first.undo(removed)
        assertTrue(first.rows.isEmpty())
    }
}

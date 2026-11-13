package app.marumaru

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/** A right-click (or a two-finger click on a trackpad), for menus on computers; touch screens never send one. */
fun Modifier.onRightClick(action: () -> Unit): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent()
            if (e.type == PointerEventType.Press && e.buttons.isSecondaryPressed) {
                e.changes.forEach { it.consume() }
                action()
            }
        }
    }
}

/**
 * What a screen reader says for this element. The text is worked out where the modifier is built (so it can come from
 * string resources), unlike inside a `semantics { }` block.
 */
fun Modifier.describedAs(text: String, merge: Boolean = false): Modifier =
    semantics(mergeDescendants = merge) { contentDescription = text }

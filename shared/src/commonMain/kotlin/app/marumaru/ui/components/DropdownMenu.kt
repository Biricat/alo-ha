// Copied from Mihon (https://github.com/mihonapp/mihon), Apache License 2.0.
// Modified for Alo-ha: package moved, resource strings inlined, MaterialSymbols swapped for Material icons.
package app.marumaru.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import app.marumaru.ui.theme.mainText
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.platform.iosNavigation
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.automirrored.rounded.ArrowRight
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import androidx.compose.material3.DropdownMenu as ComposeDropdownMenu

/**
 * DropdownMenu but overlaps anchor and has width constraints to better
 * match non-Compose implementation.
 */
@Composable
fun DropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(8.dp, (-56).dp),
    scrollState: ScrollState = rememberScrollState(),
    properties: PopupProperties = PopupProperties(focusable = true),
    content: @Composable ColumnScope.() -> Unit,
) {
    ComposeDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier.sizeIn(minWidth = 196.dp, maxWidth = 196.dp),
        offset = offset,
        scrollState = scrollState,
        properties = properties,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
        content = content,
    )
}

/** A menu under what opened it. Flat, with a thin line around it: Material's own has a shadow. */
@Composable
fun Menu(expanded: Boolean, onDismissRequest: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = ComposeDropdownMenu(
    expanded = expanded,
    onDismissRequest = onDismissRequest,
    modifier = modifier,
    shape = if (iosNavigation) RoundedCornerShape(16.dp) else MenuDefaults.shape,
    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
    border = androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
    content = content,
)

/** Keep activation and cancellation on the standard click gesture, including for keyboard input. */
@Composable
internal fun Modifier.menuTrigger(label: String, onOpen: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    return alpha(if (!pressed) 1f else if (iosNavigation) .52f else .72f)
        .then(if (focused) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(12.dp)) else Modifier)
        .clickable(source, indication = null, role = Role.Button, onClickLabel = label, onClick = onOpen)
}

@Composable
internal fun MenuAction(label: String, icon: ImageVector, danger: Boolean = false, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    val ink = if (danger) colors.error else colors.onSurface
    val glyph: @Composable () -> Unit = { Icon(icon, null, Modifier.size(20.dp), tint = ink) }
    DropdownMenuItem(
        text = {
            val style = MaterialTheme.typography.bodyLarge
            Text(label, modifier = Modifier.padding(vertical = 8.dp), color = ink,
                style = if (iosNavigation) style.copy(fontSize = 17.sp, lineHeight = 22.sp) else style)
        },
        leadingIcon = if (iosNavigation) null else glyph,
        trailingIcon = if (iosNavigation) glyph else null,
        interactionSource = source,
        modifier = Modifier.background(if (pressed) colors.onSurface.copy(alpha = .10f) else Color.Transparent)
            .then(if (focused) Modifier.border(2.dp, colors.onSurface) else Modifier),
        onClick = onClick,
    )
}

/** After words that open a menu, so they don't read as a label. Pictures and icons that open one go without. */
@Composable
fun MenuArrow() = Icon(Ix.ChevronDown, null, Modifier.padding(start = 4.dp).size(16.dp))

@Composable
fun RadioMenuItem(
    text: @Composable () -> Unit,
    isChecked: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = text,
        onClick = onClick,
        trailingIcon = {
            if (isChecked) {
                Icon(
                    imageVector = Ix.RadioOn,
                    contentDescription = "selected",
                    tint = MaterialTheme.colorScheme.mainText,
                )
            } else {
                Icon(
                    imageVector = Ix.RadioOff,
                    contentDescription = "not_selected",
                )
            }
        },
        modifier = modifier,
    )
}

@Composable
fun NestedMenuItem(
    text: @Composable () -> Unit,
    children: @Composable ColumnScope.(() -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    var nestedExpanded by remember { mutableStateOf(false) }
    val closeMenu = { nestedExpanded = false }

    Box {
        DropdownMenuItem(
            text = text,
            onClick = { nestedExpanded = true },
            trailingIcon = {
                Icon(
                    imageVector = Ix.ArrowRight,
                    contentDescription = null,
                )
            },
        )

        DropdownMenu(
            expanded = nestedExpanded,
            onDismissRequest = closeMenu,
            modifier = modifier,
        ) {
            children(closeMenu)
        }
    }
}

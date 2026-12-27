package app.marumaru.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.marumaru.ui.platform.iosNavigation
import app.marumaru.ui.platform.reduceMotion
import app.marumaru.ui.theme.switchColors

@Composable
fun ChoiceChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    enabled: Boolean = true,
    leadingIcon: @Composable (() -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    FilterChip(
        selected, onClick, label, enabled = enabled, leadingIcon = leadingIcon,
        shape = if (iosNavigation) CircleShape else RoundedCornerShape(10.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = if (iosNavigation) c.surfaceContainerHighest else Color.Transparent,
            labelColor = c.onSurface, selectedContainerColor = c.onSurface, selectedLabelColor = c.surface,
            selectedLeadingIconColor = c.surface,
        ),
        border = if (iosNavigation || selected) null else FilterChipDefaults.filterChipBorder(enabled, selected),
    )
}

@Composable
fun AppSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: SwitchColors = switchColors(),
) {
    if (!iosNavigation) {
        Switch(checked, onCheckedChange, modifier, enabled = enabled, colors = colors)
        return
    }
    // When the whole preference row toggles, the switch is only its visual state.
    val action = if (onCheckedChange == null) Modifier else Modifier.toggleable(
        checked, interactionSource = remember { MutableInteractionSource() }, indication = null,
        enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange,
    ).heightIn(min = 44.dp)
    val x by animateDpAsState(if (checked) 20.dp else 0.dp, tween(if (reduceMotion()) 0 else 170), label = "Switch")
    Box(modifier.then(action).alpha(if (enabled) 1f else .38f), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(51.dp, 31.dp).background(
                lerp(colors.uncheckedTrackColor, colors.checkedTrackColor, x.value / 20f),
                CircleShape,
            ).padding(2.dp),
        ) {
            Box(Modifier.offset(x = x).size(27.dp).background(lerp(colors.uncheckedThumbColor, colors.checkedThumbColor, x.value / 20f), CircleShape))
        }
    }
}

package app.marumaru.ui.components

import app.marumaru.ui.theme.primaryText
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.marumaru.ui.theme.Ix

/** Alo-ha's checkbox, as a mark only: the row around it takes the tap and tells screen readers its state. */
@Composable
fun CheckMark(checked: Boolean, modifier: Modifier = Modifier.size(24.dp)) = Mark(if (checked) Ix.CheckBox else Ix.CheckBoxEmpty, checked, modifier)

/** Alo-ha's radio button, as a mark only, like [CheckMark]. */
@Composable
fun RadioMark(selected: Boolean, modifier: Modifier = Modifier.size(24.dp)) = Mark(if (selected) Ix.RadioOn else Ix.RadioOff, selected, modifier)

@Composable
private fun Mark(icon: ImageVector, on: Boolean, modifier: Modifier) =
    Icon(icon, null, modifier, tint = if (on) MaterialTheme.colorScheme.primaryText else MaterialTheme.colorScheme.onSurfaceVariant)

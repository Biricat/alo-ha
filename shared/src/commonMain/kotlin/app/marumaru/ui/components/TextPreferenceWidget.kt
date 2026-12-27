// Copied from Mihon (https://github.com/mihonapp/mihon), Apache License 2.0.
// Modified for Alo-ha: package moved, previews removed, MaterialSymbols swapped for Material icons.
package app.marumaru.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import app.marumaru.ui.platform.iosNavigation
import app.marumaru.ui.theme.Ix
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

@Composable
fun TextPreferenceWidget(
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.onSurface,
    widget: @Composable (() -> Unit)? = null,
    enabled: Boolean = true,
    switchState: Boolean? = null,
    trailingValue: String? = null,
    disclosure: Boolean = false,
    onPreferenceClick: (() -> Unit)? = null,
) {
    val stackValue = iosNavigation && trailingValue != null && androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f
    val detail = if (stackValue) listOfNotNull(trailingValue, subtitle?.takeIf { it.isNotBlank() }).joinToString("\n") else subtitle
    BasePreferenceWidget(
        modifier = modifier,
        title = title,
        switchState = switchState,
        subcomponent = if (!detail.isNullOrBlank()) {
            {
                Text(
                    text = detail,
                    modifier = Modifier
                        .padding(horizontal = PrefsHorizontalPadding)
                        .secondaryItemAlpha(),
                    style = if (iosNavigation) MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 17.sp) else MaterialTheme.typography.bodySmall,
                    maxLines = Int.MAX_VALUE,
                )
            }
        } else {
            null
        },
        icon = if (icon != null) {
            {
                Icon(
                    imageVector = icon,
                    modifier = Modifier.size(if (iosNavigation) 21.dp else 24.dp),
                    tint = iconTint,
                    contentDescription = null,
                )
            }
        } else {
            null
        },
        onClick = onPreferenceClick,
        widget = if (iosNavigation && (disclosure || trailingValue != null)) {
            {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!stackValue && trailingValue != null) Text(trailingValue, Modifier.widthIn(max = 108.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
                    if (disclosure) {
                        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                        Icon(Ix.ChevronDown, null, Modifier.size(16.dp).rotate(if (rtl) 90f else -90f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        } else widget,
        enabled = enabled,
    )
}

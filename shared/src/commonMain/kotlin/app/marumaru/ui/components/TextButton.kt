package app.marumaru.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.marumaru.ui.platform.iosNavigation

/** Plain press feedback on iPhone and Material press feedback on Android. */
@Composable
fun TextButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding, content: @Composable RowScope.() -> Unit,
) {
    val ink = MaterialTheme.colorScheme.onSurface
    if (!iosNavigation) {
        androidx.compose.material3.TextButton(
            onClick, modifier, enabled, colors = ButtonDefaults.textButtonColors(contentColor = ink),
            contentPadding = contentPadding, content = content,
        )
        return
    }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val sheet = LocalSheetAction.current
    val style = if (sheet) MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium)
        else MaterialTheme.typography.labelLarge
    CompositionLocalProvider(LocalContentColor provides ink) {
        ProvideTextStyle(style) {
            Row(
                modifier.then(if (sheet) Modifier.fillMaxWidth().heightIn(min = 52.dp) else Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp))
                    .alpha(when { !enabled -> .38f; pressed -> .52f; else -> 1f })
                    .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
                    .padding(contentPadding),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, content = content,
            )
        }
    }
}

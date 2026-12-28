package app.marumaru.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.marumaru.ui.platform.iosNavigation

internal val LocalSheetAction = compositionLocalOf { false }

/** Compact forms and decisions. Keep controls reachable while the keyboard takes up space. */
@Composable
internal fun ActionDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    scrollableContent: Boolean = false,
    form: Boolean = false,
    secure: Boolean = false,
) {
    if (!iosNavigation) {
        AlertDialog(
            onDismissRequest, confirmButton, dismissButton = dismissButton, icon = icon, title = title, text = text,
            properties = if (secure) app.marumaru.ui.platform.keyDialogProperties else androidx.compose.ui.window.DialogProperties(),
        )
        return
    }
    AdaptiveSheet(onDismissRequest) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (form) {
                // Keep both actions above the keyboard, even when the fields need to scroll.
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { dismissButton?.invoke() }
                    icon?.invoke()
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { confirmButton() }
                }
            }
            Column(
                Modifier.weight(1f, fill = false)
                    .then(if (scrollableContent) Modifier else Modifier.verticalScroll(rememberScrollState()))
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (!form) icon?.invoke()
                Box(Modifier.semantics { heading() }) {
                    ProvideTextStyle(
                        MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold),
                        title,
                    )
                }
                if (text != null) ProvideTextStyle(MaterialTheme.typography.bodyMedium, text)
            }
            if (!form) {
                HorizontalDivider(thickness = .5.dp)
                CompositionLocalProvider(LocalSheetAction provides true) {
                    confirmButton()
                    dismissButton?.invoke()
                }
            }
        }
    }
}

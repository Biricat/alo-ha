// Copied from Mihon (https://github.com/mihonapp/mihon), Apache License 2.0.
// Modified for Hiroba: package moved, Mihon resource strings inlined, MaterialSymbols swapped for Material icons.
package app.marumaru.mihon

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Sheet with adaptive position aligned to bottom on small screen, otherwise aligned to center
 * and will not be able to dismissed with swipe gesture.
 *
 * Max width of the content is set to 460 dp.
 */
@Composable
fun AdaptiveSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    enableImplicitDismiss: Boolean = true,
    content: @Composable () -> Unit,
) {
    val window = LocalWindowInfo.current.containerSize
    val isTabletUi = with(LocalDensity.current) { minOf(window.width, window.height).toDp() } >= 720.dp

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = dialogProperties,
    ) {
        AdaptiveSheet(
            isTabletUi = isTabletUi,
            enableImplicitDismiss = enableImplicitDismiss,
            onDismissRequest = onDismissRequest,
            modifier = modifier,
        ) {
            content()
        }
    }
}

private val dialogProperties = DialogProperties(
    usePlatformDefaultWidth = false,
)

/** The app's sheet: from the bottom on phones, a centred dialog on wide windows. Screens use this, not Material's sheet. */
@Composable
fun BottomSheet(onDismiss: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    AdaptiveSheet(onDismissRequest = onDismiss, modifier = modifier, content = content)

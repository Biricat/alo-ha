package app.marumaru.ui.screens

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Keep the fields mounted while moving the actions into the scroller on short screens. */
@Composable
internal fun FormViewport(
    modifier: Modifier,
    actions: @Composable () -> Unit,
    fields: @Composable () -> Unit,
) {
    val fieldHeight = with(LocalDensity.current) { (16.sp.toDp() + 24.sp.toDp() + 40.dp).roundToPx() }
    var actionsHeight by remember { mutableIntStateOf(0) }
    // Preserve the tool strip's scroll position and open menus across keyboard changes.
    val currentActions by rememberUpdatedState(actions)
    val buttons = remember {
        movableContentOf {
            Column(Modifier.fillMaxWidth().onSizeChanged { actionsHeight = it.height }) { currentActions() }
        }
    }
    BoxWithConstraints(modifier) {
        val scrollActions = constraints.maxHeight - actionsHeight < fieldHeight
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                fields()
                if (scrollActions) buttons()
            }
            if (!scrollActions) buttons()
        }
    }
}

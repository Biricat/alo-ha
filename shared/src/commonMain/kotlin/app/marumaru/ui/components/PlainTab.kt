package app.marumaru.ui.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/** Material's tab with its label in the text color; the line under it shows which one is chosen, in the main color. */
@Composable
fun Tab(
    selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    text: @Composable (() -> Unit)? = null, icon: @Composable (() -> Unit)? = null,
    unselectedContentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) = androidx.compose.material3.Tab(
    selected, onClick, modifier, enabled, text, icon, selectedContentColor = MaterialTheme.colorScheme.onSurface, unselectedContentColor = unselectedContentColor,
)

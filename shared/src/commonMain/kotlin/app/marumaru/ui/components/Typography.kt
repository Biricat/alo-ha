// Copied from Mihon (https://github.com/mihonapp/mihon), Apache License 2.0.
// Modified for Alo-ha: package moved, resource strings inlined, MaterialSymbols swapped for Material icons.
package app.marumaru.ui.components

import app.marumaru.net.get
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight

val Typography.header: TextStyle
    @Composable
    get() = bodyMedium.copy(
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.SemiBold,
    )

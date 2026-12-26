// Copied from Mihon (https://github.com/mihonapp/mihon), Apache License 2.0.
// Modified for Alo-ha: package moved, resource strings inlined, MaterialSymbols swapped for Material icons.
package app.marumaru.ui.components

import app.marumaru.net.get
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.dp

val topSmallPaddingValues = PaddingValues(top = MaterialTheme.padding.small)

const val DISABLED_ALPHA = .38f
const val SECONDARY_ALPHA = .78f

class Padding {

    val extraLarge = 32.dp

    val large = 24.dp

    val medium = 16.dp

    val small = 8.dp

    val extraSmall = 4.dp
}

val MaterialTheme.padding: Padding
    get() = Padding()

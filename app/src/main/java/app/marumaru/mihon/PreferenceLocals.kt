// Copied from Mihon (https://github.com/mihonapp/mihon), Apache License 2.0.
// Modified for MaruMaru: package moved, previews removed, MaterialSymbols swapped for Material icons.
package app.marumaru.mihon

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.unit.dp

val LocalPreferenceHighlighted = compositionLocalOf(structuralEqualityPolicy()) { false }
val LocalPreferenceMinHeight = compositionLocalOf(structuralEqualityPolicy()) { 56.dp }

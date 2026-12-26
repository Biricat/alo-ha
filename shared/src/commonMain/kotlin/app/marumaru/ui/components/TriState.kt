// Copied from Mihon (https://github.com/mihonapp/mihon), Apache License 2.0.
// Modified for Hiroba: package moved, resource strings inlined, MaterialSymbols swapped for Material icons.
package app.marumaru.ui.components

enum class TriState {
    DISABLED, // Disable filter
    ENABLED_IS, // Enabled with "is" filter
    ENABLED_NOT, // Enabled with "not" filter
    ;

    fun next(): TriState {
        return when (this) {
            DISABLED -> ENABLED_IS
            ENABLED_IS -> ENABLED_NOT
            ENABLED_NOT -> DISABLED
        }
    }
}

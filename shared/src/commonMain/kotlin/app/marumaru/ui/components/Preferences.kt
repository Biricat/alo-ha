package app.marumaru.ui.components

import app.marumaru.i18n.uiText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.marumaru.ui.platform.iosNavigation
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.mainText

internal class PreferenceSections {
    val groups = linkedMapOf<String, MutableList<@Composable () -> Unit>>()
    fun section(title: String) { groups[title] = mutableListOf() }
    fun item(content: @Composable () -> Unit) { groups.values.last().add(content) }
}

/** Build the groups after applying network and feature flags, so dividers always sit between visible rows. */
@Composable
internal fun Preferences(padding: PaddingValues, largeTitle: String? = null, content: PreferenceSections.() -> Unit) {
    val groups = PreferenceSections().apply(content).groups
    val c = MaterialTheme.colorScheme
    val dark = c.surface.luminance() < .5f
    val background = if (!iosNavigation || dark) c.background else c.surfaceContainerHigh
    LazyColumn(Modifier.fillMaxSize().background(background), contentPadding = padding) {
        if (iosNavigation && largeTitle != null) item {
            Text(
                largeTitle, Modifier.padding(start = 20.dp, top = 12.dp).semantics { heading() },
                fontWeight = FontWeight.Bold, fontSize = 33.sp, lineHeight = 40.sp,
            )
        }
        groups.forEach { (name, rows) ->
            if (!iosNavigation) {
                item { PreferenceGroupHeader(name) }
                rows.forEach { render -> item { render() } }
            } else if (rows.isNotEmpty()) item(key = name) {
                Text(
                    name.uppercase(), Modifier.padding(start = 30.dp, top = 24.dp, bottom = 7.dp).semantics { heading() },
                    fontSize = 13.sp, lineHeight = 17.sp, color = c.onSurfaceVariant,
                )
                Column(
                    Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(16.dp))
                        .background(if (dark) c.surfaceContainerHigh else c.surface),
                ) {
                    rows.forEachIndexed { i, render ->
                        if (i > 0) HorizontalDivider(Modifier.padding(start = if (largeTitle == null) 16.dp else 53.dp), thickness = .5.dp, color = c.outline)
                        render()
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
internal fun <T> PreferencePicker(
    title: String, options: List<T>, selected: T, label: (T) -> String,
    dismiss: () -> Unit, pick: (T) -> Unit,
) {
    val rows: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).selectableGroup()) {
            options.forEach { option ->
                val chosen = option == selected
                Row(
                    Modifier.fillMaxWidth().selectable(chosen, role = Role.RadioButton) { pick(option); dismiss() }
                        .heightIn(min = 52.dp).padding(horizontal = if (iosNavigation) 20.dp else 0.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!iosNavigation) RadioMark(chosen)
                    Text(label(option), Modifier.weight(1f), fontSize = if (iosNavigation) 17.sp else 16.sp)
                    if (iosNavigation && chosen) Icon(Ix.Tick, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.mainText)
                }
            }
        }
    }
    if (iosNavigation) {
        AdaptiveSheet(onDismissRequest = dismiss) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, Modifier.padding(vertical = 12.dp).semantics { heading() }, fontWeight = FontWeight.SemiBold)
                Box(Modifier.weight(1f, fill = false)) { rows() }
                HorizontalDivider(thickness = .5.dp)
                TextButton(dismiss, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(uiText.cancel, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    } else AlertDialog(
        onDismissRequest = dismiss, title = { Text(title) }, text = rows,
        confirmButton = { TextButton(dismiss) { Text(uiText.cancel) } },
    )
}

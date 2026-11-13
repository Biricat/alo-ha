package app.marumaru

import app.marumaru.res.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.InputChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.marumaru.mihon.CheckboxItem
import app.marumaru.mihon.HeadingItem
import app.marumaru.mihon.RadioItem
import app.marumaru.mihon.SettingsChipRow
import app.marumaru.mihon.SettingsItemsPaddings
import app.marumaru.mihon.SliderItem
import app.marumaru.mihon.SortItem
import app.marumaru.mihon.TabbedDialog
import app.marumaru.mihon.TabbedDialogPaddings

enum class SheetPage { Filter, Sort, Display }

/**
 * Long-press Home (or the filter action) opens this: Mihon's library settings dialog.
 * Filter and Sort apply to every feed; Display only changes how Home looks.
 */
@Composable
fun FilterDisplaySheet(
    view: ViewSpec,
    filter: FilterSpec,
    page: SheetPage,
    onPage: (SheetPage) -> Unit,
    onChange: (ViewSpec) -> Unit,
    onFilter: (FilterSpec) -> Unit,
    onDismiss: () -> Unit,
) {
    val pager = rememberPagerState(initialPage = page.ordinal) { SheetPage.entries.size }
    LaunchedEffect(pager.currentPage) { onPage(SheetPage.entries[pager.currentPage]) }

    TabbedDialog(onDismissRequest = onDismiss, tabTitles = SheetPage.entries.map { it.name }, pagerState = pager) { i ->
        Column(Modifier.padding(vertical = TabbedDialogPaddings.Vertical).verticalScroll(rememberScrollState())) {
            when (SheetPage.entries[i]) {
                SheetPage.Filter -> FilterPage(filter, onFilter)
                SheetPage.Sort -> SortPage(filter, onFilter)
                SheetPage.Display -> DisplayPage(view.display) { onChange(view.copy(display = it)) }
            }
        }
    }
}

@Composable
private fun FilterPage(f: FilterSpec, set: (FilterSpec) -> Unit) {
    HeadingItem(stringResource(Res.string.networks))
    publicNetworks.forEach { n ->
        val on = n in f.networks
        CheckboxItem(n.label, on) { set(f.copy(networks = if (on) f.networks - n else f.networks + n)) }
    }
    HeadingItem(stringResource(Res.string.show))
    CheckboxItem(stringResource(Res.string.reposts_and_boosts), f.reposts) { set(f.copy(reposts = !f.reposts)) }
    CheckboxItem(stringResource(Res.string.kind_replies), f.replies) { set(f.copy(replies = !f.replies)) }
    CheckboxItem(stringResource(Res.string.only_posts_with_media), f.mediaOnly) { set(f.copy(mediaOnly = !f.mediaOnly)) }
    // Content warnings and muted words are set-once: Settings (Content warnings, Muted and blocked).
}

@Composable
private fun SortPage(f: FilterSpec, set: (FilterSpec) -> Unit) {
    SortItem(stringResource(Res.string.latest), sortDescending = true.takeIf { f.sort == Sort.Latest }) { set(f.copy(sort = Sort.Latest)) }
    SortItem(stringResource(Res.string.sort_liked), sortDescending = true.takeIf { f.sort == Sort.Top }) { set(f.copy(sort = Sort.Top)) }
}

@Composable
private fun DisplayPage(d: DisplaySpec, set: (DisplaySpec) -> Unit) {
    SettingsChipRow(stringResource(Res.string.layout)) {
        Layout.entries.forEach { l -> FilterChip(selected = d.layout == l, onClick = { set(d.copy(layout = l)) }, label = { Text(l.name) }) }
    }
    Chips(stringResource(Res.string.media), MediaMode.entries, d.media) { set(d.copy(media = it)) }
    // The rest are set-once preferences: Settings → Appearance.
}

/** Appearance: how everything looks, set once (the Home sheet keeps only what you switch while reading). */
@Composable
fun AppearanceScreen(vm: FeedViewModel) {
    val d = vm.view.display
    val set = { n: DisplaySpec -> vm.updateView(vm.view.copy(display = n, baseDisplay = n)) }
    androidx.compose.material3.Scaffold(topBar = { app.marumaru.mihon.AppBar(title = stringResource(Res.string.appearance), navigateUp = { vm.pop() }) }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
            Chips(stringResource(Res.string.theme), ThemeMode.entries, d.theme, { if (it == ThemeMode.System) "Match system" else if (it == ThemeMode.AMOLED) "Black (AMOLED)" else it.name }) { vm.setThemeEverywhere(it) }
            SliderItem(value = d.textSize, valueRange = 12..22, label = stringResource(Res.string.text_size), valueString = stringResource(Res.string.sp, (d.textSize).toString()), onChange = { set(d.copy(textSize = it)) })
            Chips(stringResource(Res.string.density), Spacing.entries, d.spacing) { set(d.copy(spacing = it)) }
            Chips(stringResource(Res.string.network_marker), Marker.entries, d.marker) { set(d.copy(marker = it)) }
            Chips(stringResource(Res.string.timestamps), TimeStyle.entries, d.time) { set(d.copy(time = it)) }
            Chips(stringResource(Res.string.avatars), AvatarShape.entries, d.avatar) { set(d.copy(avatar = it)) }
            HeadingItem(stringResource(Res.string.posts_2))
            CheckboxItem(stringResource(Res.string.show_counts), d.counts) { set(d.copy(counts = !d.counts)) }
        }
    }
}

@Composable
private fun <T> Chips(label: String, options: List<T>, selected: T, name: (T) -> String = { it.toString() }, onSelect: (T) -> Unit) =
    SettingsChipRow(label) { options.forEach { o -> FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(name(o)) }) } }

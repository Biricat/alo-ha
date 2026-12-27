// Copied from Mihon (https://github.com/mihonapp/mihon), Apache License 2.0.
// Modified for Alo-ha: package moved, resource strings inlined, MaterialSymbols swapped for Material icons.
package app.marumaru.ui.components

import app.marumaru.i18n.uiText
import androidx.compose.foundation.layout.*
import app.marumaru.ui.platform.reduceMotion
import app.marumaru.ui.platform.iosNavigation
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import app.marumaru.ui.theme.Ix
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import app.marumaru.ui.components.Tab
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEachIndexed
import kotlinx.coroutines.launch

object TabbedDialogPaddings {
    val Horizontal = 24.dp
    val Vertical = 8.dp
}

@Composable
fun TabbedDialog(
    onDismissRequest: () -> Unit,
    tabTitles: List<String>,
    modifier: Modifier = Modifier,
    tabOverflowMenuContent: (@Composable ColumnScope.(() -> Unit) -> Unit)? = null,
    pagerState: PagerState = rememberPagerState { tabTitles.size },
    content: @Composable (Int) -> Unit,
) {
    AdaptiveSheet(
        modifier = modifier,
        onDismissRequest = onDismissRequest,
    ) {
        val scope = rememberCoroutineScope()
        val still = reduceMotion()
        val choose: (Int) -> Unit = { index ->
            scope.launch { if (still) pagerState.scrollToPage(index) else pagerState.animateScrollToPage(index) }
        }

        Column {
            Row {
                if (iosNavigation) {
                    val c = MaterialTheme.colorScheme
                    Row(
                        Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 4.dp).selectableGroup()
                            .background(c.surfaceContainerHighest, RoundedCornerShape(12.dp)).padding(3.dp),
                    ) {
                        tabTitles.forEachIndexed { i, title ->
                            val active = pagerState.currentPage == i
                            Box(
                                Modifier.weight(1f).background(if (active) c.surface else Color.Transparent, RoundedCornerShape(9.dp))
                                    .selectable(active, role = Role.Tab) { choose(i) }.heightIn(min = 40.dp),
                                contentAlignment = Alignment.Center,
                            ) { Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal) }
                        }
                    }
                } else PrimaryTabRow(
                    modifier = Modifier.weight(1f),
                    selectedTabIndex = pagerState.currentPage,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    tabTitles.fastForEachIndexed { index, tab ->
                        Tab(
                            selected = pagerState.currentPage == index,
                            onClick = { choose(index) },
                            text = { TabText(text = tab) },
                            unselectedContentColor = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                tabOverflowMenuContent?.let { MoreMenu(it) }
            }

            HorizontalPager(
                modifier = if (tabTitles.size > 1) Modifier.fillMaxHeight(.56f) else Modifier,
                state = pagerState,
                verticalAlignment = Alignment.Top,
                pageContent = { page -> content(page) },
            )
        }
    }
}

@Composable
private fun MoreMenu(
    content: @Composable ColumnScope.(() -> Unit) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier.wrapContentSize(Alignment.TopStart)) {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = Ix.More,
                contentDescription = uiText.more,
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            content { expanded = false }
        }
    }
}

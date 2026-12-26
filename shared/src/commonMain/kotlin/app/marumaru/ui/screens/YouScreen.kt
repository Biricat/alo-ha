package app.marumaru.ui.screens

import app.marumaru.ui.platform.reduceMotion
import androidx.compose.runtime.mutableIntStateOf
import app.marumaru.features.PostActions
import app.marumaru.Tab
import app.marumaru.features.AccountTools
import app.marumaru.features.Lists
import app.marumaru.features.ProfileRef
import app.marumaru.model.Account
import app.marumaru.model.Person
import app.marumaru.net.friendly
import app.marumaru.net.get
import app.marumaru.net.list
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.state.Route
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.components.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import app.marumaru.ui.components.Tab
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.marumaru.ui.components.AppBar
import app.marumaru.ui.components.AppBarActions
import app.marumaru.ui.components.EmptyScreen
import app.marumaru.ui.components.EmptyScreenAction
import app.marumaru.ui.components.TabText
import kotlinx.coroutines.launch

/** Your profile on each network you've signed in to, one tab per account. */
@Composable
fun YouScreen(vm: FeedViewModel, initialAccount: Account?, onSelected: (String) -> Unit) {
    val accounts = vm.accounts
    val still = reduceMotion()
    val pager = rememberPagerState(initialPage = accounts.indexOf(initialAccount).coerceAtLeast(0)) { vm.accounts.size }
    val selected = accounts.getOrNull(pager.settledPage)?.key
    LaunchedEffect(selected) { selected?.let(onSelected) }
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            Column {
                AppBar(
                    title = "You", navigateUp = { vm.pop() },
                    actions = {
                        AppBarActions(
                            listOfNotNull(
                                app.marumaru.ui.components.AppBar.Action("Bookmarks", Ix.Bookmark, onClick = { vm.push(Route.Bookmarks) }).takeIf { vm.accounts.any { it.network in PostActions.canBookmark } },
                                app.marumaru.ui.components.AppBar.OverflowAction("Accounts", onClick = { vm.push(Route.Accounts) }),
                            ) + accounts.getOrNull(pager.currentPage)?.let { a ->
                                listOfNotNull(
                                    app.marumaru.ui.components.AppBar.OverflowAction("Edit profile", onClick = { vm.push(Route.EditProfile(a.key)) }),
                                    if (Lists.supported(a.network)) app.marumaru.ui.components.AppBar.OverflowAction("Lists", onClick = { vm.push(Route.ListsOf(a.key)) }) else null,
                                    if (AccountTools.hasFollowRequests(a.network)) app.marumaru.ui.components.AppBar.OverflowAction("Follow requests", onClick = { vm.push(Route.FollowRequests(a.key)) }) else null,
                                )
                            }.orEmpty(),
                        )
                    },
                )
                if (accounts.size > 1) {
                    PrimaryScrollableTabRow(selectedTabIndex = pager.currentPage.coerceAtMost(accounts.lastIndex), edgePadding = 0.dp) {
                        accounts.forEachIndexed { i, a ->
                            Tab(
                                selected = pager.currentPage == i,
                                onClick = { scope.launch { if (still) pager.scrollToPage(i) else pager.animateScrollToPage(i) } },
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        NetworkLogo(a.network, Modifier.size(16.dp))
                                        TabText(a.handle)
                                    }
                                },
                                unselectedContentColor = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        },
    ) { pad ->
        if (accounts.isEmpty()) {
            Box(Modifier.padding(pad)) {
                EmptyScreen(
                    "Sign in to see your profiles here, one per network.",
                    actions = listOf(EmptyScreenAction("Add account", Ix.UserAdd) { vm.push(Route.Accounts) }),
                )
            }
        } else {
            // Read the live list: the pager can ask for a page before this composition sees a new account.
            HorizontalPager(pager, Modifier.fillMaxSize().padding(pad), key = { vm.accounts.getOrNull(it)?.key ?: it }) { page -> vm.accounts.getOrNull(page)?.let { OwnProfile(vm, it) } }
        }
    }
}

@Composable
private fun OwnProfile(vm: FeedViewModel, a: Account) {
    var ref by remember(a.key) { mutableStateOf<Result<ProfileRef>?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(a.key, attempt) { ref = runCatching { vm.ownProfile(a) } }
    val r = ref
    when {
        r == null -> Loading()
        r.isFailure -> EmptyScreen(r.exceptionOrNull()?.friendly ?: "Couldn't load your profile.", actions = listOf(EmptyScreenAction("Retry", Ix.Refresh) { ref = null; attempt++ }))
        // Your handle and saved avatar show at once; the rest of the profile loads underneath.
        else -> r.getOrThrow().let { me -> ProfileContent(vm, me, known = Person(a.network, me.id, a.handle.removePrefix("@"), a.handle, app.marumaru.ui.state.Pictures.of(a), me.host, via = a.key)) }
    }
}

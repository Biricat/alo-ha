package app.marumaru

import app.marumaru.res.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.Tab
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
import app.marumaru.mihon.AppBar
import app.marumaru.mihon.AppBarActions
import app.marumaru.mihon.EmptyScreen
import app.marumaru.mihon.EmptyScreenAction
import app.marumaru.mihon.TabText
import kotlinx.coroutines.launch

/** Your profile on each network you've signed in to, one tab per account. */
@Composable
fun YouScreen(vm: FeedViewModel, bottom: PaddingValues, navigateUp: (() -> Unit)? = null) {
    val accounts = vm.accounts
    val pager = rememberPagerState { vm.accounts.size }
    val scope = rememberCoroutineScope()

    Scaffold(
        modifier = Modifier.padding(bottom),
        topBar = {
            Column {
                AppBar(
                    title = stringResource(Res.string.you),
                    navigateUp = navigateUp,
                    actions = {
                        AppBarActions(
                            listOf(
                                app.marumaru.mihon.AppBar.Action(stringResource(Res.string.bookmarks), Ix.Bookmark.vec(), onClick = { vm.push(Route.Bookmarks) }),
                                app.marumaru.mihon.AppBar.Action(stringResource(Res.string.settings), Ix.Setting.vec(), onClick = { vm.push(Route.Settings) }),
                                app.marumaru.mihon.AppBar.OverflowAction(stringResource(Res.string.accounts), onClick = { vm.push(Route.Accounts) }),
                            ) + accounts.getOrNull(pager.currentPage)?.let { a ->
                                listOfNotNull(
                                    app.marumaru.mihon.AppBar.OverflowAction(stringResource(Res.string.edit_profile), onClick = { vm.push(Route.EditProfile(a.key)) }),
                                    if (Lists.supported(a.network)) app.marumaru.mihon.AppBar.OverflowAction(stringResource(Res.string.lists), onClick = { vm.push(Route.ListsOf(a.key)) }) else null,
                                    if (AccountTools.hasFollowRequests(a.network)) app.marumaru.mihon.AppBar.OverflowAction(stringResource(Res.string.follow_requests), onClick = { vm.push(Route.FollowRequests(a.key)) }) else null,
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
                                onClick = { scope.launch { pager.animateScrollToPage(i) } },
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
                    stringResource(Res.string.sign_in_to_see_your_profiles_here_one_pe),
                    actions = listOf(EmptyScreenAction(stringResource(Res.string.add_account), Ix.UserAdd.vec()) { vm.push(Route.Accounts) }),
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
    LaunchedEffect(a.key) { ref = runCatching { vm.ownProfile(a) } }
    val r = ref
    when {
        r == null -> Loading()
        r.isFailure -> EmptyScreen(r.exceptionOrNull()?.friendly ?: stringResource(Res.string.couldn_t_load_your_profile))
        // Your handle and saved avatar show at once; the rest of the profile loads underneath.
        else -> r.getOrThrow().let { me -> ProfileContent(vm, me, known = Person(a.network, me.id, a.handle.removePrefix("@"), a.handle, vm.avatars[a.key], me.host, via = a.key)) }
    }
}

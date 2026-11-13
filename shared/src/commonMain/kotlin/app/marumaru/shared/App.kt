package app.marumaru.shared

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import app.marumaru.App
import app.marumaru.AppHost
import app.marumaru.FeedViewModel
import app.marumaru.Session

/** The whole app, as on Android: one view model over the shared screens. iOS and desktop start here. */
/** What the desktop's menu bar and tray ask the app to do. */
enum class AppCommand { NewPost, Refresh, Back, Inbox }

@Composable
fun MaruMaruApp(host: AppHost, redirects: kotlinx.coroutines.flow.Flow<String>? = null, commands: kotlinx.coroutines.flow.Flow<AppCommand>? = null) {
    val vm = viewModel { FeedViewModel(host, Session.store!!) }
    // Desktop: browser sign-ins come back through a local address the app listens on.
    if (redirects != null) androidx.compose.runtime.LaunchedEffect(redirects) { redirects.collect { vm.handleRedirect(it) } }
    if (commands != null) androidx.compose.runtime.LaunchedEffect(commands) {
        commands.collect { c ->
            when (c) {
                AppCommand.NewPost -> vm.push(app.marumaru.Route.Compose(null))
                AppCommand.Refresh -> when (vm.nav.tab) {
                    app.marumaru.Tab.Inbox -> vm.refreshInbox()
                    else -> vm.homeTabs.getOrNull(vm.homePage)?.let { vm.refresh(it, force = true) }
                }
                AppCommand.Back -> vm.pop()
                // New notifications arrived (streaming, desktop): the inbox takes them in.
                AppCommand.Inbox -> vm.refreshInbox()
            }
        }
    }
    App(vm)
}

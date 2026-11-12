package app.marumaru.shared

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import app.marumaru.App
import app.marumaru.AppHost
import app.marumaru.FeedViewModel
import app.marumaru.Session

/** The whole app, as on Android: one view model over the shared screens. iOS and desktop start here. */
@Composable
fun MaruMaruApp(host: AppHost) {
    val vm = viewModel { FeedViewModel(host, Session.store!!) }
    App(vm)
}

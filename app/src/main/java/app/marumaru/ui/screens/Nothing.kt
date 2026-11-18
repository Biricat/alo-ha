package app.marumaru.ui.screens

import app.marumaru.features.Sources
import app.marumaru.net.list
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.state.Route
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.vec
import androidx.compose.runtime.Composable
import app.marumaru.ui.components.EmptyScreen
import app.marumaru.ui.components.EmptyScreenAction

/** Sources that failed only because they need you signed in ("Bluesky: Sign in to see this."). */
fun needsSignIn(errors: List<String>) = errors.isNotEmpty() && errors.all { "Sign in" in it || "signed in" in it }

/**
 * An empty list's message. "Nothing here" only when every source answered; otherwise what went wrong
 * (each source's reason, in plain words), with Add account when signing in is the way out, and Retry.
 */
@Composable
fun NothingHere(vm: FeedViewModel, empty: String, errors: List<String>, retry: (() -> Unit)? = null) {
    val signIn = needsSignIn(errors)
    EmptyScreen(
        when {
            errors.isEmpty() -> empty
            signIn -> "Sign in to " + errors.map { it.substringBefore(':') }.distinct().joinToString(", ") + " to see this."
            else -> errors.joinToString("\n")
        },
        actions = listOfNotNull(
            EmptyScreenAction("Sign in", Ix.Add.vec()) { vm.push(Route.Accounts) }.takeIf { signIn },
            retry?.let { r -> EmptyScreenAction("Retry", Ix.Refresh.vec()) { r() } },
        ),
    )
}

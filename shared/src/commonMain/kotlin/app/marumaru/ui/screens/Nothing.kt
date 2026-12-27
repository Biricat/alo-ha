package app.marumaru.ui.screens

import app.marumaru.i18n.uiText
import app.marumaru.features.Sources
import app.marumaru.net.list
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.state.Route
import app.marumaru.ui.theme.Ix
import androidx.compose.runtime.Composable
import app.marumaru.ui.components.EmptyScreen
import app.marumaru.ui.components.EmptyScreenAction

/** Sources that failed only because they need you signed in ("Bluesky: Sign in to see this."). */
/** An error without the part of a feed it came from ("Bluesky · #birds: …", see CustomFeeds.jobs), which people don't need. */
fun plainError(e: String) = if (" · " in e.substringBefore(": ")) e.substringAfter(": ") else e

fun needsSignIn(errors: List<String>) = errors.isNotEmpty() && errors.all { uiText.signInRequired in it || "Sign in" in it || "signed in" in it }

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
            signIn -> uiText.signInToSeePosts(errors.map { plainError(it).substringBefore(':') }.distinct().joinToString(", "))
            else -> errors.map(::plainError).distinct().joinToString("\n")
        },
        actions = listOfNotNull(
            EmptyScreenAction(uiText.signIn, Ix.Add) { vm.push(Route.Accounts) }.takeIf { signIn },
            retry?.let { r -> EmptyScreenAction(uiText.retry, Ix.Refresh) { r() } },
        ),
    )
}

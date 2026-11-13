package app.marumaru

import app.marumaru.res.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.runtime.Composable
import app.marumaru.mihon.EmptyScreen
import app.marumaru.mihon.EmptyScreenAction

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
            signIn -> stringResource(Res.string.sign_in_to_2) + errors.map { it.substringBefore(':') }.distinct().joinToString(", ") + " to see this."
            else -> errors.joinToString("\n")
        },
        actions = listOfNotNull(
            EmptyScreenAction(stringResource(Res.string.sign_in), Ix.Add.vec()) { vm.push(Route.Accounts) }.takeIf { signIn },
            retry?.let { r -> EmptyScreenAction(stringResource(Res.string.retry), Ix.Refresh.vec()) { r() } },
        ),
    )
}

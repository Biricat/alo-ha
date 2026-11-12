package app.marumaru

import androidx.compose.runtime.Composable
import app.marumaru.res.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/** Text for people: one of the app's own strings (translated), or text a server wrote, shown as is. */
sealed interface UserText {
    data class Str(val res: StringResource, val args: List<Any> = emptyList()) : UserText
    data class Raw(val text: String) : UserText
}

@Composable
fun UserText.text(): String = when (this) {
    is UserText.Str -> stringResource(res, *args.toTypedArray())
    is UserText.Raw -> text
}

suspend fun UserText.resolve(): String = when (this) {
    is UserText.Str -> getString(res, *args.toTypedArray())
    is UserText.Raw -> text
}

/** What went wrong, in words for people: never raw JSON, HTML or exception names. The app's own error("…") texts pass through. */
val Throwable.userText: UserText get() = when (this) {
    is HttpError -> when (code) {
        401 -> UserText.Str(Res.string.error_sign_in)
        404, 410 -> UserText.Str(Res.string.error_gone)
        429 -> UserText.Str(Res.string.error_busy)
        in 500..599 -> UserText.Str(Res.string.error_server)
        else -> message?.let(::humane)?.takeIf(::readable)?.let(UserText::Raw) ?: UserText.Str(Res.string.error_refused)
    }
    is io.ktor.client.plugins.HttpRequestTimeoutException -> UserText.Str(Res.string.error_timeout)
    else -> platformFriendly(this) ?: when (this) {
        is kotlinx.serialization.SerializationException -> UserText.Str(Res.string.error_unreadable)
        // shortcut: the clients' own error("…") texts are English; they become string resources as each network is ported.
        is IllegalStateException, is IllegalArgumentException, is UnsupportedOperationException ->
            message?.takeIf(::readable)?.let(UserText::Raw) ?: UserText.Str(Res.string.error_generic)
        else -> UserText.Str(Res.string.error_generic)
    }
}

/**
 * [userText] as a plain string, for the error lists still built as text. They become structured (source and
 * UserText) with EmptyState in step 7, and this goes.
 */
val Throwable.friendly: String get() = userText.let { t -> if (t is UserText.Raw) t.text else kotlinx.coroutines.runBlocking { t.resolve() } }

/** Network failures as the platform reports them (Java's IOExceptions on Android, NSError on iOS). */
expect fun platformFriendly(t: Throwable): UserText?

private fun humane(m: String) = if (Regex("[a-z0-9_]+").matches(m)) m.replace('_', ' ').replaceFirstChar { it.uppercase() } + "." else m

private fun readable(m: String) = m.isNotBlank() && m.length < 160 && m.none { it == '<' || it == '{' } && !m.startsWith("HTTP ") && "xception" !in m && "JSON" !in m

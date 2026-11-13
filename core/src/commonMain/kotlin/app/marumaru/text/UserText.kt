package app.marumaru

/** The app's own messages; the UI shows each in the person's language (string resources named error_<name>). */
enum class Msg { SignIn, Gone, Busy, Server, Refused, Timeout, Offline, Insecure, Unreachable, Unreadable, Generic, EncryptedMessage, CouldntDecrypt, GroupNeedsDmRelays, MessageDeleted }

/** Text for people: one of the app's own messages (translated by the UI), or text a server wrote, shown as is. */
sealed interface UserText {
    data class Str(val msg: Msg, val args: List<Any> = emptyList()) : UserText
    data class Raw(val text: String) : UserText

    companion object {
        /** Turns a [Msg] into words; the UI installs its string resources here at start. */
        var resolver: suspend (Msg, List<Any>) -> String = { m, _ -> m.name }
    }
}

suspend fun UserText.resolve(): String = when (this) {
    is UserText.Str -> UserText.resolver(msg, args)
    is UserText.Raw -> text
}

/** What went wrong, in words for people: never raw JSON, HTML or exception names. The app's own error("…") texts pass through. */
val Throwable.userText: UserText get() = when (this) {
    is HttpError -> when (code) {
        401 -> UserText.Str(Msg.SignIn)
        404, 410 -> UserText.Str(Msg.Gone)
        429 -> UserText.Str(Msg.Busy)
        in 500..599 -> UserText.Str(Msg.Server)
        else -> message?.let(::humane)?.takeIf(::readable)?.let(UserText::Raw) ?: UserText.Str(Msg.Refused)
    }
    is io.ktor.client.plugins.HttpRequestTimeoutException -> UserText.Str(Msg.Timeout)
    else -> platformFriendly(this) ?: when (this) {
        is kotlinx.serialization.SerializationException -> UserText.Str(Msg.Unreadable)
        // shortcut: the clients' own error("…") texts are English; they become string resources as each network is ported.
        is IllegalStateException, is IllegalArgumentException, is UnsupportedOperationException ->
            message?.takeIf(::readable)?.let(UserText::Raw) ?: UserText.Str(Msg.Generic)
        else -> UserText.Str(Msg.Generic)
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

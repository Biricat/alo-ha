package app.marumaru

import androidx.compose.runtime.Composable
import app.marumaru.res.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/** Each [Msg]'s string resource. */
val Msg.res: StringResource get() = when (this) {
    Msg.SignIn -> Res.string.error_sign_in
    Msg.Gone -> Res.string.error_gone
    Msg.Busy -> Res.string.error_busy
    Msg.Server -> Res.string.error_server
    Msg.Refused -> Res.string.error_refused
    Msg.Timeout -> Res.string.error_timeout
    Msg.Offline -> Res.string.error_offline
    Msg.Insecure -> Res.string.error_insecure
    Msg.Unreachable -> Res.string.error_unreachable
    Msg.Unreadable -> Res.string.error_unreadable
    Msg.Generic -> Res.string.error_generic
    Msg.EncryptedMessage -> Res.string.encrypted_message
    Msg.CouldntDecrypt -> Res.string.couldnt_decrypt
    Msg.GroupNeedsDmRelays -> Res.string.error_group_dm_relays
    Msg.MessageDeleted -> Res.string.message_deleted
}

/** Puts the app's translated strings behind [UserText.resolve] (call once at start). */
fun installUserText() { UserText.resolver = { m, args -> getString(m.res, *args.toTypedArray()) } }

@Composable
fun UserText.text(): String = when (this) {
    is UserText.Str -> stringResource(msg.res, *args.toTypedArray())
    is UserText.Raw -> text
}

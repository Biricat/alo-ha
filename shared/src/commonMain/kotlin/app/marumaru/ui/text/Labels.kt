package app.marumaru

import androidx.compose.runtime.Composable
import app.marumaru.res.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The words each choice shows in the person's language (the enums in core carry no text of their own). */
val NoticeKind.res: StringResource get() = when (this) {
    NoticeKind.Mention -> Res.string.kind_mentions
    NoticeKind.Reply -> Res.string.kind_replies
    NoticeKind.Reaction -> Res.string.kind_reactions
    NoticeKind.Repost -> Res.string.kind_reposts
    NoticeKind.Follow -> Res.string.kind_follows
    NoticeKind.Other -> Res.string.kind_other
}

val Connection.res: StringResource get() = when (this) {
    Connection.Followers -> Res.string.conn_followers
    Connection.Following -> Res.string.conn_following
    Connection.Mutuals -> Res.string.conn_mutuals
}

val AutoplayMode.res: StringResource get() = when (this) {
    AutoplayMode.Always -> Res.string.autoplay_always
    AutoplayMode.Wifi -> Res.string.autoplay_wifi
    AutoplayMode.Never -> Res.string.autoplay_never
}

val ReplySort.res: StringResource get() = when (this) {
    ReplySort.Top -> Res.string.sort_top
    ReplySort.Liked -> Res.string.sort_liked
    ReplySort.Newest -> Res.string.sort_newest
    ReplySort.Oldest -> Res.string.sort_oldest
}

val BlockKind.res: StringResource get() = when (this) {
    BlockKind.Blocked -> Res.string.block_blocked
    BlockKind.Muted -> Res.string.block_muted
    BlockKind.Server -> Res.string.block_servers
    BlockKind.Community -> Res.string.block_communities
}

val ReportReason.res: StringResource get() = when (this) {
    ReportReason.Spam -> Res.string.reason_spam
    ReportReason.Harassment -> Res.string.reason_harassment
    ReportReason.Sexual -> Res.string.reason_sexual
    ReportReason.Violence -> Res.string.reason_violence
    ReportReason.Illegal -> Res.string.reason_illegal
    ReportReason.Misleading -> Res.string.reason_misleading
    ReportReason.Other -> Res.string.reason_other
}

val Tab.res: StringResource get() = when (this) {
    Tab.Home -> Res.string.tab_home
    Tab.Discover -> Res.string.tab_discover
    Tab.Inbox -> Res.string.tab_inbox
    Tab.Messages -> Res.string.messages
}

@Composable fun NoticeKind.text() = stringResource(res)
@Composable fun Connection.text() = stringResource(res)
@Composable fun AutoplayMode.text() = stringResource(res)
@Composable fun ReplySort.text() = stringResource(res)
@Composable fun BlockKind.text() = stringResource(res)
@Composable fun ReportReason.text() = stringResource(res)
@Composable fun Tab.text() = stringResource(res)

val Privacy.res: StringResource get() = when (this) {
    Privacy.Encrypted -> Res.string.privacy_encrypted
    Privacy.ContactsVisible -> Res.string.privacy_contacts
    Privacy.ServerReads -> Res.string.privacy_server
}

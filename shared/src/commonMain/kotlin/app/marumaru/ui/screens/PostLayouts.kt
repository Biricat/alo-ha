package app.marumaru

import org.jetbrains.compose.resources.stringResource
import app.marumaru.res.*
import org.jetbrains.compose.resources.DrawableResource

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import app.marumaru.mihon.secondaryItemAlpha
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.text.withStyle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import kotlin.math.roundToInt
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddReaction
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Star
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.AddReaction
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlin.time.Instant

/** Things every post renderer needs besides the post: display settings, what the reader has revealed, and how to open a post. */
class PostEnv(
    val display: DisplaySpec,
    val cwMode: CwMode,
    val revealed: Set<String>,
    val reveal: (String) -> Unit,
    val open: (Post) -> Unit,
    val openProfile: (Post) -> Unit = {},
    val reply: (Post) -> Unit = {},
    val like: (Post) -> Unit = {},
    val downvote: (Post) -> Unit = {},
    val repost: (Post) -> Unit = {},
    val share: (Post) -> Unit = {},
    val openUrl: (String) -> Unit = {},
    val openMedia: (Post, Int) -> Unit = { _, _ -> },
    /** For the post menu's account-dependent actions (bookmark, translate, moderation); null in previews. */
    val vm: FeedViewModel? = null,
    /** True in the For you feed, which adds "Show less like this". */
    val forYou: Boolean = false,
    /** In a thread: the post it's about, so its author's replies get an OP chip. */
    val op: Post? = null,
)

val LocalPostEnv = compositionLocalOf<PostEnv> { error("PostEnv not provided") }


fun timeLabel(t: Instant, style: TimeStyle, now: Instant = kotlin.time.Clock.System.now()): String {
    val ago = now - t
    return when (style) {
        TimeStyle.Relative -> when {
            ago.inWholeMinutes < 1 -> "now"
            ago.inWholeHours < 1 -> "${ago.inWholeMinutes}m"
            ago.inWholeDays < 1 -> "${ago.inWholeHours}h"
            else -> "${ago.inWholeDays}d"
        }
        TimeStyle.Absolute -> t.toEpochMilliseconds().let { if (ago.inWholeDays < 1) clockLabel(it) else dayLabel(it) }
    }
}

private fun count(n: Int?, noun: String) = n?.let { "$it $noun" }

@Composable
private fun Modifier.originStripe(p: Post): Modifier {
    if (LocalPostEnv.current.display.marker != Marker.Stripe) return this
    val c = HomeSoftware.of(p).tint
    return drawBehind { drawRect(c, size = Size(3.dp.toPx(), size.height)) }
}

@Composable
fun Avatar(p: Post, size: Int = 40) {
    val env = LocalPostEnv.current
    val shape = if (env.display.avatar == AvatarShape.Circle) CircleShape else RoundedCornerShape(28)
    Box(Modifier.size(size.dp).clickable(onClickLabel = stringResource(Res.string.open_profile)) { env.openProfile(p) }) {
        LetterAvatar(p.author, p.handle, Modifier.fillMaxSize().clip(shape))
        if (p.avatar != null) AsyncImage(
            model = p.avatar,
            contentDescription = "${p.author}, ${p.sourceName}",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().clip(shape),
        )
        if (env.display.marker == Marker.Badge) {
            if (p.fromThreads) ThreadsBadge(Modifier.align(Alignment.BottomEnd)) else NetworkBadge(HomeSoftware.of(p), Modifier.align(Alignment.BottomEnd))
        }
    }
}


@Composable
private fun Meta(p: Post, showHandle: Boolean = true) {
    val env = LocalPostEnv.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    // Name, then the community or topic it was posted in, then the age, then the overflow menu at the edge.
    // Name and handle stack tightly in one column; the ⋯ button sits beside both lines, so its
    // 40dp touch target never stretches the name line (which pushed the handle down).
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RichName(p.author, p, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall)
                env.op?.takeIf { it.id != p.id && it.network == p.network && it.authorId == p.authorId }?.let {
                    Text(
                        stringResource(Res.string.author),
                        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 1.dp)
                            .describedAs(stringResource(Res.string.author_of_the_post)),
                    )
                }
                p.community?.let { c ->
                    Icon(Ix.ArrowRight.vec(), null, Modifier.size(12.dp), tint = muted)
                    // The full name: community@server, the server part muted. Tapping opens the community.
                    val full = c.removePrefix("c/")
                    Text(
                        androidx.compose.ui.text.buildAnnotatedString {
                            append(full.substringBefore('@'))
                            if ('@' in full) withStyle(androidx.compose.ui.text.SpanStyle(color = muted, fontWeight = FontWeight.Normal)) { append("@" + full.substringAfter('@')) }
                        },
                        style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).clickable(onClickLabel = stringResource(Res.string.open, (full).toString())) { env.vm?.openGroupOf(p) },
                    )
                }
                if (env.display.marker == Marker.Name) Text(HomeSoftware.of(p).let { networkName(it, if (it == p.network) p.host else p.authorDomain) }, color = HomeSoftware.of(p).tint, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                Text(timeLabel(p.createdAt, env.display.time), color = muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            }
            // The account's handle sits right under the name, e.g. @someone@mastodon.social.
            if (showHandle) Text(p.handle, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            // Replies say who they answer, so they don't read as new posts.
            if (p.replyingTo != null && p.replyingTo != p.handle) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Ix.Message.vec(), null, Modifier.size(12.dp), tint = muted)
                Text(stringResource(Res.string.replying_to, (p.replyingTo).toString()), color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
        }
        // Pulled up and right so the dots line up with the name and the post's edge.
        PostMenu(p, Modifier.offset(x = 10.dp, y = (-10).dp).then(if (showHandle) Modifier else Modifier.height(24.dp)))
    }
}

@Composable
private fun PostMenu(p: Post, modifier: Modifier = Modifier) {
    val env = LocalPostEnv.current
    val vm = env.vm
    var open by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<String?>(null) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    // A right-click on the post opens this menu.
    if (vm?.contextMenuFor == p.id) LaunchedEffect(Unit) { open = true; vm.contextMenuFor = null }
    Box(
        modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = stringResource(Res.string.more_options_for_this_post)) { open = true },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Ix.More.vec(), stringResource(Res.string.more_options), Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            fun item(label: String, icon: DrawableResource, danger: Boolean = false, action: () -> Unit) = @Composable {
                DropdownMenuItem(
                    text = { Text(label, color = if (danger) MaterialTheme.colorScheme.error else Color.Unspecified) },
                    leadingIcon = { Icon(icon.vec(), null, Modifier.size(20.dp), tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) },
                    onClick = { open = false; action() },
                )
            }
            val own = vm?.owner(p)
            val actors = vm?.let { Social.actors(p, it.accounts) }.orEmpty()
            val signedIn = actors.isNotEmpty()
            if (vm != null) {
                when {
                    vm.translations.containsKey(p.id) -> item(stringResource(Res.string.show_original), Ix.Translate) { vm.showOriginal(p) }()
                    // Offered whenever the language isn't yours; unknown languages are detected when you tap it.
                    vm.langOf(p).let { it == null || Lang.canTranslate(it) } && Lang.hasWords(listOfNotNull(p.title, p.text).joinToString(" ")) ->
                        item(vm.langOf(p)?.let { stringResource(Res.string.translate_from, (Lang.name(it)).toString()) } ?: stringResource(Res.string.translate), Ix.Translate) { vm.translate(p) }()
                }
                // Always offered: without an account that can, tapping says which one to add.
                item(if (p.bookmarked) stringResource(Res.string.remove_bookmark) else stringResource(Res.string.bookmark), Ix.Bookmark) {
                    if (actors.any { PostActions.canBookmark(it.network) }) vm.toggleBookmark(p) else vm.needAccount = "Bookmark with a ${p.sourceName} account."
                }()
                item(stringResource(Res.string.quote), Ix.QuoteUp) {
                    if (vm.accounts.any { Social.canQuote(it, p) }) vm.push(Route.Compose(null, quote = p)) else vm.needAccount = "Quote with a ${p.sourceName} account."
                }()
            }
            if (p.network.client.federation != Federation.None) item(stringResource(Res.string.share), Ix.Send) { env.share(p) }()
            p.url?.let { url -> item(stringResource(Res.string.copy_link), Ix.Link) { clipboard.setText(androidx.compose.ui.text.AnnotatedString(url)) }() }
            p.url?.let { item(stringResource(Res.string.open_on, (p.sourceName).toString()), Ix.Open) { env.openUrl(it) }() }
            item(stringResource(Res.string.view_profile), Ix.User) { env.openProfile(p) }()
            if (vm != null) {
                if (own != null) {
                    HorizontalDivider(thickness = 0.5.dp)
                    if (p.network.client.capabilities(own).edits) item(stringResource(Res.string.edit_2), Ix.Edit) { vm.push(Route.Compose(null, editing = p)) }()
                    item(stringResource(Res.string.delete), Ix.Trash, danger = true) { dialog = "delete" }()
                } else {
                    HorizontalDivider(thickness = 0.5.dp)
                    val trusted = personKey(p.network, p.handle) in vm.filter.trustedPeople
                    item(if (trusted) stringResource(Res.string.stop_trusting, (p.handle).toString()) else stringResource(Res.string.trust, (p.handle).toString()), Ix.Shield) { vm.setTrusted(p, !trusted) }()
                    item(stringResource(Res.string.not_interested), Ix.EyeSlash) { vm.showLess(p) }()
                    item(stringResource(Res.string.don_t_recommend, (p.handle).toString()), Ix.Minus) { vm.dontRecommend(p) }()
                    item(stringResource(Res.string.mute_2, (p.handle).toString()), Ix.VolumeSlash) { vm.block(p.target(), mute = true) }()
                    item(stringResource(Res.string.block_2, (p.handle).toString()), Ix.Forbidden, danger = true) { dialog = "block" }()
                    p.authorDomain.takeIf { '.' in it && p.network.client.needsServer }?.let { d ->
                        item(stringResource(Res.string.block_2, (d).toString()), Ix.Global, danger = true) { dialog = "server:$d" }()
                    }
                    vm.moderating(p)?.let { m ->
                        HorizontalDivider(thickness = 0.5.dp)
                        val name = m.name.substringBefore('@')
                        if (!p.id.startsWith("lemmy-c:")) {
                            item(if (p.featured) stringResource(Res.string.unpin_in, (name).toString()) else stringResource(Res.string.pin_in, (name).toString()), Ix.Star) { vm.modFeature(p, !p.featured) }()
                            item(if (p.locked) stringResource(Res.string.unlock_comments) else stringResource(Res.string.lock_comments), Ix.Lock) { vm.modLock(p, !p.locked) }()
                        }
                        item(stringResource(Res.string.remove_from, (name).toString()), Ix.Trash, danger = true) { dialog = "modremove" }()
                        item(stringResource(Res.string.ban_from, (p.handle).toString(), (name).toString()), Ix.Forbidden, danger = true) { dialog = "modban" }()
                    }
                    if (vm.groupOwner(p) != null) item(stringResource(Res.string.remove_from_group), Ix.Trash, danger = true) { vm.unshare(p) }()
                    if (p.network.client.moderation?.canBlockCommunity == true && p.community != null) item("Block ${p.community!!.removePrefix("c/").substringBefore('@')}", Ix.Forbidden, danger = true) { vm.blockCommunity(p) }()
                    item(stringResource(Res.string.report), Ix.Flag, danger = true) { dialog = "report" }()
                }
            }
        }
    }
    val d = dialog
    if (vm != null && d != null) {
        when {
            d == "report" -> ReportDialog(vm, p.target()) { dialog = null }
            d == "modremove" -> ConfirmDialog(stringResource(Res.string.remove_this_from_the_community), stringResource(Res.string.members_won_t_see_it_any_more), stringResource(Res.string.remove), { dialog = null }) { vm.modRemove(p, true) }
            d == "modban" -> ConfirmDialog(stringResource(Res.string.ban_2, (p.handle).toString()), stringResource(Res.string.they_can_t_post_or_comment_in_the_commun), stringResource(Res.string.ban), { dialog = null }) { vm.modBan(p, removeData = true) }
            d == "delete" -> ConfirmDialog(stringResource(Res.string.delete_this_post), stringResource(Res.string.it_s_removed_from_copies_other_servers_a, (p.sourceName).toString()), stringResource(Res.string.delete), { dialog = null }) { vm.deletePost(p) }
            d == "block" -> ConfirmDialog(
                stringResource(Res.string.block_3, (p.handle).toString()),
                stringResource(Res.string.you_won_t_see_their_posts_anywhere_in_hi) + if (vm.accounts.any { it.network == p.network }) " They'll also be blocked on your ${p.sourceName} account." else "",
                stringResource(Res.string.block), { dialog = null },
            ) { vm.block(p.target(), mute = false) }
            d.startsWith("server:") -> d.removePrefix("server:").let { domain ->
                ConfirmDialog(
                    stringResource(Res.string.block_3, (domain).toString()),
                    stringResource(Res.string.hides_everyone_on_across_all_your_feeds, (domain).toString()),
                    stringResource(Res.string.block_server), { dialog = null },
                ) { vm.blockServer(domain) }
            }
        }
    }
}

/**
 * YouTube-style: a full-width 16:9 thumbnail with its duration, then the channel's avatar beside the title
 * and "channel · views · age". Tapping the thumbnail plays it; tapping the rest opens the post and its comments.
 */
/** How tall an upright video stands in a list: most of a phone screen, leaving its title and the next one in view. */
private val TALL_VIDEO = 520.dp

@Composable
fun VideoCard(p: Post) {
    val env = LocalPostEnv.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(Res.string.open_post)) { env.open(p) }.postActions(p).padding(bottom = env.display.spacing.vertical + 4.dp)) {
        val first = p.media.firstOrNull()
        // Each video in its own shape (known before it loads, so nothing jumps): an upright one stays upright, centred
        // on black and no taller than [TALL_VIDEO], instead of being cropped to a wide frame.
        val aspect = first?.aspect?.coerceIn(9f / 16f, 21f / 9f) ?: (16f / 9f)
        when {
            first != null && aspect < 1f -> Box(Modifier.fillMaxWidth().background(Color.Black), contentAlignment = Alignment.Center) {
                val frame = Modifier.height(TALL_VIDEO).aspectRatio(aspect, matchHeightConstraintsFirst = true)
                if (first.video) InlineVideo(p, first, frame) else MediaImage(p, first, frame)
            }
            first?.video == true -> InlineVideo(p, first, Modifier.fillMaxWidth().aspectRatio(aspect))
            first != null -> MediaImage(p, first, Modifier.fillMaxWidth().aspectRatio(aspect))
            else -> QuoteCard(p, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        }
        Row(Modifier.padding(start = 12.dp, top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Avatar(p, 36)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val title = p.title ?: p.text
                Text(title, style = MaterialTheme.typography.titleSmall.copy(fontSize = MaterialTheme.typography.bodyLarge.fontSize), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(
                        p.author,
                        p.views?.let { stringResource(Res.string.views, (compact(it)).toString()) } ?: p.appreciations?.takeIf { env.display.counts }?.let { "${compact(it)} ${p.network.appreciations}" },
                        timeLabel(p.createdAt, TimeStyle.Relative) + if (env.display.time == TimeStyle.Relative) " ago" else "",
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            PostMenu(p)
        }
    }
}

/** Misskey's emoji reactions as chips; tapping one reacts with it. Hidden by a setting. */
@Composable
private fun Reactions(p: Post) {
    val env = LocalPostEnv.current
    val vm = env.vm ?: return
    if (!vm.showReactions || p.reactions.isEmpty()) return
    val shown = p.reactions.take(10)
    androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        shown.forEach { r ->
            val label = r.emoji.removeSurrounding(":").substringBefore('@')
            Row(
                Modifier.clip(RoundedCornerShape(50))
                    .background(if (r.mine) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(0.5.dp, if (r.mine) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline, RoundedCornerShape(50))
                    .clickable(onClickLabel = if (r.mine) stringResource(Res.string.remove_your_reaction, (label).toString()) else stringResource(Res.string.react_with, (label).toString())) { vm.react(p, r.emoji) }
                    .semantics(mergeDescendants = true) { contentDescription = "$label, ${r.count}" + if (r.mine) ", yours" else "" }
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (r.url != null) AsyncImage(r.url, null, Modifier.size(18.dp)) else Text(r.emoji, style = MaterialTheme.typography.bodyMedium)
                Text(compact(r.count), style = MaterialTheme.typography.labelMedium)
            }
        }
        if (p.reactions.size > shown.size) Text("+${p.reactions.size - shown.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 3.dp))
    }
}

/** What a post carries besides its own text and media: a quoted post, a linked post shown like one, or a link card. */
@Composable
private fun Attachments(p: Post) {
    val env = LocalPostEnv.current
    p.quoted?.let { return QuotedPost(it) }
    val link = remember(p.id) { Links.firstPostLink(p) }
    val vm = env.vm
    if (link != null && vm != null) {
        LaunchedEffect(link) { vm.linkedPost(link) }
        vm.linked[link]?.let { return QuotedPost(it) }
    }
    // YouTube links become a playable video card.
    val yt = remember(p.id) { Web.firstYoutube(p) }
    if (yt != null) return YoutubeCard(yt)
    val card = p.card ?: run {
        // No card from the server: build one from the page itself.
        val web = remember(p.id) { if (link == null) Web.firstWebLink(p) else null } ?: return
        if (vm == null) return
        LaunchedEffect(web) { vm.preview(web) }
        vm.previews[web] ?: return
    }
    // Never the same picture twice: a card whose picture the post already shows keeps just its words.
    val same = card.image != null && p.media.any { it.url == card.image || it.thumb == card.image }
    LinkCardView(if (same) card.copy(image = null) else card)
}

@Composable
private fun YoutubeCard(id: String) {
    val env = LocalPostEnv.current
    val vm = env.vm
    if (vm != null) LaunchedEffect(id) { vm.youtubeInfo(id) }
    val info = vm?.youtube?.get(id)
    val shape = RoundedCornerShape(12.dp)
    // Plays right here in the post: the still turns into YouTube's player.
    var playing by remember(id) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(top = 4.dp).clip(shape).border(0.5.dp, MaterialTheme.colorScheme.outline, shape)
            .clickable(enabled = !playing, onClickLabel = stringResource(Res.string.play_video)) { playing = true },
    ) {
        if (playing) YoutubePlayer(id, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        else Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
            AsyncImage("https://i.ytimg.com/vi/$id/hqdefault.jpg", null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.align(Alignment.Center).size(56.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Ix.PlayBold.vec(), stringResource(Res.string.play), tint = Color.White)
            }
        }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(Res.string.youtube) + (info?.channel?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            info?.title?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun LinkCardView(c: LinkCard) {
    val env = LocalPostEnv.current
    val shape = RoundedCornerShape(12.dp)
    val vm = env.vm
    val feed = c.feed ?: vm?.previews?.get(c.url)?.feed
    Column(
        Modifier.fillMaxWidth().padding(top = 4.dp).clip(shape).border(0.5.dp, MaterialTheme.colorScheme.outline, shape)
            .clickable(onClickLabel = if (feed != null) stringResource(Res.string.read_in_app) else stringResource(Res.string.open_link)) { if (vm != null) vm.openCard(c.url, env.openUrl) else env.openUrl(c.url) },
    ) {
        // A picture that doesn't load leaves no empty box: the card keeps just its words.
        var failed by remember(c.image) { mutableStateOf(false) }
        c.image?.takeIf { !failed }?.let { AsyncImage(it, null, contentScale = ContentScale.Crop, onError = { failed = true }, modifier = Modifier.fillMaxWidth().aspectRatio(1.91f).background(MaterialTheme.colorScheme.surfaceVariant)) }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(cleanHost(c.url) + if (feed != null) " · Read in app" else "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            if (c.title.isNotBlank()) Text(c.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (c.description.isNotBlank()) Text(c.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A quoted post inside another: author, a few lines, and its first photo. Tapping opens it. */
@Composable
private fun QuotedPost(q: Post) {
    val env = LocalPostEnv.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.fillMaxWidth().padding(top = 4.dp).clip(shape).border(0.5.dp, MaterialTheme.colorScheme.outline, shape)
            .clickable(onClickLabel = stringResource(Res.string.open_quoted_post)) { env.open(q) }.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PersonPicture(q.avatar, q.author, q.handle, Modifier.size(20.dp))
            RichName(q.author, q, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge)
            Text(q.handle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Text(timeLabel(q.createdAt, env.display.time), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        q.title?.let { Text(it, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        if (q.text.isNotBlank()) PostBody(q, maxLines = 6, style = MaterialTheme.typography.bodyMedium)
        q.media.firstOrNull()?.let { m ->
            MediaImage(q, m, Modifier.fillMaxWidth().aspectRatio((m.aspect ?: 1.6f).coerceIn(1f, 2f)).clip(RoundedCornerShape(8.dp)), opensViewer = false)
        }
    }
}

/** TalkBack actions on a whole post, so a post's buttons don't each need to be found by swiping. */
@Composable
private fun Modifier.postActions(p: Post): Modifier {
    val env = LocalPostEnv.current
    val actions = buildList {
        add(CustomAccessibilityAction(if (p.liked) "Undo ${p.network.appreciations.removeSuffix("s")}" else p.network.appreciations.removeSuffix("s").replaceFirstChar { it.uppercase() }) { env.like(p); true })
        add(CustomAccessibilityAction(stringResource(Res.string.reply)) { env.reply(p); true })
        if (p.network.client.capabilities(null).reposts) add(CustomAccessibilityAction(if (p.reposted) "Undo ${p.network.forwards.removeSuffix("s")}" else p.network.forwards.removeSuffix("s").replaceFirstChar { it.uppercase() }) { env.repost(p); true })
        env.vm?.takeIf { PostActions.canBookmark(p.network) }?.let { vm -> add(CustomAccessibilityAction(if (p.bookmarked) stringResource(Res.string.remove_bookmark) else stringResource(Res.string.bookmark)) { vm.toggleBookmark(p); true }) }
        add(CustomAccessibilityAction(stringResource(Res.string.open_profile)) { env.openProfile(p); true })
        if (p.network.client.federation != Federation.None) add(CustomAccessibilityAction(stringResource(Res.string.share)) { env.share(p); true })
    }
    return semantics { customActions = actions }
}

/** A poll: vote by tapping an option (or several, then Vote), results once you've voted or it closed. */
@Composable
private fun PollBlock(p: Post) {
    val poll = p.poll ?: return
    val env = LocalPostEnv.current
    var picked by remember(p.id) { mutableStateOf(setOf<Int>()) }
    val showResults = poll.voted.isNotEmpty() || poll.expired || env.vm == null
    val total = poll.options.sumOf { it.votes ?: 0 }.coerceAtLeast(1)
    Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        poll.options.forEachIndexed { i, o ->
            val share = (o.votes ?: 0).toFloat() / total
            Box(
                Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(10.dp))
                    .border(0.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                    .then(
                        if (showResults) Modifier.describedAs(stringResource(Res.string.percent, (o.title).toString(), ((share * 100).toInt()).toString()) + if (i in poll.voted) ", your vote" else "", merge = true)
                        else Modifier.toggleable(value = i in picked, role = if (poll.multiple) Role.Checkbox else Role.RadioButton) {
                            picked = if (poll.multiple) (if (i in picked) picked - i else picked + i) else setOf(i)
                            if (!poll.multiple) env.vm?.vote(p, picked)
                        },
                    ),
            ) {
                if (showResults) Box(Modifier.fillMaxHeight().fillMaxWidth(share).background(MaterialTheme.colorScheme.surfaceContainerHighest))
                Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!showResults && poll.multiple) Checkbox(i in picked, null, Modifier.size(20.dp).padding(end = 8.dp))
                    Text(o.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (i in poll.voted) FontWeight.SemiBold else null)
                    if (showResults) Text("${(share * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                listOfNotNull(poll.voters?.let { stringResource(Res.string.votes, (it).toString()) }, when {
                    poll.expired -> stringResource(Res.string.closed)
                    poll.expiresAt != null -> stringResource(Res.string.ends_in) + timeLabel(kotlin.time.Clock.System.now(), TimeStyle.Relative, poll.expiresAt!!)
                    else -> null
                }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
            )
            if (!showResults && poll.multiple && picked.isNotEmpty()) TextButton(onClick = { env.vm?.vote(p, picked) }) { Text(stringResource(Res.string.vote)) }
        }
    }
}

@Composable
private fun RepostLine(p: Post) {
    p.repostBy?.let {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.secondaryItemAlpha()) {
            Icon(Ix.Repeat.vec(), null, Modifier.size(14.dp))
            Text("$it ${p.network.forwardedVerb}", style = MaterialTheme.typography.labelMedium)
        }
    }
}

private val Network.forwardedVerb get() = when (this) {
    Network.Mastodon -> "boosted"
    Network.Misskey -> "renoted"
    else -> "reposted"
}

val Network.appreciatedIcon: ImageVector @Composable get() = when (this) {
    Network.Mastodon -> Ix.StarBold.vec()
    Network.Lemmy -> Ix.ArrowUpBold.vec()
    Network.Nostr -> Ix.FlashBold.vec()
    Network.Misskey -> Ix.EmojiBold.vec()
    else -> Ix.HeartBold.vec()
}

val Network.appreciateIcon: ImageVector @Composable get() = when (this) {
    Network.Mastodon -> Ix.Star.vec()
    Network.Lemmy -> Ix.ArrowUp.vec()
    Network.Nostr -> Ix.Flash.vec()
    Network.Misskey -> Ix.Emoji.vec()
    else -> Ix.Heart.vec()
}


/** Reply / forward / appreciate, each with that network's own icon and words for TalkBack. */
@Composable
internal fun Counts(p: Post) {
    if (!LocalPostEnv.current.display.counts) return
    val env = LocalPostEnv.current
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.offset(x = (-8).dp)) {
        if (p.network == Network.Lemmy) {
            // Lemmy: up and down votes, each with its count, and what share of the votes are up.
            Stat(Ix.ArrowUp.vec(), p.upvotes ?: p.appreciations, "upvotes", p.liked, stringResource(Res.string.upvote), upvoteColor) { env.like(p) }
            Stat(Ix.ArrowDown.vec(), p.downvotes, "downvotes", p.disliked, stringResource(Res.string.downvote), downvoteColor) { env.downvote(p) }
            val up = p.upvotes ?: 0
            val total = up + (p.downvotes ?: 0)
            if (total > 0) Text(
                "${(up * 100f / total).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterVertically).padding(end = 4.dp)
                    .describedAs(stringResource(Res.string.percent_upvoted, ((up * 100f / total).roundToInt()).toString())),
            )
        } else Stat(if (p.liked) p.network.appreciatedIcon else p.network.appreciateIcon, p.appreciations, p.network.appreciations, p.liked, stringResource(Res.string.like), likeColor) { env.like(p) }
        Stat(Ix.Message.vec(), p.replies, "replies", false, stringResource(Res.string.reply)) { env.reply(p) }
        // Lemmy and PeerTube posts can be boosted too, from a Mastodon/Misskey/Pixelfed account.
        val boostable = p.network.client.capabilities(null).reposts ||
            (p.network in Social.fediverse && env.vm?.accounts?.any { Social.canActOn(it, p) && it.network.client.reachRank != null } == true)
        val quotable = p.network.client.federation != Federation.None && env.vm != null
        if (boostable || quotable) Box {
            var menu by remember { mutableStateOf(false) }
            val verb = p.network.forwards.removeSuffix("s").replaceFirstChar { it.uppercase() }
            Stat(if (p.reposted) Ix.RepeatBold.vec() else Ix.Repeat.vec(), p.forwards, p.network.forwards, p.reposted, stringResource(Res.string.or_quote, (verb).toString())) { menu = true }
            DropdownMenu(menu, { menu = false }) {
                if (boostable) DropdownMenuItem(
                    text = { Text(if (p.reposted) stringResource(Res.string.undo_2, (verb.lowercase()).toString()) else verb) },
                    leadingIcon = { Icon(Ix.Repeat.vec(), null, Modifier.size(20.dp)) },
                    onClick = { menu = false; env.repost(p) },
                )
                if (quotable) DropdownMenuItem(
                    text = { Text(stringResource(Res.string.quote)) },
                    leadingIcon = { Icon(Ix.QuoteUp.vec(), null, Modifier.size(20.dp)) },
                    onClick = { menu = false; env.vm?.push(Route.Compose(null, quote = p)) },
                )
            }
        }
        // Private posts don't travel: no reposts (not boostable) and no sharing out.
        if (p.network.client.federation != Federation.None) Stat(Ix.Send.vec(), null, "", false, stringResource(Res.string.share)) { env.share(p) }
    }
}

/** One action: icon plus count, tinted when it's yours. The whole pill is the touch target. */
private val likeColor = Color(0xFFFF3040)
private val upvoteColor = Color(0xFFFF6A2C)
private val downvoteColor = Color(0xFF6C8CFF)

@Composable
private fun Stat(icon: ImageVector, n: Int?, noun: String, active: Boolean, action: String, activeColor: Color? = null, onClick: () -> Unit) {
    val tint = if (active) activeColor ?: MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClickLabel = action, onClick = onClick)
            .heightIn(min = 40.dp)
            .semantics(mergeDescendants = true) { contentDescription = listOfNotNull(n?.let { "$it $noun" }, if (active) "yours" else null).joinToString(", ").ifEmpty { action } }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = tint)
        if (n != null && n > 0) Text(compact(n), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Shows [content] directly, or behind a content-warning gate when the view collapses CWs. */
@Composable
private fun CwGate(p: Post, content: @Composable () -> Unit) {
    val env = LocalPostEnv.current
    val key = "cw:${p.id}"
    if (p.cw == null) return content()
    val open = env.cwMode == CwMode.Show || key in env.revealed
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(8.dp)) {
        Row(Modifier.padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.cw, (p.cw).toString()), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            if (!open) TextButton(onClick = { env.reveal(key) }) { Text(stringResource(Res.string.show)) }
        }
    }
    if (open) content()
}

/** Width ÷ height of pictures whose network didn't say, measured once they load (by URL). */
val measuredAspect = androidx.compose.runtime.mutableStateMapOf<String, Float>()

/** The shape to lay [m] out at: the network's, else measured once loaded, else 3:2 until then. Long images keep their height (down to 1:3). */
fun mediaAspect(m: Media) = (m.aspect ?: measuredAspect[m.url] ?: 1.5f).coerceIn(0.33f, 2f)

@Composable
fun MediaImage(p: Post, m: Media, modifier: Modifier, crop: Boolean = true, opensViewer: Boolean = true) {
    val env = LocalPostEnv.current
    val key = "media:${p.id}"
    val hidden = ((m.sensitive || p.nudity) && env.display.blurSensitive || p.covered) && key !in env.revealed
    val index = p.media.indexOf(m).coerceAtLeast(0)
    Box(
        modifier.clip(RoundedCornerShape(0.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (opensViewer && !hidden) Modifier.clickable(onClickLabel = if (m.video) stringResource(Res.string.play_video) else stringResource(Res.string.view_image)) { env.openMedia(p, index) } else Modifier),
    ) {
        AsyncImage(
            // A GIF's thumbnail is a still frame; the original animates.
            model = if (!m.video && m.url.substringBefore('?').endsWith(".gif", ignoreCase = true)) m.url else m.thumb ?: m.url,
            contentDescription = m.alt,
            contentScale = if (crop) ContentScale.Crop else ContentScale.Fit,
            onSuccess = { s ->
                if (m.aspect == null) s.painter.intrinsicSize.takeIf { it.width > 0 && it.height > 0 }?.let { measuredAspect[m.url] = it.width / it.height }
            },
            modifier = Modifier.fillMaxSize().then(if (hidden) Modifier.blur(32.dp) else Modifier),
        )
        if (hidden) {
            // The dark scrim keeps sensitive media covered on Android < 12, where blur() does nothing.
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable(onClickLabel = stringResource(Res.string.show_sensitive_media)) { env.reveal(key) },
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(Res.string.sensitive_tap_to_show), color = Color.White, style = MaterialTheme.typography.labelLarge) }
        } else if (m.video) {
            VideoMarks(m)
            // How far you've watched, as on YouTube.
            env.vm?.videoProgress?.get(m.url)?.let { (pos, dur) ->
                if (pos > 0 && dur > 0) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.35f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth((pos.toFloat() / dur).coerceIn(0f, 1f)).background(Color(0xFFFF3040)))
                }
            }
        }
        if (!hidden && !m.alt.isNullOrBlank()) AltBadge(m.alt!!, Modifier.align(Alignment.BottomStart))
    }
}

/** Marks media that has a description; tapping shows it. */
@Composable
private fun AltBadge(alt: String, modifier: Modifier) {
    var show by remember { mutableStateOf(false) }
    Text(
        "ALT",
        color = Color.White,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        modifier = modifier.padding(6.dp).clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.7f))
            .clickable(onClickLabel = stringResource(Res.string.read_image_description)) { show = true }.padding(horizontal = 6.dp, vertical = 2.dp),
    )
    if (show) AlertDialog(onDismissRequest = { show = false }, title = { Text(stringResource(Res.string.image_description)) }, text = { Text(alt) }, confirmButton = { TextButton(onClick = { show = false }) { Text(stringResource(Res.string.done)) } })
}

@Composable
private fun BoxScope.VideoMarks(m: Media) {
    Box(Modifier.align(Alignment.Center).size(44.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape), contentAlignment = Alignment.Center) {
        Icon(Ix.PlayBold.vec(), stringResource(Res.string.video), tint = Color.White)
    }
    m.durationSec?.let {
        Text(
            "${it / 60}:${(it % 60).toString().padStart(2, '0')}",
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp),
        )
    }
}

@Composable
private fun Thumb(p: Post, size: Int) {
    p.media.firstOrNull()?.let { MediaImage(p, it, Modifier.size(size.dp).clip(RoundedCornerShape(8.dp))) }
}

/** Media block for list layouts, following the view's Full / Thumbnails / Hidden setting. */
@Composable
private fun MediaBlock(p: Post) {
    if (p.media.isEmpty()) return
    when (LocalPostEnv.current.display.media) {
        MediaMode.Thumbnails -> Unit // drawn beside the text instead
        MediaMode.Hidden -> Text(
            if (p.media.first().video) stringResource(Res.string.video_hidden) else "${p.media.size} photo${if (p.media.size > 1) "s" else ""} hidden",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        MediaMode.Full -> {
            val shape = RoundedCornerShape(10.dp)
            if (p.media.size == 1) {
                val m = p.media.first()
                // Like Threads: tall media is never taller than the column is wide; it narrows instead, whole and left-aligned.
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val a = mediaAspect(m)
                    val h = minOf(maxWidth / a, maxWidth)
                    val mod = Modifier.width(h * a).height(h).clip(shape)
                    if (m.video) InlineVideo(p, m, mod) else MediaImage(p, m, mod)
                }
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(p.media) { m ->
                        MediaImage(p, m, Modifier.height(260.dp).aspectRatio((m.aspect ?: 0.8f).coerceIn(0.56f, 1.5f)).clip(shape))
                    }
                }
            }
        }
    }
}

private val Spacing.vertical get() = when (this) {
    Spacing.Compact -> 6.dp
    Spacing.Default -> 12.dp
    Spacing.Roomy -> 18.dp
}

// ---------------- layouts ----------------

@Composable
/**
 * [divider]: the hairline under it; off inside a comment chain, where the thread line joins the posts.
 * [lineUp] / [lineDown]: a thread line into / out of the avatar, joining it to the post above / below.
 */
fun TimelinePost(p: Post, divider: Boolean = true, lineUp: Boolean = false, lineDown: Boolean = false) {
    val env = LocalPostEnv.current
    // A reply in a feed comes with the post it answers: that first, joined by a thread line (an opened thread shows it anyway).
    if (p.parent != null && env.op == null) {
        // One column, so the pair stacks wherever it's placed (a list item, a box, a pane).
        Column {
            TimelinePost(p.parent!!, divider = false, lineDown = true)
            TimelinePost(p.copy(parent = null, replyingTo = null), divider, lineUp = true)
        }
        return
    }
    val line = MaterialTheme.colorScheme.outlineVariant
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(Res.string.open_post)) { env.open(p) }.postActions(p).originStripe(p)
                .drawBehind {
                    val x = 32.dp.toPx() // the avatar's centre: 14 dp padding + half of 36
                    val top = env.display.spacing.vertical.toPx()
                    if (lineUp) drawLine(line, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, top), 2.dp.toPx())
                    if (lineDown) drawLine(line, androidx.compose.ui.geometry.Offset(x, top + 36.dp.toPx()), androidx.compose.ui.geometry.Offset(x, size.height), 2.dp.toPx())
                }
                .padding(start = 14.dp, end = 14.dp, top = env.display.spacing.vertical, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Avatar(p, 36)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                RepostLine(p)
                Meta(p)
                CwGate(p) {
                    p.title?.let { Text(it, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge) }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        // Cut off in feeds; whole in an opened post (thread or video page, where the env has an OP).
                        if (p.text.isNotBlank()) PostBody(p, Modifier.weight(1f), maxLines = if (LocalPostEnv.current.op != null) Int.MAX_VALUE else 14)
                        if (env.display.media == MediaMode.Thumbnails) Thumb(p, 64)
                    }
                    MediaBlock(p)
                    PollBlock(p)
                    Attachments(p)
                    Reactions(p)
                }
                Counts(p)
            }
        }
        if (divider) HorizontalDivider(thickness = 0.5.dp)
    }
}

@Composable
fun QuoteCard(p: Post, modifier: Modifier = Modifier) {
    val tint = HomeSoftware.of(p).tint
    Box(
        modifier
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .drawBehind { drawRect(tint, topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - 6.dp.toPx())) }
            .padding(24.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val big = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
        if (p.title != null) Text(p.title!!, style = big, maxLines = 8, overflow = TextOverflow.Ellipsis) else PostBody(p, maxLines = 8, style = big)
    }
}

@Composable
fun GalleryPost(p: Post) {
    val env = LocalPostEnv.current
    // Tapping anywhere but the photo opens the post and its comments; the photo opens full screen.
    Column(Modifier.clickable(onClickLabel = stringResource(Res.string.open_post)) { env.open(p) }.postActions(p).originStripe(p).padding(bottom = env.display.spacing.vertical)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Avatar(p, 30)
            Box(Modifier.weight(1f)) { Meta(p, showHandle = false) }
        }
        CwGate(p) {
            if (p.media.isEmpty()) {
                QuoteCard(p, Modifier.fillMaxWidth().aspectRatio(1f).clickable { env.open(p) })
            } else {
                val pager = rememberPagerState { p.media.size }
                HorizontalPager(pager, Modifier.fillMaxWidth().aspectRatio(1f).clickable { env.open(p) }) { i ->
                    MediaImage(p, p.media[i], Modifier.fillMaxSize())
                }
                if (p.media.size > 1) {
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
                        repeat(p.media.size) { i ->
                            Box(Modifier.size(6.dp).background(if (i == pager.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape))
                        }
                    }
                }
            }
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Counts(p)
            if (p.media.isNotEmpty()) {
                p.title?.let { Text(it, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                PostBody(p, maxLines = 3, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
fun GridTile(p: Post) {
    val env = LocalPostEnv.current
    Box(Modifier.aspectRatio(1f).clickable(onClickLabel = stringResource(Res.string.open_post)) { env.open(p) }.postActions(p)) {
        val first = p.media.firstOrNull()
        if (first == null) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant).padding(8.dp)) {
                Text(p.title ?: p.text, style = MaterialTheme.typography.bodySmall, maxLines = 6, overflow = TextOverflow.Ellipsis)
            }
        } else {
            MediaImage(p, first, Modifier.fillMaxSize(), opensViewer = false)
            if (p.media.size > 1) Icon(Ix.Gallery.vec(), stringResource(Res.string.photos, (p.media.size).toString()), Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp), tint = Color.White)
        }
        if (env.display.marker != Marker.None) NetworkBadge(HomeSoftware.of(p), Modifier.align(Alignment.BottomEnd).padding(4.dp))
    }
}

@Composable
fun CardPost(p: Post) {
    val env = LocalPostEnv.current
    Card(
        onClick = { env.open(p) },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = env.display.spacing.vertical / 2).postActions(p),
    ) {
        Row(Modifier.originStripe(p).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (env.display.counts) {
                // The score column is the upvote button, as on Lemmy.
                val tint = if (p.liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                Column(
                    Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = if (p.liked) stringResource(Res.string.remove_upvote) else stringResource(Res.string.upvote)) { env.like(p) }.padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(if (p.liked) Ix.ArrowUpBold.vec() else Ix.ArrowUp.vec(), "points", tint = tint, modifier = Modifier.size(18.dp))
                    Text(p.appreciations?.let(::compact) ?: "–", style = MaterialTheme.typography.labelMedium, color = tint)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    listOfNotNull(p.community ?: p.sourceName, p.author, timeLabel(p.createdAt, env.display.time)).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                CwGate(p) {
                    if (p.title != null) {
                        Text(p.title!!, fontWeight = FontWeight.Bold, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        PostBody(p, maxLines = 3, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    } else {
                        PostBody(p, maxLines = 6)
                    }
                    PollBlock(p)
                    Attachments(p)
                }
                Stat(Ix.Message.vec(), p.replies.takeIf { env.display.counts }, "comments", false, stringResource(Res.string.reply)) { env.reply(p) }
            }
            if (env.display.media != MediaMode.Hidden) Thumb(p, 72)
        }
    }
}

@Composable
fun CompactPost(p: Post) {
    val env = LocalPostEnv.current
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(Res.string.open_post)) { env.open(p) }.postActions(p).originStripe(p).padding(horizontal = 12.dp, vertical = env.display.spacing.vertical * 0.7f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Avatar(p, 26)
            Column(Modifier.weight(1f)) {
                Meta(p, showHandle = false)
                val collapsed = p.cw != null && env.cwMode != CwMode.Show && "cw:${p.id}" !in env.revealed
                when {
                    collapsed -> Text(stringResource(Res.string.cw, (p.cw).toString()), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    p.title != null -> Text(p.title!!, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    else -> PostBody(p, maxLines = 2, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (env.display.media != MediaMode.Hidden) Thumb(p, 44)
        }
        HorizontalDivider(thickness = 0.5.dp)
    }
}

@Composable
fun VideoPost(p: Post, modifier: Modifier) {
    val env = LocalPostEnv.current
    Box(modifier.background(Color.Black).clickable(onClickLabel = stringResource(Res.string.open_2)) { env.open(p) }.postActions(p)) {
        val first = p.media.firstOrNull()
        if (first != null) {
            MediaImage(p, first, Modifier.fillMaxSize(), crop = first.aspect?.let { it < 1f } ?: true)
        } else {
            QuoteCard(p, Modifier.fillMaxSize())
        }
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().clickable(onClickLabel = stringResource(Res.string.open_post)) { env.open(p) }
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Avatar(p, 28)
                RichName(p.author, p, color = Color.White, fontWeight = FontWeight.Bold)
            }
            if (p.title != null) Text(p.title!!, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis) else PostBody(p, maxLines = 3, color = Color.White)
            if (env.display.counts) {
                Text(
                    listOfNotNull(count(p.appreciations, p.network.appreciations), count(p.replies, "comments")).joinToString(" · "),
                    color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

/** Renders one post in a list for the given layout. Grid is laid out by the list itself, not per post. */
@Composable
fun ListPost(p: Post, layout: Layout) = when (layout) {
    Layout.Timeline, Layout.Adaptive, Layout.Grid -> TimelinePost(p)
    Layout.Gallery -> GalleryPost(p)
    Layout.Cards -> CardPost(p)
    Layout.Compact -> CompactPost(p)
    Layout.Video, Layout.Shorts -> VideoCard(p)
}

@Composable
fun HiddenNote(count: Int) {
    if (count == 0) return
    Text(
        "$count text post${if (count > 1) "s" else ""} hidden in this layout",
        Modifier.fillMaxWidth().padding(24.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
}

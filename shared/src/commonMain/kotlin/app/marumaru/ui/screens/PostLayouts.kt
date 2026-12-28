package app.marumaru.ui.screens

import app.marumaru.i18n.uiText
import app.marumaru.model.Recommendation
import app.marumaru.ui.text.isolateHandle
import androidx.compose.ui.unit.LayoutDirection
import app.marumaru.platform.localizedInteger
import app.marumaru.config.Has
import app.marumaru.model.Person
import app.marumaru.ui.components.Portrait
import app.marumaru.ui.theme.mainText
import app.marumaru.ui.theme.postActionTint
import app.marumaru.ui.theme.reactionFill
import app.marumaru.config.Brand
import app.marumaru.ui.components.CheckMark
import app.marumaru.ui.platform.YoutubePlayer
import app.marumaru.ui.platform.durationLabel
import app.marumaru.ui.platform.iosNavigation
import app.marumaru.ui.platform.dayLabel
import app.marumaru.ui.platform.clockLabel
import app.marumaru.features.HomeSoftware
import app.marumaru.features.Lang
import app.marumaru.features.Links
import app.marumaru.features.Message
import app.marumaru.features.PostActions
import app.marumaru.features.Social
import app.marumaru.features.target
import app.marumaru.model.AvatarShape
import app.marumaru.model.CwMode
import app.marumaru.model.DisplaySpec
import app.marumaru.model.Layout
import app.marumaru.model.LinkCard
import app.marumaru.model.Marker
import app.marumaru.model.Media
import app.marumaru.model.MediaMode
import app.marumaru.model.Network
import app.marumaru.model.Post
import app.marumaru.model.passesContent
import app.marumaru.model.Spacing
import app.marumaru.model.TimeStyle
import app.marumaru.model.cleanHost
import app.marumaru.model.fromThreads
import app.marumaru.networks.private.networkName
import app.marumaru.model.personKey
import app.marumaru.networks.private.sourceName
import app.marumaru.net.Pixelfed
import app.marumaru.net.Web
import app.marumaru.net.delete
import app.marumaru.net.get
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.net.time
import app.marumaru.networks.hubzilla.Hubzilla
import app.marumaru.networks.loops.Loops
import app.marumaru.networks.private.PrivateNet
import app.marumaru.text.compact
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.state.Route
import app.marumaru.ui.text.PostBody
import app.marumaru.ui.text.RichName
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.NetIcons
import app.marumaru.ui.theme.tint
import app.marumaru.ui.theme.readableOn
import androidx.compose.ui.graphics.compositeOver
import app.marumaru.ui.components.padding
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import app.marumaru.ui.components.MenuAction
import app.marumaru.ui.components.menuTrigger
import app.marumaru.ui.components.Menu
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import app.marumaru.ui.components.secondaryItemAlpha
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
import app.marumaru.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.text.withStyle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.zIndex
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.marumaru.model.imageModel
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
            ago.inWholeMinutes < 1 -> uiText.now
            ago.inWholeHours < 1 -> uiText.minutesShort(localizedInteger(ago.inWholeMinutes.toInt()))
            ago.inWholeDays < 1 -> uiText.hoursShort(localizedInteger(ago.inWholeHours.toInt()))
            else -> uiText.daysShort(localizedInteger(ago.inWholeDays.toInt()))
        }
        TimeStyle.Absolute -> if (ago.inWholeDays < 1) clockLabel(t) else dayLabel(t)
    }
}

private fun Network.forwardCount(n: Int) = when (this) {
    Network.Mastodon -> uiText.countBoosts(n)
    Network.Misskey -> uiText.countRenotes(n)
    Network.Bluesky, Network.Nostr -> uiText.countReposts(n)
    Network.Lemmy -> uiText.countCrossposts(n)
    else -> uiText.countShares(n)
}

private fun Network.reactionCount(n: Int, number: String = localizedInteger(n)) = when (this) {
    Network.Mastodon -> uiText.countFavourites(n, number)
    Network.Misskey -> uiText.countReactions(n, number)
    Network.Lemmy -> uiText.countPoints(n, number)
    Network.Nostr -> uiText.countZaps(n, number)
    else -> uiText.countLikes(n, number)
}

@Composable
private fun Modifier.originStripe(p: Post): Modifier {
    if (LocalPostEnv.current.display.marker != Marker.Stripe) return this
    val c = HomeSoftware.of(p).tint
    return drawBehind {
        val width = 3.dp.toPx()
        val x = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
        drawRect(c, topLeft = androidx.compose.ui.geometry.Offset(x, 0f), size = Size(width, size.height))
    }
}

@Composable
fun Avatar(p: Post, size: Int = 40) {
    val env = LocalPostEnv.current
    val shape = if (env.display.avatar == AvatarShape.Circle) CircleShape else RoundedCornerShape(28)
    Box(Modifier.size(size.dp).clickable(onClickLabel = uiText.openProfile) { env.openProfile(p) }) {
        Portrait(p, Modifier.fillMaxSize().clip(shape), "${p.author}, ${p.sourceName}")
        if (env.display.marker == Marker.Badge) {
            if (p.fromThreads) ThreadsBadge(Modifier.align(Alignment.BottomEnd)) else NetworkBadge(HomeSoftware.of(p), Modifier.align(Alignment.BottomEnd))
        }
    }
}

/** A round profile picture ([Portrait]). */
@Composable
fun PersonPicture(p: Person, modifier: Modifier) = Portrait(p, modifier.clip(CircleShape))

@Composable
fun NetworkBadge(n: Network, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(16.dp)
            .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape)
            .background(n.tint, CircleShape)
            .semantics { contentDescription = n.label },
        contentAlignment = Alignment.Center,
    ) { NetworkLogo(n, Modifier.size(10.dp), Color.White) }
}

/** Posts from Threads accounts, which reach the fediverse through ActivityPub. */
@Composable
fun ThreadsBadge(modifier: Modifier = Modifier) {
    Box(
        modifier.size(16.dp).border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape).background(Color.Black, CircleShape)
            .semantics { contentDescription = "Threads" },
        contentAlignment = Alignment.Center,
    ) { Icon(NetIcons.Threads, null, Modifier.size(10.dp), Color.White) }
}

/** The network's logo (Simple Icons, CC0). Nostr has no logo in any open icon set, so it gets the zap bolt. */
@Composable
fun NetworkLogo(n: Network, modifier: Modifier = Modifier, tint: Color = n.tint) {
    val res = when (n) {
        Network.Bluesky -> NetIcons.Bluesky
        Network.Mastodon -> NetIcons.Mastodon
        Network.Misskey -> NetIcons.Misskey
        Network.Pixelfed -> NetIcons.Pixelfed
        Network.Lemmy -> NetIcons.Lemmy
        Network.PeerTube -> NetIcons.PeerTube
        Network.Loops -> NetIcons.Loops
        Network.Private -> Ix.Lock
        Network.Nostr -> null
        Network.Friendica -> NetIcons.Friendica
        Network.Hubzilla -> NetIcons.Hubzilla
    }
    if (res == null) Icon(Ix.FlashBold, n.label, modifier, tint) else Icon(res, n.label, modifier, tint)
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
                    val colors = MaterialTheme.colorScheme
                    val badge = colors.tertiary.copy(alpha = .14f).compositeOver(colors.surface)
                    Text(
                        uiText.author,
                        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = colors.tertiary.readableOn(badge, colors.onSurface),
                        modifier = Modifier.background(badge, RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 1.dp)
                            .semantics { contentDescription = uiText.authorOfThePost },
                    )
                }
                p.community?.let { c ->
                    Icon(Ix.ArrowRight, null, Modifier.size(12.dp), tint = muted)
                    // The full name: community@server, the server part muted. Tapping opens the community.
                    val full = c.removePrefix("c/")
                    Text(
                        androidx.compose.ui.text.buildAnnotatedString {
                            append(full.substringBefore('@'))
                            if ('@' in full) withStyle(androidx.compose.ui.text.SpanStyle(color = muted, fontWeight = FontWeight.Normal)) { append("@" + full.substringAfter('@')) }
                        },
                        style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).clickable(onClickLabel = uiText.openAddress(full)) { env.vm?.openGroupOf(p) },
                    )
                }
                if (env.display.marker == Marker.Name) Text(HomeSoftware.of(p).let { networkName(it, if (it == p.network) p.host else p.authorDomain) }, color = HomeSoftware.of(p).tint.readableOn(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.onSurface), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                Text(timeLabel(p.createdAt, env.display.time), color = muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            }
            // The account's handle sits right under the name, e.g. @someone@mastodon.social.
            if (showHandle) Text(isolateHandle(p.handle), color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            // Replies say who they answer, so they don't read as new posts.
            if (p.replyingTo != null && p.replyingTo != p.handle) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Ix.Message, null, Modifier.size(12.dp), tint = muted)
                Text(uiText.replyingTo(isolateHandle(p.replyingTo.orEmpty())), color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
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
    Box(
        modifier.size(40.dp).clip(CircleShape).menuTrigger(uiText.moreOptionsForThisPost) { open = true },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Ix.More, uiText.moreOptions, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Menu(expanded = open, onDismissRequest = { open = false }) {
            fun item(label: String, icon: ImageVector, danger: Boolean = false, action: () -> Unit) = @Composable {
                MenuAction(label, icon, danger) { open = false; action() }
            }
            val own = vm?.owner(p)
            val actors = vm?.let { Social.actors(p, it.accounts) }.orEmpty()
            val signedIn = actors.isNotEmpty()
            if (env.forYou && p.recommendation != null && vm != null) {
                item(uiText.whyThisPost, Ix.Info) { dialog = "reason" }()
            }
            if (vm != null) {
                when {
                    vm.translations.containsKey(p.id) -> item(uiText.showOriginal, Ix.Translate) { vm.showOriginal(p) }()
                    // Offered whenever the language isn't yours; unknown languages are detected when you tap it.
                    vm.langOf(p).let { it == null || Lang.canTranslate(it) } && Lang.hasWords(p) ->
                        item(vm.langOf(p)?.let { uiText.translateFromLanguage(Lang.name(it)) } ?: uiText.translate, Ix.Translate) { vm.translate(p) }()
                }
                // Offered wherever the network has them: without an account that can, tapping says which one to add.
                if (p.network != Network.Private) item(if (p.bookmarked) uiText.removeBookmark else uiText.bookmark, Ix.Bookmark) {
                    if (actors.any { it.network in PostActions.canBookmark }) vm.toggleBookmark(p) else vm.needAccount = uiText.bookmarkWithANetworkAccount(p.sourceName)
                }()
                if (p.network != Network.Private) item(uiText.quote, Ix.QuoteUp) {
                    if (vm.accounts.any { Social.canQuote(it, p) }) vm.push(Route.Compose(null, quote = p)) else vm.needAccount = uiText.quoteWithANetworkAccount(p.sourceName)
                }()
            }
            if (p.network != Network.Private) item(uiText.share, Ix.Send) { env.share(p) }()
            p.url?.let { url -> item(uiText.copyLink, Ix.Link) { clipboard.setText(androidx.compose.ui.text.AnnotatedString(url)) }() }
            p.url?.let { item(uiText.openOnNetwork(p.sourceName), Ix.Open) { env.openUrl(it) }() }
            item(uiText.viewProfile, Ix.User) { env.openProfile(p) }()
            if (vm != null) {
                if (own != null) {
                    HorizontalDivider(thickness = 0.5.dp)
                    if (p.network in setOf(Network.Mastodon, Network.Misskey, Network.Lemmy) || (p.network == Network.Private && PrivateNet.manifest(p.host)?.has("edit") == true)) item(uiText.edit, Ix.Edit) { vm.push(Route.Compose(null, editing = p)) }()
                    item(uiText.delete, Ix.Trash, danger = true) { dialog = "delete" }()
                } else {
                    HorizontalDivider(thickness = 0.5.dp)
                    val trusted = personKey(p.network, p.handle) in vm.filter.trustedPeople
                    item(if (trusted) uiText.stopTrustingHandle(p.handle) else uiText.trustHandle(p.handle), Ix.Shield) { vm.setTrusted(p, !trusted) }()
                    // These two steer For you.
                    if (Has.forYou) item(uiText.notInterested, Ix.EyeSlash) { vm.showLess(p) }()
                    if (Has.forYou) item(uiText.dontRecommendHandle(p.handle), Ix.Minus) { vm.dontRecommend(p) }()
                    item(uiText.muteHandle(p.handle), Ix.VolumeSlash) { dialog = "mute" }()
                    item(uiText.blockHandle(p.handle), Ix.Forbidden, danger = true) { dialog = "block" }()
                    p.authorDomain.takeIf { '.' in it && p.network in app.marumaru.model.fediverseNetworks }?.let { d ->
                        item(uiText.blockDomain(d), Ix.Global, danger = true) { dialog = "server:$d" }()
                    }
                    vm.moderating(p)?.let { m ->
                        HorizontalDivider(thickness = 0.5.dp)
                        val name = m.name.substringBefore('@')
                        if (!p.id.startsWith("lemmy-c:")) {
                            item(if (p.featured) uiText.unpinInName(name) else uiText.pinInName(name), Ix.Star) { vm.modFeature(p, !p.featured) }()
                            item(if (p.locked) uiText.unlockComments else uiText.lockComments, Ix.Lock) { vm.modLock(p, !p.locked) }()
                        }
                        item(uiText.removeFromName(name), Ix.Trash, danger = true) { dialog = "modremove" }()
                        item(uiText.banHandleFromName(p.handle, name), Ix.Forbidden, danger = true) { dialog = "modban" }()
                    }
                    if (vm.groupOwner(p) != null) item(uiText.removeFromGroup, Ix.Trash, danger = true) { vm.unshare(p) }()
                    if (p.network == Network.Lemmy && p.community != null) item(uiText.blockHandle(p.community!!.removePrefix("c/").substringBefore('@')), Ix.Forbidden, danger = true) { vm.blockCommunity(p) }()
                    item(uiText.report, Ix.Flag, danger = true) { dialog = "report" }()
                }
            }
        }
    }
    val d = dialog
    if (vm != null && d != null) {
        when {
            d == "reason" && env.forYou && p.recommendation != null -> {
                val reason = p.recommendation ?: return
                AlertDialog(
                    onDismissRequest = { dialog = null },
                    title = { Text(uiText.whyThisPost) },
                    text = { Text(when (reason) {
                        Recommendation.Topic -> uiText.recommendationTopic
                        Recommendation.Timeline -> uiText.recommendationTimeline
                        Recommendation.Discovery -> uiText.recommendationDiscovery
                    }) },
                    confirmButton = {
                        TextButton(onClick = {
                            dialog = null
                            vm.push(Route.ForYouPart(if (reason == Recommendation.Discovery) "sources" else "show"))
                        }) { Text(uiText.adjustRanking) }
                    },
                    dismissButton = { TextButton(onClick = { dialog = null }) { Text(uiText.close) } },
                )
            }
            d == "report" -> ReportDialog(vm, p.target()) { dialog = null }
            d == "modremove" -> ConfirmDialog(uiText.removeThisFromTheCommunity, uiText.membersWontSeeItAnyMore, uiText.remove, { dialog = null }) { vm.modRemove(p, true) }
            d == "modban" -> ConfirmDialog(uiText.banHandle(p.handle), uiText.communityBanWarning, uiText.ban, { dialog = null }) { vm.modBan(p, removeData = true) }
            d == "delete" -> ConfirmDialog(uiText.deleteThisPost, uiText.deletePostWarning(p.sourceName), uiText.delete, { dialog = null }) { vm.deletePost(p) }
            d == "mute" || d == "block" -> PersonActionDialog(vm, p.target(), d == "mute") { dialog = null }
            d.startsWith("server:") -> d.removePrefix("server:").let { domain ->
                ConfirmDialog(
                    uiText.confirmBlockDomain(domain),
                    uiText.blockDomainWarning(domain),
                    uiText.blockServer, { dialog = null },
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
    Column(Modifier.fillMaxWidth().clickable(onClickLabel = uiText.openPost) { env.open(p) }.postActions(p).padding(bottom = env.display.spacing.vertical + 4.dp)) {
        val first = p.media.firstOrNull()
        // Each video in its own shape (known before it loads, so nothing jumps): an upright one stays upright, centred
        // on black and no taller than [TALL_VIDEO], instead of being cropped to a wide frame.
        val aspect = first?.validAspect?.coerceIn(9f / 16f, 21f / 9f) ?: (16f / 9f)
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
                        p.views?.let { uiText.countViews(it, compact(it)) } ?: p.appreciations?.takeIf { env.display.counts }?.let { p.network.reactionCount(it, compact(it)) },
                        timeLabel(p.createdAt, env.display.time).let { if (env.display.time == TimeStyle.Relative && it != uiText.now) uiText.timeAgo(it) else it },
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
    val feedback = androidx.compose.ui.platform.LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val shown = p.reactions.take(10)
    androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Counts reorder these chips after a tap. Keep focus on the same Misskey reaction key.
        for (r in shown) key(r.emoji) {
            val code = r.emoji.removeSurrounding(":")
            val name = code.substringBefore('@')
            val ambiguous = code != name && shown.any {
                it.emoji != r.emoji && it.emoji.removeSurrounding(":").substringBefore('@') == name
            }
            val label = if (ambiguous) isolateHandle(if (code.endsWith("@.")) "$name@${p.host}" else code) else name
            val ink = if (r.mine) colors.surface else colors.onSurface
            Row(
                Modifier.clip(CircleShape)
                    .background(colors.reactionFill(r.mine))
                    .border(1.dp, if (r.mine) colors.onSurface else colors.onSurfaceVariant, CircleShape)
                    .clickable(role = Role.Button, onClickLabel = if (r.mine) uiText.removeYourLabelReaction(label) else uiText.reactWithLabel(label)) {
                        fun mine() = vm.shown(p).reactions.any { it.emoji == r.emoji && it.mine }
                        val before = mine()
                        vm.react(p, r.emoji)
                        feedback.reactionChanged(before, mine())
                    }
                    .semantics(mergeDescendants = true) {
                        selected = r.mine
                        contentDescription = if (r.mine) uiText.myReaction(label, localizedInteger(r.count)) else uiText.reactionTotal(label, localizedInteger(r.count))
                    }
                    .heightIn(min = 32.dp)
                    // Exchange 10 dp of padding per side for the check and its gap without moving adjacent chips.
                    .padding(horizontal = if (r.mine) 8.dp else 18.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (r.url != null) AsyncImage(r.url, null, Modifier.size(18.dp)) else Text(r.emoji, Modifier.clearAndSetSemantics {}, color = ink, style = MaterialTheme.typography.bodyMedium)
                Text(compact(r.count), Modifier.clearAndSetSemantics {}, color = ink, style = MaterialTheme.typography.labelMedium)
                if (r.mine) Icon(Ix.Tick, null, Modifier.size(16.dp), tint = ink)
            }
        }
        if (p.reactions.size > shown.size) Text("+${p.reactions.size - shown.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 3.dp))
    }
}

/** What a post carries besides its own text and media: a quoted post, a linked post shown like one, or a link card. */
@Composable
private fun Attachments(p: Post) {
    // Keep links in the text tappable. Embeds, thumbnails and cards all contact outside servers.
    if (!p.allowsAutomaticPreviews) return
    val env = LocalPostEnv.current
    p.quoted?.let { return QuotedPost(it) }
    val link = remember(p.id) { Links.firstPostLink(p) }
    val vm = env.vm
    if (vm?.savingData == true) {
        // Keep explicit video taps and the server's text. Skip speculative page and card image requests.
        val id = remember(p.id) { Web.firstYoutube(p) }
        if (id != null) YoutubeCard(id) else p.card?.let { LinkCardView(it.copy(image = null)) }
        return
    }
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
    if (vm != null && !vm.savingData) LaunchedEffect(id) { vm.youtubeInfo(id) }
    val info = vm?.youtube?.get(id)
    val shape = RoundedCornerShape(12.dp)
    // Plays right here in the post: the still turns into YouTube's player.
    var playing by remember(id) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(top = 4.dp).clip(shape).border(0.5.dp, MaterialTheme.colorScheme.outline, shape)
            .clickable(enabled = !playing, onClickLabel = uiText.playVideo) { playing = true },
    ) {
        if (playing) YoutubePlayer(id, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        else Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
            if (vm?.savingData != true) AsyncImage("https://i.ytimg.com/vi/$id/hqdefault.jpg", null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.align(Alignment.Center).size(56.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Ix.PlayBold, uiText.play, tint = Color.White)
            }
        }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("YouTube" + (info?.channel?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            .clickable(onClickLabel = if (feed != null) uiText.readInApp else uiText.openLink) { if (vm != null) vm.openCard(c.url, env.openUrl) else env.openUrl(c.url) },
    ) {
        // A picture that doesn't load leaves no empty box: the card keeps just its words.
        var failed by remember(c.image) { mutableStateOf(false) }
        c.image?.takeIf { !failed }?.let { AsyncImage(it, null, contentScale = ContentScale.Crop, onError = { failed = true }, modifier = Modifier.fillMaxWidth().aspectRatio(1.91f).background(MaterialTheme.colorScheme.surfaceVariant)) }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(cleanHost(c.url) + if (feed != null) " · " + uiText.readInApp else "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            if (c.title.isNotBlank()) Text(c.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (c.description.isNotBlank()) Text(c.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Quotes, linked posts and reply parents can arrive without ever passing through feed tagging.
 * Start covered in the same frame as an edit or account change. The outer text needn't wait. */
@Composable
private fun embeddedPost(post: Post): Post? {
    val env = LocalPostEnv.current
    val vm = env.vm ?: return post
    val filter = vm.filter
    if (!post.passesContent(filter)) return null
    if (post.media.isEmpty() || !vm.understandImages || filter.skipsClassification(post)) return post
    val state = remember(vm, post, filter, vm.understandPosts, vm.savingData) {
        mutableStateOf(vm.preparePictures(post))
    }
    val current = state.value
    if (current.picturesPending && env.display.media != MediaMode.Hidden && env.contentOpen(post)) {
        LaunchedEffect(state) { state.value = vm.checkOne(current) }
    }
    return current.takeIf { it.passesContent(filter) }
}

/** A quoted post inside another: author, a few lines, and its first photo. Tapping opens it. */
@Composable
private fun QuotedPost(post: Post) {
    val q = embeddedPost(post) ?: return
    CwGate(q) { QuotedCard(q) }
}

@Composable
private fun QuotedCard(q: Post) {
    val env = LocalPostEnv.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.fillMaxWidth().padding(top = 4.dp).clip(shape).border(0.5.dp, MaterialTheme.colorScheme.outline, shape)
            .clickable(onClickLabel = uiText.openQuotedPost) { env.open(q) }.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Portrait(q, Modifier.size(20.dp).clip(CircleShape))
            RichName(q.author, q, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge)
            Text(q.handle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Text(timeLabel(q.createdAt, env.display.time), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        q.title?.let { Text(it, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        if (q.text.isNotBlank()) PostBody(q, maxLines = 6, style = MaterialTheme.typography.bodyMedium)
        if (env.display.media == MediaMode.Hidden) return@Column
        q.media.firstOrNull()?.let { m ->
            MediaImage(q, m, Modifier.fillMaxWidth().aspectRatio((m.validAspect ?: 1.6f).coerceIn(1f, 2f)).clip(RoundedCornerShape(8.dp)), opensViewer = false)
        }
    }
}

private fun canForward(p: Post, vm: FeedViewModel?) =
    p.network in setOf(Network.Mastodon, Network.Pixelfed, Network.Friendica, Network.Bluesky, Network.Misskey) ||
            (p.network in Social.fediverse && vm?.accounts?.any { Social.canActOn(it, p) && it.network in setOf(Network.Mastodon, Network.Friendica, Network.Misskey, Network.Pixelfed) } == true)

/** TalkBack actions on a whole post, so a post's buttons don't each need to be found by swiping. */
@Composable
private fun Modifier.postActions(p: Post): Modifier {
    val env = LocalPostEnv.current
    val actions = buildList {
        if (Social.canRate(p)) add(CustomAccessibilityAction(p.network.reactionAction(p.liked)) { env.like(p); true })
        if (p.network == Network.Lemmy) add(CustomAccessibilityAction(if (p.disliked) uiText.removeDownvote else uiText.downvote) { env.downvote(p); true })
        add(CustomAccessibilityAction(uiText.reply) { env.reply(p); true })
        if (canForward(p, env.vm)) add(CustomAccessibilityAction(p.network.forwardAction(p.reposted)) { env.repost(p); true })
        env.vm?.takeIf { p.network in PostActions.canBookmark }?.let { vm -> add(CustomAccessibilityAction(if (p.bookmarked) uiText.removeBookmark else uiText.bookmark) { vm.toggleBookmark(p); true }) }
        add(CustomAccessibilityAction(uiText.openProfile) { env.openProfile(p); true })
        if (p.network != Network.Private) add(CustomAccessibilityAction(uiText.share) { env.share(p); true })
    }
    return semantics(mergeDescendants = true) { isTraversalGroup = true; customActions = actions }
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
                        if (showResults) Modifier.semantics(mergeDescendants = true) { contentDescription = if (i in poll.voted) uiText.myPollChoice(o.title, (share * 100).toInt()) else uiText.pollOptionResult(o.title, (share * 100).toInt()) }
                        else Modifier.toggleable(value = i in picked, role = if (poll.multiple) Role.Checkbox else Role.RadioButton) {
                            picked = if (poll.multiple) (if (i in picked) picked - i else picked + i) else setOf(i)
                            if (!poll.multiple) env.vm?.vote(p, picked)
                        },
                    ),
            ) {
                if (showResults) Box(Modifier.fillMaxHeight().fillMaxWidth(share).background(MaterialTheme.colorScheme.surfaceContainerHighest))
                Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!showResults && poll.multiple) CheckMark(i in picked, Modifier.padding(end = 8.dp).size(20.dp))
                    Text(o.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (i in poll.voted) FontWeight.SemiBold else null)
                    if (showResults) Text("${(share * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                listOfNotNull(poll.voters?.let { uiText.countVotes(it) }, when {
                    poll.expired -> uiText.closed
                    poll.expiresAt != null -> uiText.endsIn(timeLabel(kotlin.time.Clock.System.now(), TimeStyle.Relative, poll.expiresAt!!))
                    else -> null
                }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
            )
            if (!showResults && poll.multiple && picked.isNotEmpty()) TextButton(onClick = { env.vm?.vote(p, picked) }) { Text(uiText.vote) }
        }
    }
}

@Composable
private fun RepostLine(p: Post) {
    p.repostBy?.let {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.secondaryItemAlpha()) {
            Icon(Ix.Repeat, null, Modifier.size(14.dp))
            Text(p.network.forwardedBy(it), style = MaterialTheme.typography.labelMedium)
        }
    }
}

private fun Network.forwardedBy(author: String) = when (this) {
    Network.Mastodon -> uiText.boosted(author)
    Network.Misskey -> uiText.renoted(author)
    else -> uiText.reposted(author)
}

internal fun Network.forwardAction(undo: Boolean) = when (this) {
    Network.Mastodon -> if (undo) uiText.undoBoost else uiText.boost
    Network.Misskey -> if (undo) uiText.undoRenote else uiText.renote
    Network.Lemmy -> if (undo) uiText.undoCrosspost else uiText.crosspost
    Network.Bluesky, Network.Nostr -> if (undo) uiText.undoRepost else uiText.repost
    else -> if (undo) uiText.undoShare else uiText.share
}

internal fun Network.reactionAction(undo: Boolean) = when (this) {
    Network.Mastodon -> if (undo) uiText.undoFavourite else uiText.favourite
    Network.Misskey -> if (undo) uiText.undoReaction else uiText.react
    Network.Lemmy -> if (undo) uiText.removeUpvote else uiText.upvote
    Network.Nostr -> if (undo) uiText.undoZap else uiText.zap
    else -> if (undo) uiText.unlike else uiText.like
}

val Network.appreciatedIcon: ImageVector @Composable get() = when (this) {
    Network.Mastodon -> Ix.StarBold
    Network.Lemmy -> Ix.ArrowUpBold
    Network.Nostr -> Ix.FlashBold
    Network.Misskey -> Ix.EmojiBold
    else -> Ix.HeartBold
}

val Network.appreciateIcon: ImageVector @Composable get() = when (this) {
    Network.Mastodon -> Ix.Star
    Network.Lemmy -> Ix.ArrowUp
    Network.Nostr -> Ix.Flash
    Network.Misskey -> Ix.Emoji
    else -> Ix.Heart
}

/** Reply / forward / appreciate, each with that network's own icon and words for TalkBack. */
@Composable
fun Counts(p: Post) {
    if (!LocalPostEnv.current.display.counts) return
    val env = LocalPostEnv.current
    // Wrap only when large type or long counts would otherwise push an action off screen.
    FlowRow(Modifier.offset(x = (-6).dp), horizontalArrangement = Arrangement.spacedBy(if (p.network == Network.Lemmy) 0.dp else 4.dp)) {
        if (p.network == Network.Lemmy) {
            Stat(if (p.liked) Ix.ArrowUpBold else Ix.ArrowUp, p.upvotes ?: p.appreciations, { uiText.countUpvotes(it) }, p.liked, if (p.liked) uiText.removeUpvote else uiText.upvote, upvoteColor) { env.like(p) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Stat(if (p.disliked) Ix.ArrowDownBold else Ix.ArrowDown, p.downvotes, { uiText.countDownvotes(it) }, p.disliked, if (p.disliked) uiText.removeDownvote else uiText.downvote, downvoteColor) { env.downvote(p) }
                val up = p.upvotes ?: 0
                val total = up + (p.downvotes ?: 0)
                // Keep the share of upvotes beside the votes, with room even before the first vote.
                Box(contentAlignment = Alignment.Center) {
                    val style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
                    Text("100%", Modifier.clearAndSetSemantics {}, style = style, color = Color.Transparent, maxLines = 1)
                    if (total > 0) {
                        val percent = (up * 100f / total).roundToInt()
                        Text("$percent%", style = style, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                            modifier = Modifier.clearAndSetSemantics { contentDescription = uiText.upvotePercent(percent) })
                    }
                }
            }
        } else if (Social.canRate(p)) {
            Stat(if (p.liked) p.network.appreciatedIcon else p.network.appreciateIcon, p.appreciations, { p.network.reactionCount(it) }, p.liked, p.network.reactionAction(p.liked), likeColor) { env.like(p) }
        }
        Stat(Ix.Message, p.replies, { uiText.countReplies(it) }, false, uiText.reply) { env.reply(p) }
        // Lemmy and PeerTube posts can be boosted too, from a Mastodon/Misskey/Pixelfed account.
        val boostable = canForward(p, env.vm)
        val quotable = p.network != Network.Private && env.vm != null
        if (boostable || quotable) Box {
            var menu by remember { mutableStateOf(false) }
            val verb = p.network.forwardAction(false)
            Stat(if (p.reposted) Ix.RepeatBold else Ix.Repeat, p.forwards, { p.network.forwardCount(it) }, p.reposted, if (boostable) uiText.verbOrQuote(verb) else uiText.quote) { menu = true }
            Menu(menu, { menu = false }) {
                if (boostable) MenuAction(p.network.forwardAction(p.reposted), Ix.Repeat) { menu = false; env.repost(p) }
                if (quotable) MenuAction(uiText.quote, Ix.QuoteUp) { menu = false; env.vm?.push(Route.Compose(null, quote = p)) }
            }
        }
        // Private posts don't travel: no reposts (not boostable) and no sharing out.
        if (p.network != Network.Private) Stat(Ix.Send, null, null, false, uiText.share) { env.share(p) }
    }
}

/** One action: icon plus count, tinted when it's yours. The whole pill is the touch target. */
private val likeColor = Color(0xFFFF3040)
private val upvoteColor = Color(0xFFFF6A2C)
private val downvoteColor = Color(0xFF6C8CFF)

@Composable
private fun Stat(icon: ImageVector, n: Int?, describe: ((Int) -> String)?, active: Boolean, action: String, activeColor: Color? = null, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val tint = if (active && activeColor != null) {
        remember(colors, activeColor) { colors.postActionTint(activeColor) }
    } else colors.onSurface
    val target = if (iosNavigation) 44.dp else 48.dp
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .clickable(role = Role.Button, onClick = onClick)
            .sizeIn(minWidth = target, minHeight = target)
            .semantics(mergeDescendants = true) {
                if (active) selected = true
                contentDescription = listOfNotNull(action, n?.let { describe?.invoke(it) }, if (active) uiText.yours else null).joinToString(", ")
            }
            .padding(horizontal = 2.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = tint)
        // Tabular zero holds exactly one digit. Only the parent announces the full, unabridged count.
        if (n != null) Text(
            compact(n), modifier = Modifier.clearAndSetSemantics {}, maxLines = 1,
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
            color = if (n == 0) Color.Transparent else MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun PostEnv.contentOpen(p: Post) = p.cw == null || cwMode == CwMode.Show || "cw:${p.id}" in revealed

/** Shows [content] directly, or behind a content-warning gate when the view collapses CWs. */
@Composable
private fun CwGate(p: Post, content: @Composable () -> Unit) {
    val env = LocalPostEnv.current
    val key = "cw:${p.id}"
    if (p.cw == null) return content()
    val open = env.contentOpen(p)
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(8.dp)) {
        Row(Modifier.padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(uiText.contentWarningText(p.cw), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            if (!open) TextButton(onClick = { env.reveal(key) }) { Text(uiText.show) }
        }
    }
    if (open) content()
}

/** Keep the original frame throughout a row's lifetime. A later visit can reuse a measured ratio. */
fun mediaAspect(m: Media) = (m.validAspect ?: measuredAspect[m.url] ?: 1.5f).coerceIn(0.33f, 2f)

@Composable
fun MediaImage(
    p: Post, m: Media, modifier: Modifier,
    crop: Boolean = true, opensViewer: Boolean = true, showBadges: Boolean = true,
) {
    val env = LocalPostEnv.current
    val hidden = p.hidesMedia(m, env.display.blurSensitive, env.revealed)
    val index = p.media.indexOf(m).coerceAtLeast(0)
    Box(
        modifier.clip(RoundedCornerShape(0.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (opensViewer && !hidden) Modifier.clickable(onClickLabel = if (m.video) uiText.playVideo else uiText.viewImage) { env.openMedia(p, index) } else Modifier),
    ) {
        val model = m.feedImage(env.vm?.savingData == true, hidden)
        if (hidden) {
            if (Has.client.hides(p)) {
                Text(uiText.hiddenSensitive, Modifier.align(Alignment.Center), style = MaterialTheme.typography.labelLarge)
                return@Box
            }
            // Draw only the neutral frame. A translucent cover still exposes detail without platform blur.
            val unchecked = (p.unchecked || p.picturesPending) && !m.sensitive && !p.nsfw && !p.nudity
            Box(
                Modifier.fillMaxSize().clickable(role = Role.Button, onClickLabel = if (unchecked) uiText.show else uiText.showSensitiveMedia) {
                    env.reveal(p.mediaRevealKey)
                },
                contentAlignment = Alignment.Center,
            ) {
                Text(if (unchecked) uiText.notCheckedTapToShow else uiText.sensitiveTapToShow,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
            }
            return@Box
        }
        if (model == null && !m.video && opensViewer) {
            Text(uiText.tapToLoadPhoto, Modifier.align(Alignment.Center), style = MaterialTheme.typography.labelLarge)
        }
        if (model != null) key(p.id, p.via, index, model) {
            var attempt by remember { mutableStateOf(0) }
            // Retry recreates only this painter. A callback from an earlier attempt cannot affect it.
            key(attempt) {
                var loading by remember { mutableStateOf(true) }
                var failed by remember { mutableStateOf(false) }
                val hash = p.loadingHash(m, hidden, model)
                if (hash != null && loading) PhotoPreview(hash, Modifier.fillMaxSize())
                AsyncImage(
                    model = p.imageModel(model),
                    contentDescription = m.alt?.takeIf { it.isNotBlank() }
                        ?: uiText.attachmentPosition(if (m.video) uiText.video else uiText.image, localizedInteger(index + 1), localizedInteger(p.media.size.coerceAtLeast(1))),
                    contentScale = if (crop) ContentScale.Crop else ContentScale.Fit,
                    onSuccess = { s ->
                        loading = false
                        failed = false
                        if (m.validAspect == null) {
                            val size = s.painter.intrinsicSize
                            if (size.width > 0 && size.height > 0) measuredAspect[m.url] = size.width / size.height
                        }
                    },
                    onError = { loading = false; failed = true },
                    modifier = Modifier.fillMaxSize(),
                )
                if (failed && !m.video) {
                    RetryPhoto(index, p.media.size.coerceAtLeast(1), Modifier.align(Alignment.Center).zIndex(1f)) { attempt++ }
                }
            }
        }
        if (showBadges && m.video) {
            VideoMarks(m)
            // How far you've watched, as on YouTube.
            env.vm?.videoProgress?.get(p.videoProgressKey(m))?.let { (pos, dur) ->
                if (pos > 0 && dur > 0) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.35f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth((pos.toFloat() / dur).coerceIn(0f, 1f)).background(Color(0xFFFF3040)))
                }
            }
        }
        if (showBadges && !m.alt.isNullOrBlank()) AltBadge(m.alt!!, Modifier.align(Alignment.BottomStart))
    }
}

@Composable
private fun RetryPhoto(index: Int, total: Int, modifier: Modifier, retry: () -> Unit) {
    val label = uiText.retryPhoto(localizedInteger(index + 1), localizedInteger(total))
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        val compact = maxWidth < 112.dp || maxHeight < 84.dp
        Row(
            Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surface)
                .clickable(role = Role.Button, onClick = retry)
                .semantics { contentDescription = label }
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .padding(horizontal = if (compact) 0.dp else 16.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Ix.Refresh, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface)
            if (!compact) Text(
                uiText.retry, modifier = Modifier.padding(start = 8.dp).clearAndSetSemantics {},
                color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

/** Marks media that has a description; tapping shows it. */
@Composable
private fun AltBadge(alt: String, modifier: Modifier) {
    var show by remember { mutableStateOf(false) }
    Text(
        uiText.altText,
        color = Color.White,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        modifier = modifier.padding(6.dp).clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.7f))
            .clickable(onClickLabel = uiText.readImageDescription) { show = true }.padding(horizontal = 6.dp, vertical = 2.dp),
    )
    if (show) AlertDialog(onDismissRequest = { show = false }, title = { Text(uiText.imageDescription) }, text = { Text(alt) }, confirmButton = { TextButton(onClick = { show = false }) { Text(uiText.done) } })
}

@Composable
private fun BoxScope.VideoMarks(m: Media) {
    Box(Modifier.align(Alignment.Center).size(44.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape), contentAlignment = Alignment.Center) {
        Icon(Ix.PlayBold, uiText.video, tint = Color.White)
    }
    m.durationSec?.let {
        Text(
            durationLabel(it.toLong()),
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
            if (p.media.first().video) uiText.videoHidden else uiText.hiddenPhotos(p.media.size),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        MediaMode.Full -> {
            val shape = RoundedCornerShape(10.dp)
            if (p.media.size == 1) {
                val m = p.media.first()
                // Like Threads: tall media is never taller than the column is wide; it narrows instead, whole and left-aligned.
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val a = remember(m.url, m.validAspect) { mediaAspect(m) }
                    val h = minOf(maxWidth / a, maxWidth)
                    val mod = Modifier.width(h * a).height(h).clip(shape)
                    if (m.video) InlineVideo(p, m, mod) else MediaImage(p, m, mod, crop = m.validAspect != null)
                }
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(p.media) { m ->
                        MediaImage(p, m, Modifier.height(260.dp).aspectRatio((m.validAspect ?: 0.8f).coerceIn(0.56f, 1.5f)).clip(shape))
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
fun TimelinePost(p: Post, divider: Boolean = true, lineUp: Boolean = false, lineDown: Boolean = false, authorAction: (@Composable () -> Unit)? = null) {
    val env = LocalPostEnv.current
    // A reply in a feed comes with the post it answers: that first, joined by a thread line (an opened thread shows it anyway).
    if (p.parent != null && env.op == null) {
        val parent = embeddedPost(p.parent!!)
        if (parent != null) TimelinePost(parent, divider = false, lineDown = true)
        TimelinePost(p.copy(parent = null, replyingTo = null), divider, lineUp = parent != null)
        return
    }
    val line = MaterialTheme.colorScheme.outlineVariant
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = uiText.openPost) { env.open(p) }.postActions(p).originStripe(p)
                .drawBehind {
                    val center = 32.dp.toPx() // 14 dp padding + half the avatar
                    val x = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) size.width - center else center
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
                authorAction?.invoke()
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
    Column(Modifier.clickable(onClickLabel = uiText.openPost) { env.open(p) }.postActions(p).originStripe(p).padding(bottom = env.display.spacing.vertical)) {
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
    Box(Modifier.aspectRatio(1f).clickable(onClickLabel = uiText.openPost) { env.open(p) }.postActions(p)) {
        val first = p.media.firstOrNull()
        if (first == null) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant).padding(8.dp)) {
                Text(p.title ?: p.text, style = MaterialTheme.typography.bodySmall, maxLines = 6, overflow = TextOverflow.Ellipsis)
            }
        } else {
            MediaImage(p, first, Modifier.fillMaxSize(), opensViewer = false)
            if (p.media.size > 1) Icon(Ix.Gallery, uiText.countPhotos(p.media.size), Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp), tint = Color.White)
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
                val tint = if (p.liked) MaterialTheme.colorScheme.mainText else MaterialTheme.colorScheme.onSurfaceVariant
                Column(
                    Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = if (p.liked) uiText.removeUpvote else uiText.upvote) { env.like(p) }.padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(if (p.liked) Ix.ArrowUpBold else Ix.ArrowUp, uiText.points, tint = tint, modifier = Modifier.size(18.dp))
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
                Stat(Ix.Message, p.replies.takeIf { env.display.counts }, { uiText.countComments(it) }, false, uiText.reply) { env.reply(p) }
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
            Modifier.fillMaxWidth().clickable(onClickLabel = uiText.openPost) { env.open(p) }.postActions(p).originStripe(p).padding(horizontal = 12.dp, vertical = env.display.spacing.vertical * 0.7f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Avatar(p, 26)
            Column(Modifier.weight(1f)) {
                Meta(p, showHandle = false)
                val collapsed = p.cw != null && env.cwMode != CwMode.Show && "cw:${p.id}" !in env.revealed
                when {
                    collapsed -> Text(uiText.contentWarningText(p.cw), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    Box(modifier.background(Color.Black).clickable(onClickLabel = uiText.openLabel) { env.open(p) }.postActions(p)) {
        val first = p.media.firstOrNull()
        if (first != null) {
            MediaImage(p, first, Modifier.fillMaxSize(), crop = first.validAspect?.let { it < 1f } ?: true)
        } else {
            QuoteCard(p, Modifier.fillMaxSize())
        }
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().clickable(onClickLabel = uiText.openPost) { env.open(p) }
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
                    listOfNotNull(p.appreciations?.let { p.network.reactionCount(it) }, p.replies?.let { uiText.countComments(it) }).joinToString(" · "),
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
        uiText.hiddenTextPosts(count),
        Modifier.fillMaxWidth().padding(24.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
}

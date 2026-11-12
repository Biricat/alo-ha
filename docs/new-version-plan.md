# Hiroba (formerly MaruMaru) — plan for the new version (revision 20)

Goal: one shared codebase (Android, iOS and desktop; same design, responsive); a new federated network is added in one place; no duplicated
code; no hard-coded values; every piece of text localizable; shared UI components.

## Target layout (shared module)

```
core/       Post, Person, Account, filters, blocks; Network enum = pure metadata (id, colour, layout)
net/        suspend HTTP (request), JSON helpers, Session (tokens), UserText
platform/   expect/actual only: locks, files, crypto, settings, secure AccountStore, on-device engines, background work
networks/   Clients.kt: `val Network.client get() = when (this) {…}` (exhaustive; clients are objects, no init cycle)
            one folder per network: mastodon/ (Mastodon, Pixelfed, Friendica, Akkoma…), misskey/ (all forks),
            bluesky/, lemmy/, peertube/, loops/, nostr/, hubzilla/, private/, activitypub/ (reading any server)
features/   cross-network: feeds, all-servers fan-out, Discover, search, threads, moderation, messages, groups,
            custom feeds, For you, language — no network names
ui/theme/   design tokens;  ui/components/   shared components (see below);  ui/screens/
text/  ai/  config/ (AppConfig: user agent, timeouts, page sizes, limits, cache times)
composeResources/   icons (done), values/strings.xml + values-<lang>/
```
`app/` and `iosApp/` become thin shells. FastText and Bergamot stay in package `app.marumaru` (their native libraries
are bound to that name: `Java_app_marumaru_FastText_load`).

## How a network plugs in

- `NetworkClient` (an object per network), every operation `suspend`:
  - **Core:** whether an account is signed in, people lookup (`resolvePerson`) and notifications. The optional
    `signIn` part performs sign-in.
  - **Optional parts**, null when the network has no such code: `timeline` (feeds, thread and replies, profile,
    search, like, repost, follow, publish, delete), `moderation`, `messages`, `groups`, `lists`, `directory`,
    `signIn`.
  - `publicNetworks`, `Sources.all`, Discover and the all-servers pass are derived from the networks that have a
    `timeline`, so a messaging-only network (Matrix) never appears in feeds. Decided in step 3.
- **Capabilities:** `capabilities(account: Account?)` says what this account or server allows.
  - It is synchronous with no network call, because the UI reads it while drawing. A private network's features
    are already cached on the account.
  - It covers read-only Nostr keys and the signed-out case.
  - The UI asks only this. A facet answers "does code exist", capabilities answer "is it allowed here".
- **Federation:** each client declares how it federates (ActivityPub, AT Protocol, Nostr, none), with
  `resolvePerson` (core) and `resolvePost` (part of `timeline`).
  - Reads go to the post's network.
  - Actions go to the acting account's network, which first resolves the post through federation.
  - This replaces `localId`, `canActOn`, `crossActors` and the hard-coded network sets.
- **Host:** reads take `host: String?`.
  - The all-servers fan-out runs in `features/` only when the client has a `directory`.
  - Otherwise there's one call with `null` and the client picks its endpoint: Bluesky AppView or PDS, Nostr relays,
    a private network through its account.
- **Shared API families:** one Mastodon-API client serves Mastodon, Pixelfed and Friendica; one Misskey client serves
  all its forks.
- **Adding a network** = one folder + one enum entry + one line in `Clients.kt` + logo + strings.

## Networking, tokens, errors

- **Suspend HTTP:** `request()` uses Ktor directly, so cancelling truly stops a slow server and the five-second
  waves keep working. Ported clients use only `request`. The blocking `execute`, `blocking { }` and the leftover
  `runBlocking` calls are deleted after the last port.
- **Upgrade path:** nobody is signed out or loses AI keys on update.
  - The Android account store keeps the same preference file, keys and `Vault` format: `sealed`, with the legacy
    `list` fallback.
  - Where a location does change (AI keys: `aiList`, with the `aiAll` and `ai` fallbacks), the old one is read once,
    the new one written, then the old removed.
  - Steps 2 and 4a include an upgrade check: install the released build, sign in and save an AI key, then install the
    new build over it.
- **AccountStore** moves to shared code, with secure storage per platform (Keystore vault on Android, Keychain on
  iOS). It exposes the account list as a `StateFlow`, which the view model and the background workers observe.
- **Session.withToken(account) { … }**:
  - Looks up the current token by account key.
  - Renews under a per-account lock, so parallel feeds never both renew and break a rotated refresh token.
  - Saves through the store.
  - Removes the `renewed` parameter everywhere. The current per-network renew code moves into each client in step 3.
- **UserText = Res(resource, args) | Raw(text):**
  - `friendly()` returns it. Server-written messages (Lemmy codes, readable server text) stay `Raw`.
  - View model messages hold UserText, turned into words on screen.
  - The 108 English `error("…")` texts are converted per network as each is ported, not all at once.

## Shared UI components (design system)

Today `mihon/` holds some components (Pill, AppBar, Tabs, settings items, empty screens, sheets), but screens still
rebuild things by hand: 3 hand-made pills beside `Pill`, 9 inline spinners beside `Loading()`, 15 dialogs, 49 text
fields, 54 corner-shape literals, 11 colour literals in screens (the other 31 are the theme in `MainActivity.kt`).

- **Platform seams** the components need, in `platform/`:
  - an expect `VideoPlayer` composable (Media3 on Android, AVPlayer on iOS);
  - a media picker (photo and video picking, image re-encoding);
  - a back handler (Compose Multiplatform's own if it covers `mihon/AppBar.kt`, else an expect);
  - `dynamicScheme(): ColorScheme?` (Android's wallpaper colours; null on iOS).
  - `requestNotificationPermission()` (Android's runtime permission, iOS `UNUserNotificationCenter`, nothing on
    desktop).
  - Plus: coil3 as a `shared` dependency, so `AsyncImage` works on both.
- **`ui/theme/`:**
  - The colour schemes and typography move out of `MainActivity.kt`.
  - Tokens only where a value has meaning: avatar and icon sizes, the 0.5 dp hairline, corner radii, semantic
    colours (liked, reposted, danger, success, muted, network tints).
  - Padding is not tokenized: the 11 spacing values in use are the design, and collapsing them would change it.
- **Leaf components** (no view model, no network names): Pill (selectable, icon, close), Loading, ConfirmDialog,
  TextInputDialog, BottomSheet, TextInput and SearchField, Menu, AppBar, Tabs, Avatar, NetworkLogo/NetworkBadge,
  TopicChip, the settings items. `mihon/` moves in here, keeping Mihon's licence notice.
- **Post family and EmptyState** (later, after the view model moves):
  - Timeline, Compact, Gallery, Video and Shorts cards from PostHeader, PostBody, MediaGrid and ActionBar, plus
    PersonRow, PersonCard, ShowcaseRow.
  - They take state, callbacks and `capabilities`, never the view model.
  - EmptyState takes structured errors (source, UserText), not English "Network: reason" strings.
- **Ratchet tests:**
  - One JVM test walks the screen sources, counts matches per file and compares them with a checked-in baseline.
  - It fails above the baseline, and also below it, so the baseline is lowered in the same commit. A file missing
    from the baseline must be at zero. `ui/theme/` is exempt.
  - Counted: `Color(0x`, `RoundedCornerShape(`, and UI strings (`Text("` and `title|label|text|placeholder|message|
    subtitle = "`). Raw `dp` padding isn't counted.

## Platforms: Android, iOS, desktop

- **Targets in `shared`:** android, iosArm64 and iosSimulatorArm64, and `jvm("desktop")` (macOS, Windows, Linux).
- **Source sets:** `commonMain`, `androidMain`, `iosMain`, `desktopMain`, plus `jvmSharedMain`, a folder shared by
  Android and desktop:
  - It holds the JVM-generic actuals (locks, files, crypto, OkHttp engine): about 45 lines from `PlatformAndroid.kt`
    and `NetAndroid.kt`.
  - A one-hour spike in step 4c proves the custom hierarchy works with the AGP multiplatform library plugin. If not,
    the same folder is added as a source directory to both targets.
- **Per-target dependencies:** `secp256k1-kmp-jni-jvm` and `kotlinx-coroutines-swing` (without it `Dispatchers.Main`
  and `viewModelScope` crash) for desktop; `-jni-android` for Android.
- **Desktop seams:**
  - Settings: one JSON file in the app data folder, through the shared file seam. `java.util.prefs` caps values at
    8 KB, and the app stores larger JSON (filters, pinned tabs, custom feeds, AI list, accounts).
  - Secure storage: the OS keychain (macOS Keychain, Windows Credential Manager, libsecret). On Linux without
    libsecret, tokens are kept for the session only, never in a plain file.
  - Video: a player whose licence fits MaruMaru's Apache 2.0. Not VLCJ (GPL, and it needs VLC installed); JavaFX
    media (GPL with Classpath Exception) or similar, to be chosen in step 8.
  - Web pages and articles (`ReaderScreen` uses Android's WebView): an expect web view on each platform (WKWebView on
    iOS); on desktop, the system browser.
  - Media picking: file dialog. Background checks: while the app runs, with tray notifications. Dynamic colour and
    on-device AI: none at first. Translation: Bergamot and fastText built for desktop later, off until then.
- **Sign-in:**
  - `PendingAuth` gains `redirect` (default `marumaru://auth`, so saved ones still load), used identically for app
    registration, authorize and token exchange.
  - Desktop binds a loopback port first (`http://127.0.0.1:<port>/auth`) and uses that address.
  - Before relying on it, check per software that a loopback redirect is accepted: Mastodon, Pixelfed, Friendica,
    Loops, and Misskey's `callback`.
  - Private-network invite links (`marumaru://join`) register the scheme on desktop, or are pasted.
- **Desktop app module:** `desktopApp/`, a thin shell with `main()`, window, menu bar and tray, packaged by Compose's
  native distributions: dmg, msi and deb.

## Responsive interface (phone, tablet, desktop)

The desktop is not the phone layout stretched. One set of screens adapts to the window. The window size class
(compact, medium, expanded) comes from Compose's adaptive library (1.3.0, published for Android, iOS and desktop);
navigation and panes are our own.

- **Owner's decision (2026-11-13): modern, clean and focused.** Tablets and wide windows get a slim rail and one
  centred, readable column; opened screens replace the column. No sidebar and no panes side by side (the two-pane
  and sidebar design below is replaced).
- **Navigation chrome:**
  - Phone: the bottom bar, kept hand-drawn because of its long-press actions.
  - Tablet, desktop and wide windows: a slim navigation rail with New post on top.
  - New post is not a tab. On phones it is a button at the top right of Home (where Refresh was; pull to refresh
    stays). The rail and sidebar carry New post themselves, since Home's top bar is gone when another destination is
    selected; on wide windows it opens as a dialog.
  - Destinations: Home · Discover · Inbox · You; Messages joins as a fifth once messaging lands (step 9).
- **One navigator, one history per tab:**
  - A `Navigator` owns the stacks (the current tab moves out of `rememberSaveable` into it). Switching tabs keeps
    each tab's open thread, profile and scroll.
  - Each `Route` declares a role: list, detail or modal. The top entry fills the content column at every width;
    modals open as a dialog on wide windows.
  - Back pops the one stack. The stack is the same at every width, so resizing never loses your place.
  - The ~130 `push`/`pop` call sites don't change.
- **No reload on resize:**
  - Each stack entry has a stable id, and its content is wrapped in `movableContentOf`. A screen moving between
    full-screen and pane keeps its posts and scroll.
  - `LocalCovered` becomes "not visible". Only the focused pane plays video with sound.
- **Content width:** feeds and threads keep a readable maximum width. Gallery and Grid gain columns as width grows.
  Shorts plays centred with comments in a side pane.
- **Mouse and keyboard (desktop, and tablets with keyboards):**
  - Hover states and tooltips, right-click post menus, scroll wheel and trackpad.
  - Shortcuts: next/previous post, like, reply, new post, refresh (F5 / Cmd-R), search, switch tabs, close pane;
    plus focus order.
  - Drag and drop of images into New post.
- **Components are responsive from the start.** `mihon/AdaptiveSheet` (sheet on phones, dialog when wide, unused
  today) becomes the `BottomSheet` component.

## UX changes (owner's review, built with the screens in step 7)

- **Empty Home can still be refreshed:** the first-load and pictures-pending states sit in a scrollable box so a pull
  registers; checked in the Timeline, Shorts and Video layouts.
- **Inbox:**
  - Notices live in the cache database (`notice`), drawn at once at launch; refreshed after Home's first posts are
    drawn, when an account is added, and on opening the tab only if the last refresh is over a minute old.
  - Fresh results update in place: known ids get fresh content without moving; deleted ones and stale older ones
    are removed only while those rows are off screen. New notices are inserted above only while the list is at the
    top; otherwise the first visible row stays put and the unread dot shows until you scroll up.
  - A removed account's notices go with it.
  - Unread dot on the Inbox tab: newer than the last seen time, after filters, blocks and mutes. Seen when the tab
    is entered and when the list is at the top. The first seen time is the newest notice at upgrade, so nobody gets a
    dot for old notifications.
- **Notification permission:** asked when an account is added in this session, never over onboarding. Signed-in
  users who were never asked are asked when the first new notification arrives in the app.
- **Messages** (with step 9):
  - Conversations and recent messages in the cache database, drawn at once, refreshed behind Home's first posts.
    Exceptions: Nostr rows keep no plaintext preview (the newest wrap is decrypted at draw time), and Matrix copies
    nothing (Trixnity's store is the source).
  - Prefetching never marks anything read: read-marking (Mastodon's `/conversations/{id}/read`, and its equivalents)
    is split out of fetching and called only when you open a chat. Today only Mastodon's fetch marks read
    (`Messages.kt:78`); Bluesky (`updateRead`) and Lemmy (`mark_as_read`) are separate calls. Misskey's chat fetch is
    checked for side effects when it is ported.
  - Blocks and mutes apply to the list and cached chats (`hidesAuthor` for every participant, blocked servers);
    cached chats are dropped when someone in them is blocked.
  - Chats are bottom-anchored, so new messages never move what you're reading; a sent message is added at once and
    replaced by the server's copy; no reload after sending. A new conversation becomes the real one in place.
  - Unread dot on Inbox's Messages action until Messages is a tab, then on the tab.
- **Launch order:** Home's first posts first; then inbox, conversations, own profiles, bookmarks, joined groups,
  lists and follow requests, all saved (bookmarks as a `feed_item` feed; the rest in `kv_cache`), so You, Messages, Bookmarks, Groups, Lists and Follow requests open on saved
  data with no spinner.
- **Screens you open** (profile, tag, thread replies, search, a community): what's known shows at once (header,
  focus post); the rest appears when it arrives, with no spinner and no placeholder rows (placeholders change
  height when replaced, which is a jump). No loading row above thread replies.
- **Errors:** on a screen with content, "Couldn't load …" shows as a snackbar once per server per session, not as a
  line in a list. An empty screen whose load failed shows `EmptyState` with the reason and Retry, every time.
- **Refresh without touch:** desktop and keyboards get F5 / Cmd-R and a Refresh item in the sidebar and menu.
- **Text** (into string resources): "Filter and display" → "Filters"; "Check key and list models" → "Check key"
  (its spinner stays, it follows your tap); "Writing a description…" text goes, its spinner stays; one sentence for
  the Messages sign-in note and the chat privacy note; one sentence each for the Servers, Moderation and Accounts
  paragraphs; a short field label in Moderation; the stale "You › ⋯ › Lists" path fixed.
- **Not changed:** long-press on tabs (the same actions are in each top bar).

## Storage: settings, secure storage, database, cache, files

A database only for the large keyed sets. Today's big sets are JSON files rewritten whole on every save and loaded
whole at start: translations (10,000), labels (20,000), seen posts (5,000). Feeds keep only 60 posts per tab, with no
cursors, so paging can't resume after a restart. Inbox, Discover, server directories and actors are memory-only and
fetched again every launch.

| Where | What |
|---|---|
| Secure storage | Accounts, AI keys, the pending sign-in |
| Settings store (small, read before the first frame) | filters, views, current tab, pinned, tab order, hidden tabs, custom feeds, comment rules and filters, local follows, relays, browse servers, translate-to, alt-text model, toggles, push "since" per account, avatars |
| User database (app data, never evicted by the OS) | drafts, seen posts, translations, labels, detected languages, video progress |
| Cache database (OS cache folder, safe to lose) | posts, feed items, cursors per server, notifications, Discover pages, server directories, trending tags, actors, server software, locked groups, measured image shapes |
| Files | Bergamot models and the fastText model (as now), For you's model state (one file, loaded whole), the image cache with an explicit size cap |
| Memory only | Hubzilla sessions, running jobs, a small recent layer over labels and translations for instant reads while scrolling |

- **Image shapes kept across restarts:** keeping the measured shapes means pictures don't resize again after a
  restart (nothing jumps).
- **Library:** SQLDelight. Plain `.sq` files, no KSP, drivers for Android, iOS and desktop. A spike first checks it
  against Kotlin 2.4.21 and AGP 9.5. On iOS the framework needs `-lsqlite3` in the linker flags.
- **Schema** (`Post` stays a JSON column, not mapped field by field):
  - `post(account_key, id, network, host, created_at, json, fetched_at; PK account_key+id)`: posts are per viewer
    (which account fetched them, liked state). Signed-out reads use account_key "".
  - `feed_item(account_key, feed_key, position, post_id; PK account_key+feed_key+post_id; index feed_key+position)`
  - `feed_cursor(account_key, feed_key, source, cursor, exhausted, updated_at; PK account_key+feed_key+source)`: one per server, since the
    whole-fediverse fan-out pages each server separately.
  - `notice(id PK, account_key, at, kind, json)`
  - `kv_cache(account_key, key, json, fetched_at)`, PK (account_key, key); account-free entries use an empty key
  - `seen(post_id PK, at)`
  - `translation(post_id, lang, text, used_at; PK post_id+lang; index used_at)`
  - `label(key PK, json, used_at; index used_at)`
  - `post_lang(post_id PK, lang)`
  - `draft(id PK, account_key, json, updated_at)`
  - `video_progress(post_id PK, json, at)`
- **Eviction:**
  - Feed items: the newest 500 per feed. Posts: deleted when no feed uses them and older than 7 days.
  - Cached entries: served stale and refreshed in the background (directories daily, trending every 15 minutes).
  - Labels 20,000 and translations 10,000, by last use. Seen posts: up to 50,000. Drafts: never.
  - Eviction runs after the first frame, never before.
- **Removing an account** deletes its posts, feed items, cursors, notifications and drafts at once (private-network posts
  included), not at the next eviction.
- **Only checked posts are saved:** posts whose pictures are still being checked aren't written to `feed_item`, as
  today, so nothing vanishes after launch.
- **Restored feeds and fresh pages:** if the fresh first page overlaps the saved items, they merge and the saved
  cursors stay. If not, that source's saved list and cursors are replaced, so paging never leaves a hole.
- **Launch:** read settings, open the cache database, load the current tab's first 30 items and their labels (one
  indexed lookup), draw, then refresh in the background. Other tabs load after.
- **Folders:** a per-platform seam gives a cache folder and an app-data folder.
  - Android: cacheDir and filesDir.
  - iOS: Caches and Application Support.
  - Desktop: the OS cache and app-data folders.
- **Migration** (once, on first launch of the new version):
  - Import seen, translations, labels, languages, server software, drafts and video progress. Each old file or setting
    is deleted only after its import has committed.
  - The old 60-post feed files are dropped; feeds refill at once.
  - Settings file names stay unchanged.
  - A migration test with fixture files, plus the install-over-released-build check.

## Name: Hiroba

- The new version ships as **Hiroba** (広場, "public square").
- **What changes:** the app name and every string that names the app, store listings (fastlane, F-Droid metadata,
  Play), README and privacy and terms pages, iOS `CFBundleDisplayName`, and the desktop window, menu and installers.
- **What stays:**
  - The application ID `app.marumaru`, so existing installs update from MaruMaru to Hiroba.
  - The Kotlin package `app.marumaru`, since the native libraries are bound to it.
  - Settings file names and the `marumaru://` links. Links already shared keep working; `hiroba://` may be added
    later alongside.
  - The private-network protocol names served by deployed servers: `/.well-known/marumaru.json`,
    `@SerialName("marumaru")` and `/marumaru/v1` (`PrivateNet.kt`).
  - Every identifier created before the rename uses `app.marumaru` from the start: the desktop data folder, the
    keychain service, the iOS app group and keychain group.

## Push notifications

Push is only a wake-up signal. On any push the app runs today's `InboxWorker` check for that account and builds
notifications from what it fetches, so blocks, mutes (`hidesNotice`) and the comment guard (`CommentGuard.check`)
apply exactly as they do now. Nothing is decrypted from the push itself: Mastodon before 4.4 sends the older
`aesgcm` encoding with keys in headers that UnifiedPush doesn't pass on, and the payload is only a title, body and
id anyway.

- **Servers that push:**
  - Mastodon and Friendica through the Mastodon push API; Pixelfed only where a server answers it (probed per
    server, otherwise checks).
  - Misskey's `sw/register` where the token allows it.
  - Matrix through its pushers (see Messaging).
  - An optional `push` part on `NetworkClient` registers the endpoint. The keys it requires are generated and
    stored but not used for decryption.
- **Scope:** sign-in asks for `read write follow push` from step 3. Existing accounts re-authorize once; until
  they do, the check stays.
- **Android:** UnifiedPush through the open-source connector library (Apache 2.0). The user's distributor (ntfy or
  one built into the phone) provides the endpoint. No Google services.
- **iOS:**
  - A small relay, a Cloudflare Worker, gives each device an endpoint and forwards a wake-up to Apple's push
    service. It never holds login tokens and doesn't keep payloads.
  - A Notification Service Extension in `iosApp` runs the same check and builds the notification. Extensions get
    about 24 MB, so it links a `core` module with no Compose UI: step 5 splits `shared` into `core` (models,
    filters, networks, storage) and `ui`, and `Model.kt` stops importing Compose's `Color`.
  - Settings and accounts sit in an app group and a shared keychain group from step 2, so the extension reads them.
  - A Notification Service Extension can rewrite an alert but not drop it, so blocks and mutes need Apple's
    notification-filtering entitlement (`com.apple.developer.usernotifications.filtering`), which Apple must
    approve. If Apple refuses, iOS push is not shipped and iOS keeps background checks, which do filter.
  - Needs an APNs key from the Apple Developer account and that entitlement.
- **One endpoint per account:** a UnifiedPush instance per account on Android and a per-account path on the
  relay, so a wake-up runs only that account's check.
- **Desktop:** Mastodon and Misskey streaming while the app runs, plus regular checks.
- **Networks with no push** (Bluesky, Lemmy, PeerTube, Hubzilla, Nostr, Loops): the background check stays, every
  15 minutes on Android and when the system allows on iOS. No server polls them with your tokens.
- **Not every UnifiedPush message arrives:** the background check stays as a fallback; notification ids dedupe
  between push and checks.

## Messaging

Today `Messages.kt` handles six networks with a `when (network)` per operation. It has no paging, no live updates
and no attachments; Nostr uses only NIP-04 (modern clients send NIP-17); Loops, private networks and Hubzilla have
none; and Mastodon-family DMs aren't marked as readable by server admins.

- **`messages` part on `NetworkClient`:**
  - `conversations(cursor)`, `messages(conversation, cursor)`, `send(conversation, text, media)`, `start(people)`,
    `markRead`, and `delete` where the network allows.
  - Its capabilities: privacy (end-to-end encrypted, or readable by the server), group conversations, media,
    reactions, message requests.
- **Per network:**
  - Mastodon, Pixelfed and Friendica: direct posts as now, with conversation history from the post context.
  - Bluesky: `chat.bsky`, with reactions.
  - Misskey: the chat API, with the legacy API as fallback.
  - Lemmy: private messages, now paged.
  - Loops: its DM API.
  - Hubzilla: mail, if its API allows; otherwise none.
  - Private networks: an optional `messages` feature in the private-network spec (Matter can add it later).
  - Matrix: see below.
  - PeerTube: none.
- **Nostr:**
  - Read both NIP-17 (gift-wrapped kind 1059 with sealed kind 13 and chat kind 14, NIP-44 encryption) and NIP-04.
  - Send NIP-17 when the other person publishes DM relays (kind 10050), otherwise NIP-04 only. Never both: a
    NIP-04 copy publishes who talks to whom.
  - Publish to their kind 10050 relays, and a second wrap to ourselves so sent messages stay in history.
  - Relay AUTH (NIP-42), since most DM relays require it to serve kind 1059.
  - Order by the inner event's time; wrap timestamps are randomized.
  - Accounts signed in with a read-only key (npub) have no messages (a capability).
  - NIP-44 (ChaCha20, HMAC-SHA256, HKDF) is written in common Kotlin (raw ChaCha20 is missing on Android 26-27 and
    in CryptoKit), tested against NIP-44's official vectors. The seam adds only HMAC-SHA256.
  - The cache database keeps the wrapped events; they are decrypted on read (with an in-memory cache), so no
    plaintext of encrypted messages is stored.
- **One inbox:**
  - Conversations from every account merged and newest first, each marked with its network and account.
  - Two panes on wide windows (the list and the open conversation).
- **Privacy shown on every conversation,** from the `messages` capability:
  - A lock for end-to-end encrypted: Nostr NIP-17 and encrypted Matrix chats.
  - "Server can read" for Mastodon-family, Lemmy, Bluesky, Misskey, Loops and unencrypted Matrix chats.
  - "Contacts visible" for Nostr NIP-04 (content hidden, participants public).
  - Shown once in the conversation, not as an extra label on every message (short UI text).
- **Live updates:**
  - A push wakes the check where the server supports it: Mastodon direct mentions, Misskey chat, Matrix.
  - Streaming on desktop.
  - Bluesky's `getLog`, Nostr relay subscriptions and Lemmy checks while the inbox or a conversation is open.
  - Otherwise the background check.
- **Storage:** `conversation(account_key, id, json, updated_at)` and `message(account_key, conversation_id, id,
  json, at)` in the cache database, paged like feeds and purged with the account. Unsent messages are kept as
  drafts in the user database.
- **Blocks and mutes:** conversations with blocked or muted people are hidden. The network's own block is used
  where it exists (Bluesky chat settings, Misskey).
- **Matrix** (new network, messages only: direct chats and rooms, no public room directory):
  - **Library:** Trixnity (Apache 2.0, Kotlin Multiplatform for Android, iOS and JVM, on Ktor) with its vodozemac
    crypto driver. Writing Olm and Megolm ourselves is not an option, and most Matrix DMs are encrypted by default.
    Fallback if the spike fails: the matrix-rust-sdk through UniFFI (Gobley), as Element X uses it.
  - **Spike first** (start of step 9), deciding Trixnity or the fallback:
    - the vodozemac driver on iOS, the size, Ktor and coroutines versions matching ours;
    - first sync time on a large matrix.org account, with and without sliding sync (it must show the inbox within
      about a second from the store, and fill in behind);
    - Trixnity's store on SQLite, encrypted with a key from secure storage;
    - the OAuth redirect rules (below).
    - that the server pushes nothing from people in `m.ignored_user_list`;
    - that a push rule matching `sender` against `*:server` stops pushes from that server;
  - **Trixnity's store is the source of truth** for Matrix: rooms, messages, tokens and device keys. The Matrix
    `messages` part reads it directly; nothing is copied into the `conversation`/`message` tables, and its tokens
    don't go through `Session.withToken`. The store lives with the user data, never in the evictable cache, and is
    deleted on sign-out.
  - **Sign-in:** OAuth 2.0 with dynamic client registration and PKCE where the server advertises it (Matrix
    Authentication Service; matrix.org since April 2025); password login for servers without it. The
    authentication service likely needs an https `client_uri` with a redirect scheme in reverse-DNS form from that
    domain, so `marumaru://auth` may not work: then a hosted client page and a second redirect scheme in the
    manifest and `Info.plist`, kept on `PendingAuth.redirect`. Checked in the spike.
  - **Trust:** verify this device from another session (emoji comparison) or enter the recovery key, which also
    restores the key backup so older messages decrypt. Shown once after sign-in; without it, messages from before
    sign-in show as "Can't decrypt".
  - **Sync:** simplified sliding sync where the server supports it, otherwise `/sync`; only while the app runs or a
    push arrives.
  - **Direct chats and rooms:** every room the account is in appears in the inbox. Direct chats (`m.direct`) show
    the other person; rooms show their name and avatar. Invites are message requests; accepting a direct invite
    (`is_direct`) writes it to `m.direct`. The app can create rooms, invite people and leave. No public room
    directory or room search, and no Matrix all-servers pass.
  - **Push:** an HTTP pusher registered with the UnifiedPush endpoint through a Matrix push gateway (ntfy and the
    UnifiedPush proxies speak `/_matrix/push/v1/notify`); on iOS the relay implements that endpoint. Payloads are
    `event_id_only`, so the push only wakes the check, as for other networks. The iOS extension never opens the
    crypto store or the token (two processes on one store can corrupt sessions, and two refreshing a rotating
    OAuth token break the session). The app writes a small snapshot into the app group whenever rooms change: room id
    to the person (direct chats) or room name, plus rooms muted in the app. The extension shows "New message" with
    that name and no network call; a push for a room not yet in the snapshot (a new invite) shows "New message"
    alone. Pushes for muted rooms are dropped, which needs the filtering entitlement, as for other networks.
  - **Blocks:** blocked people go into the account's `m.ignored_user_list` both ways (read by AccountSync, written
    by Moderation); blocked servers hide their users' messages and direct chats locally, and each is also written to the account
    as a push rule (an override matching `sender` against `*:server`, set to not notify), so iOS gets no push from
    them; this is the one push rule the app writes. Its id is `app.marumaru.block.<server>`; unblocking removes it, and the
    app never touches rules it didn't write. Rooms can be muted; report through `/report`.
  - Matrix joins the `Network` list (the name-freeze test), README and store descriptions.
- **Starting a conversation from a profile** picks the account that can reach that person (the same `resolvePerson`
  as follows and blocks).

## Localization, values, aliases

- **Strings:** every UI string goes into `strings.xml`, with plurals for counts. Network names and their verbs
  ("boosts", "renotes") become resources too.
- **Values:** `AppConfig` for app-wide values; each network's default servers and limits live in its own folder.
- **Typealiases:** only where they help; no plain string aliases.

## Safety

- **Saved data:** a test freezes the network names stored in accounts, links, For you, custom feeds and the
  server-software cache. There's no polymorphic serialization, so package moves don't change stored JSON.
- **Tests:** `commonTest` in `shared` takes the mapper and filter tests, plus a recorded-JSON fixture per network
  before that network is ported.
- **Network-name ratchet:** the count of `Network.<Name>` outside `networks/` may only fall, and must reach 0 in
  `features/` and `ui/`.

## AI (as decided)

- **Order:** on the device (Apple Intelligence on iPhone, Gemini Nano on Android), then Gemini, Anthropic, OpenAI,
  then the open models (OpenRouter, Mistral).
- **Removed providers:** OpenCode and Custom stay in the enum marked `removed`. The picker hides them, and saved ones
  keep working and stay editable. Deleting them would make the whole saved list fail to load and wipe every AI key.
  A test freezes the `AiProvider` names.
- **On-device providers:**
  - `AiApi.OnDevice`; for these, `ready` means "available on this phone".
  - One built-in config with a fixed id is added when the phone supports it.
  - The fallback model follows the catalogue order, so on-device comes first without the user choosing.
  - Availability is read once at launch and kept as state. The picker never shows a checking state; a model that
    needs downloading downloads in the background.
- **`OnDevice.describeImage(jpeg, language): String?`**:
  - Android: Gemini Nano through ML Kit GenAI image description. It writes English only, so other languages get the
    description translated on the device with Bergamot. This brings back a closed Google library (and AICore)
    on Android, as you chose.
  - iOS: Apple's FoundationModels through the `AppleIntelligence` bridge (installed with `OnDevice.install(bridge)`). Whether it accepts an image is checked in the iOS 27 SDK before relying on it.
  - Desktop: none at first.
- **Apple's on-device models on iOS** (FoundationModels needs iOS 26 and an Apple Intelligence iPhone; the app's
  minimum stays 18.5, so everything below has a path for other iPhones):
  - One Swift bridge, `AppleIntelligence`, a Kotlin interface implemented in Swift in `iosApp`. It is installed with
    `OnDevice.install(bridge)` at app start, not only from `MainViewController()`, so background checks have it. The
    notification extension installs none and never loads models (24 MB limit).
  - FoundationModels does the low-volume, user-facing work: alt text, summaries, writing help, and the on-device AI
    provider (first in the order). Each request gets a fresh, prewarmed session (a reused one fills its small context
    window). Where Apple Intelligence isn't available, the chosen cloud provider takes over; with none, those
    features stay off without any message.
  - Post understanding on iOS uses Apple's frameworks where they do the job on every supported iPhone, and the
    bundled models where Apple has nothing equivalent, and for nudity alongside Apple's analyzer:
    - Picture labels: Vision (`ClassifyImageRequest`, on the device). As on Android, only the 3 most specific labels
      above a confidence floor are kept (Vision also returns broad parents like "animal" or "outdoor", which would
      swamp For you's objects and the "A photo of …" text given to the topic model), and identifiers become plain
      words (underscores to spaces), since smart filters match whole words and the names are shown in "Things you
      like in pictures". A test beside `ClassifyFiltersTest` covers both. Labels stored per post note which set made
      them.
    - Nudity: the bundled NSFW model always runs (it also catches drawn content); where the person has Sensitive
      Content Warning (or Communication Safety) on, SensitiveContentAnalysis runs too and a post is hidden if either
      says so. "Hide sensitive posts completely" holds on every iPhone. Needs Apple's
      SensitiveContentAnalysis entitlement (with the APNs key, from the Apple Developer account).
    - Text topics and tone, and For you's embeddings: the bundled embedder and trained heads (`classifiers.json`)
      through LiteRT for iOS or Core ML conversions, because the heads and For you's saved state are tied to that
      embedder's vectors. A language model is not used per post: about a second per answer, no embeddings, and its
      guardrails refuse the abusive and sexual text the labels must read.
    - Speed: the priority gate (`Ranked` in `Classify`) stays in common code so iOS labels in the same order, and
      the bridge gets the image loader's already cached 320 px picture, so nothing downloads twice.
    - Checked in a spike before 4a: Vision labels and SensitiveContentAnalysis on a device, and the embedder, heads
      and NSFW model on iOS.
  - Language detection: NaturalLanguage (`NLLanguageRecognizer`) on iOS; fastText stays on Android.
  - Translation: Apple's Translation framework on iOS. The session comes from a SwiftUI `.translationTask` attached
    to the host view in `iosApp` (before iOS 26 that is the only way). Language downloads need the system's own
    consent sheet, so automatic translation uses only pairs already installed, and downloads are offered from the
    Translation settings screen. Simulator support checked in the spike. Bergamot stays on Android.
- **AI keys** use the same secure storage as accounts.

## Order

Every step, before its commit:
- Android builds, tests pass, emulator check.
- The iOS framework compiles (`:shared:compileKotlinIosSimulatorArm64`).
- From 4c, the desktop target compiles too.
- The iOS simulator is run at the end of steps 2 and 4b and after each screen group in step 7.
- All of it on the new-version branch.

1. Finish and commit the open networking work (Nostr release check). Add `commonTest`, fixtures and the
   network-name freeze and ratchet tests.
   - 1b, in parallel with steps 2 to 4: theme out of `MainActivity.kt`, coil3 in `shared`, the platform seams,
     and the leaf components (duplicates replaced).
2. Suspend `request()`, shared AccountStore and Session, the UserText type and `friendly`.
3. `NetworkClient`, designed while porting Mastodon and Lemmy first (cross-federation, shared Mastodon API).
4. The other networks one by one (Bluesky, Misskey, PeerTube, Loops, Hubzilla, Nostr, private networks), deleting
   their branches and converting their error texts. Then delete the blocking `execute`.
   - 4a: what the view model needs moves first. `Ai.kt` goes to `shared/ai/` (Kotlin Base64 and uuid, suspend
     `request()`), `ForYou` and `Guard` go to common, `Classify` goes behind an expect (on iOS: Vision for picture labels,
     SensitiveContentAnalysis or the bundled NSFW model for nudity, the bundled text models through LiteRT or Core
     ML, after the spike), and
     `Application`/`Context` are replaced with the shared settings and file seams.
     - The SQLDelight spike, then the user and cache databases, with the one-time migration of today's files and
       settings, and the image cache size cap.
   - 4b: `FeedViewModel` moves to common, and its 45 network references plus those in PostLayouts (32),
     AccountsScreen (22) and Onboarding (19) switch to capabilities. A `Navigator` is extracted with today's
     single-stack behaviour plus `replace`, `popIf`, `clear` and a listener for For you's learning on open. This is a
     pure refactor; call sites stay.
   - 4c: a desktop window early, so every screen is checked resizable as it moves:
     - the `jvmSharedMain` spike;
     - the desktop target with a first actual for every expect: the JVM SQLite driver and the folder seam,
       JSON-file settings, a session-only AccountStore (the
       keychain comes in step 8), a no-op video player, a file-dialog picker, and nothing for on-device AI and
       Classify;
     - a bare `desktopApp/` window.
     - A tablet emulator joins the per-step check.
5. Packages, moved once the files have settled, and `shared` split into `core` (no Compose UI) and `ui`.
6. `AppConfig`, Mistral, the AI order and the on-device entries.
7. Responsive navigation behind the `Navigator`: route roles, one stack per tab, stable entry ids with
   `movableContentOf`, the adaptive chrome (bottom bar, rail, sidebar) and two panes. Then the post family and
   EmptyState (state and callbacks, no view model). Then screens move to shared UI one group at a time, each
   designed for compact, medium and expanded widths and checked on a phone, a tablet and a resizable desktop window,
   with their strings in resources. The UX changes go in with their screens: navigation and New post first, then
   Home, Inbox (with the permission prompt), You, Discover and opened screens; Messages' parts with step 9.
8. Desktop completion: the remaining seams (keychain, video, web view, tray), loopback sign-in, menus, keyboard
   shortcuts, drag and drop, packaging (dmg, msi, deb). Translation for desktop later.
9. Messaging: the `messages` part per network as each network is ported (step 4), with the NIP-44 and NIP-17 Nostr
   upgrade and Loops DMs. The merged inbox and two panes come with the screens (step 7). Then Matrix: the Trixnity
   spike, sign-in, trust, sync, direct chats and rooms, blocks.
10. Push as a wake-up: the `push` part for Mastodon, Friendica, Pixelfed where offered, Misskey and Matrix;
   UnifiedPush on Android; the Cloudflare relay (Web Push and Matrix gateway) and the Notification Service
   Extension linking `core` on iOS; streaming on desktop.
11. Rename to Hiroba: name and strings, store listings, README, privacy and terms, iOS and desktop names. The
    application ID, package and links stay.

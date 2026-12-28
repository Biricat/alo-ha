# What works on each network

Each row describes Alo-ha with one account on that network. With several accounts, the app may also offer an action through a different server. Check the account above the composer before sending.

The table tracks the current client code. Live server behavior is unverified unless a check below says otherwise. **Gap** means Alo-ha lacks that action or has a known problem with it. **Server** means access depends on the instance, relay, channel or account.

| Network | [Browse and sign in](#read) | [Replies](#reply) | [Reactions and reposts](#react) | [Publishing and media](#publish) | [Moderation](#moderate) |
| --- | --- | --- | --- | --- | --- |
| Bluesky | Public feeds, account sign-in | Text and photos | Like, repost | Text, up to four photos, threads | Mute, block, report |
| Mastodon | Public timeline if allowed by server, browser sign-in | Text and photos | Favorite, boost | Text, photos, polls, threads | Mute, block, report, block server |
| Misskey | Public notes if allowed by server, browser sign-in | Text and photos | Emoji, renote | Text, photos, polls, threads | Mute, block, report, block server |
| Pixelfed | Public photos, browser sign-in | Text and photos | Favorite, boost if allowed by server | Photo required for new posts | Mute, block, report, block server |
| Lemmy | Communities, account sign-in | Comments with text or photos | Vote, downvotes depend on server. Gap in reposts | Title and community required, photos embedded in body | Block, report a post or comment, block server |
| PeerTube | Videos, account sign-in | Text comments, nested discussions and retry | Rate video. Gaps in comment likes and reposts | Video and title required, server needs a channel | Block channel owner, report, block server |
| Loops | Videos, browser sign-in. Server requires sign-in for search | Text comments | Like video or comment. Gap in reposts | Video picker for a Loops-only destination. Video required for a new post | Block on same server, report |
| Nostr | Public notes, public key for reading, signing key for writing | Text | Reaction, repost. Gap in undoing a repost | Text and threads. Gap in photo uploads | Mute list, public report event. Relays decide what to accept |
| Friendica | Public timeline if allowed by server, browser sign-in | Text and photos | Favorite, boost | Text and photos | Mute, block, report, block server where the server supports Mastodon’s API |
| Hubzilla | Public forums, channel name and password for your stream | Text and up to one photo | Gaps in reactions and reposts | Text and up to one photo | Use your hub’s website for account blocks and reports |

Friendica uses the server’s Mastodon-compatible API. Some servers may disable individual features. Hubzilla has no [inbox in Alo-ha](notifications.md), so check your hub’s website for notifications.

## How to check a row

Use a test server and two consenting test accounts. Pick one row, turn off cross-posting and use the same server throughout. Record the app version, platform and server version. Repeat the checks on Android and iPhone. A disabled action in a fork may come from its [build settings](forking.md).

### Read

Browse a public feed before signing in. Open a profile, then use Accounts to connect to that network. Refresh Following, relaunch and confirm the same account is active. If a server restricts anonymous feeds, repeat while signed in. For Nostr, verify a public key can read and cannot send. See [account connections](../core/src/commonMain/kotlin/app/marumaru/features/Sources.kt).

### Reply

Open a post from a feed. Reply with a short unique phrase and, where listed, a small test photo. Open the comment in its thread and reply again. Check the parent and media from the other account. Disconnect while loading the next page, reconnect and retry. Earlier replies should remain in place. See [conversation loading and actions](../core/src/commonMain/kotlin/app/marumaru/features/Social.kt).

#### PeerTube comment check

From a video in the feed, open a top-level comment, then a reply to it. Confirm the replies belong to the selected branch. A server rejection should leave the original comment and a Retry button in place. Retry after restoring access and check that replies appear once.

The [regression cases](../core/src/androidHostTest/kotlin/app/marumaru/PeerTubeDiscussionTest.kt) use video 42 and comment 17. Previously opening that comment loaded the list for video 17. The app now requests the [comment tree](https://docs.joinpeertube.org/api-rest-reference.html#operation/getVideoCommentThread) for video 42 and thread 17. Recent servers may return only the first few children. Opening a comment requests more of its own replies as needed.

### React

Use the reaction in the row from both the feed and the thread. Refresh from the other account, verify the count changes once, then undo where available. Repeat for a repost on a public post. On Misskey choose a different emoji. On Lemmy use a community that permits downvotes. On PeerTube use a video. Check [action handling](../shared/src/commonMain/kotlin/app/marumaru/ui/state/FeedViewModel.kt).

### Publish

Make a new post with the required fields and each listed media type. For a thread add a second part, and for a poll add two choices. Verify the audience, media, text and reply order from the other account. Switch destinations before sending and check the draft retains the caption without dropping attachments. See [composer](../shared/src/commonMain/kotlin/app/marumaru/ui/screens/ComposeScreen.kt) and [length checks](../core/src/commonMain/kotlin/app/marumaru/features/Limits.kt).

### Moderate

Open a test post’s menu. Apply each listed mute or block separately, refresh the feed, confirm the affected author or domain and undo before continuing. Use an isolated test instance to submit a report and check its moderation queue. Never report a real user as a test. On Nostr, use only a local test relay because reporting publishes an event. See [network actions and restrictions](../core/src/commonMain/kotlin/app/marumaru/features/Moderation.kt).

## Other configurations

The public app includes all ten networks above. Forks can choose a subset in [build settings](../config/app.properties). For a private server, use its advertised [capabilities](private-networks.md) and test within that network only.

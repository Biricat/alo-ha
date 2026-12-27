# Notifications on Android and iPhone

Alo-ha reads each signed-in account’s inbox directly. Pull down on Home or open Inbox to check now. With phone notifications enabled, the system can also run checks in the background. A first background check records the newest events so older items do not flood the phone. Later checks apply blocks and mutes and show up to five alerts per account. Inbox can still show more.

## What each network delivers

The table describes the [shared inbox reader](../core/src/commonMain/kotlin/app/marumaru/features/Social.kt) used on both platforms. To check a row, sign in with a test account, trigger the event with a second account, refresh Inbox, and compare the event to the listed request in the server log. Keep authorization headers and request bodies out of logs. The named paths are relative to the signed-in server.

| Network | What to try | How Alo-ha reads it | Limits and fallback |
| --- | --- | --- | --- |
| Mastodon | Mention, reply, boost, favorite, follow or follow request | GET `/api/v1/notifications`, 30 at a time | Older items use `max_id`. [Web Push](https://docs.joinmastodon.org/methods/push/) needs a subscription endpoint. Alo-ha checks the inbox directly. |
| Pixelfed | Tag a photo or like a post | GET `/api/v1/notifications` | Uses the same events and paging as Mastodon when offered. Check the server’s activity page for omitted events. |
| Friendica | Mention, reply or follow | GET `/api/v1/notifications` | Uses the Mastodon-compatible endpoint. Check the server’s activity page if disabled. |
| Bluesky | Like, repost, follow, mention, reply or quote | [listNotifications](https://docs.bsky.app/docs/api/app-bsky-notification-list-notifications), then `app.bsky.feed.getPosts` for subjects | Quotes appear as replies. Check the original thread when a subject is unavailable. |
| Misskey | Reply, mention, quote, renote, reaction or follow request | POST `/api/i/notifications`, 30 at a time | Older items use `untilId`. Quotes appear as mentions. |
| Lemmy | Reply to a comment or mention a person | GET `/api/v3/user/replies` and `/api/v3/user/mention` | Up to 20 each. Use the server inbox for older events. |
| PeerTube | Comment, follow or publish a video on a subscribed channel | GET `/api/v1/users/me/notifications` | Latest 20. Use the video page or server inbox for more. |
| Loops | Follow, like, share, comment or reply | GET `/api/v1/account/notifications` | First page only. Open the original post or server inbox for context. |
| Nostr | Tag the account in a note, repost or reaction | Query configured relays for [events](https://github.com/nostr-protocol/nips/blob/master/01.md) of kinds 1, 6 and 7 with the account’s public key in a p tag | Limit 40 per query. Older queries use `until`. A relay can only return events it has. Check relay selection for missing activity. |
| Hubzilla | Check activity in the web interface | No inbox adapter | Use the server’s notification page. |
| Private network | Reply, like, follow or mention | [Manifest](private-networks.md) must offer `notifications`. GET `/notifications` at its API root | Check the server if the feature is absent. A [configured fork](push.md) can also request wake-ups for its own network. |

## Opening an alert

Tap a reply to open its conversation or a follow to open the profile. Alo-ha checks the receiving account’s latest inbox page before opening anything. If you signed out, the post disappeared, or the event aged off that page, a message tells you the alert is unavailable. Close it to see Inbox. Older alerts from a previous version may also open Inbox directly.

The tap carries a pair of hashes for the account and event. It contains no message, account handle or sign-in token. Android uses a generic lock-screen version when previews are hidden. On iPhone, choose Show Previews in the app’s notification settings.

To check routing, use two test accounts on the same server. Trigger a reply to each, close the app, then open the first alert. Open the second while the first conversation is on screen. Check the author, reply and responding account each time. Repeat after deleting the post and after signing out of one account. Neither alert should open the other account’s conversation.

## While Inbox is open

Inbox checks for updates after 30 seconds. If the newest event stays the same, the next interval grows to one minute and then two. A new event brings the interval back to 30 seconds. Leaving Inbox, covering it with another screen or putting the app in the background stops the timer. On a metered connection with Data Saver enabled, pull down to refresh.

Overlapping requests for the same account and page share one read. A rate limit or service outage pauses that account’s checks for the server’s requested delay, or one minute when the delay is missing.

## When the app is closed

- [Android](../app/src/main/java/app/marumaru/Push.kt) requests network-connected [periodic work](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work) at 15-minute intervals. Power restrictions and connectivity can delay a run.
- [iPhone](../shared/src/iosMain/kotlin/app/marumaru/IosBackground.kt) requests a background refresh with an [earliest start](https://developer.apple.com/documentation/backgroundtasks/bgtaskrequest/earliestbegindate) 15 minutes later. iOS chooses whether and when to run it.
- If background checks or alerts are unavailable, open Inbox and pull to refresh. A server can return fewer events than the page size. A busy inbox can have more new events than one background check reads.

## What leaves the phone

A server receives the account’s authenticated request and any pagination cursor. Bluesky also receives the subject URIs used to fetch posts. Nostr relays see the public keys and event filters being queried. The [background checker](../core/src/commonMain/kotlin/app/marumaru/features/InboxCheck.kt) keeps its cursor on the device and builds the alert there.

In a private fork with faster checks enabled, the phone registers a Firebase installation identifier and platform with the configured private server. The push service carries a wake-up. The app fetches the inbox from that server and applies the same filters. See the [registration and payload contract](push.md).

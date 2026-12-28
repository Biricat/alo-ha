# Privacy policy

Alo-ha has no servers of its own, no Alo-ha account, no analytics and no ads. The developer can receive messages you send to support. When you install through TestFlight, Apple can share beta usage, crash reports and feedback with the developer.

## What stays on your phone

- Your accounts, sign-in tokens, pending browser sign-ins and draft text are encrypted. The Android Keystore or iPhone Keychain protects the keys.
- Your settings, filters, custom feeds, people you follow on this device, and what For you has learned.
- Cached posts, pictures, translations and labels.

Deleting the app removes its local files. Keychain items can remain on an iPhone after deletion. Removing a local account or deleting the app leaves your network accounts and posts on their servers. Back up any Nostr private keys before deleting the app.

## What the app sends, and where

The app talks directly to these services. Each one sees your IP address and what you ask it for, and handles that under its own privacy policy.

- **The servers of the networks you use or browse:** Mastodon, Pixelfed, Misskey, Lemmy, PeerTube, Friendica, Hubzilla, Loops, Bluesky and Nostr relays. What you post goes to them.
- **Public directories and search services,** used to find servers and posts: joinmastodon.org, pixelfed.org, FediDB, the Misskey server list, lemmyverse.net, joinpeertube.org, Sepia Search, FediBuzz, plc.directory.
- **Websites you link to or open:** to show link previews, articles and videos (including YouTube).
- **On-device processing** keeps language detection, translation and image labels on your phone. Android downloads translation models from Mozilla (firefox-settings-attachments.cdn.mozilla.net). On supported iPhones, the app uses installed Apple translation models.
- **GitHub** (Android): once a day the app asks api.github.com whether there is a new version. Nothing about you or your accounts is sent. You can turn this off in Settings, under About.

Alo-ha checks for notifications on your phone. Independently branded private network apps may enable Firebase Cloud Messaging and, on iPhone, Apple Push Notification service. These services use a device registration token to signal new activity. The app retrieves the sender and message directly from your network.

## Private networks

Posts from a private network are only exchanged with that network's own server. They are never federated, listed or shared to other networks.

## Contact

Email [hello@biricat.com](mailto:hello@biricat.com) for support, privacy or safety concerns. [Report a security problem privately](https://github.com/alekoii/alo-ha/security/advisories/new). Please keep personal and sensitive information out of public issues.

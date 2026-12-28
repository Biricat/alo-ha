# Privacy policy

Alo-ha connects directly to independent social networks. You don’t need an Alo-ha account. The app has no analytics or ads. When you install through TestFlight, Apple can share beta usage, crash reports and feedback with the developer.

## What stays on your phone

- Starting with 0.4.1, Alo-ha encrypts saved account credentials, pending browser sign-ins and draft text. Earlier versions could store draft text and pending sign-in details in plain text. The Android Keystore or iPhone Keychain protects the encryption keys.
- Your settings, filters, custom feeds, people you follow on this device, and what For you has learned.
- Cached posts, pictures, translations and labels.

Deleting the app removes its local files. Keychain items can remain on an iPhone after deletion. Removing a local account or deleting the app leaves your network accounts and posts on their servers. Back up any Nostr private keys before signing out or deleting the app. We can’t recover them.

## What the app sends, and where

The app talks directly to these services. Each one sees your IP address and what you ask it for, and handles that under its own privacy policy.

- **The servers of the networks you use or browse:** Mastodon, Pixelfed, Misskey, Lemmy, PeerTube, Friendica, Hubzilla, Loops, Bluesky and Nostr relays. What you post goes to them.
- **Public directories and search services,** used to find servers and posts: joinmastodon.org, pixelfed.org, FediDB, the Misskey server list, lemmyverse.net, joinpeertube.org, Sepia Search, FediBuzz, plc.directory.
- **Websites you link to or open:** to show link previews, articles and videos (including YouTube).
- **On-device processing** keeps language detection, translation and image labels on your phone. Android downloads translation models from Mozilla (firefox-settings-attachments.cdn.mozilla.net). On iOS 26 or later, the app uses installed Apple translation models.
- **GitHub** receives Android update checks. The app checks automatically each day you use it and can retry a failed check. You can check manually or turn off automatic checks in Settings under About. These requests don’t include your network credentials.

Nostr direct messages use NIP-04. Relays can see who communicates and when. Avoid sharing sensitive information through these messages.

Alo-ha checks for notifications on your phone. Independently branded private network apps may enable Firebase Cloud Messaging and, on iPhone, Apple Push Notification service. These services use a device registration token to signal new activity. The app retrieves the sender and message directly from your network.

## Private networks

Posts from a private network stay on that network. Alo-ha doesn’t federate them or share them with other networks. Starting in 0.4.1, it skips automatic link previews in private posts. If you open a link, the destination can see your visit.

## Website and support

[Alo-ha’s website](https://aloha.biricat.com/) is hosted by [Cloudflare](https://www.cloudflare.com/privacypolicy/), which processes connection details such as your IP address. If Android opens a sign-in return link in your browser, Cloudflare may receive a temporary authorization code and a value called state in the address. The secret verifier used to redeem the code goes only to your network’s sign-in server. Keep the return link private.

Email [hello@biricat.com](mailto:hello@biricat.com) for support, privacy or safety concerns. We receive your email address and the information you send us to handle your request. Leave out passwords, sign-in codes, private keys and private posts. [Report a security problem privately](https://github.com/alekoii/alo-ha/security/advisories/new). Please keep personal and sensitive information out of public issues.

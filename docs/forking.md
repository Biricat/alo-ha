# Build your own app on Alo-ha

Fork the repository, add a `brand/` folder with what you want to change, and keep pulling updates from Alo-ha. This
repository never contains a `brand/` folder, so your changes and its updates don't touch the same files.

## 1. Name it

Create `brand/app.properties` with only the lines you change. Everything you can set, and what it does, is in
[config/app.properties](../config/app.properties).

```properties
app.name=Birdhouse
app.id=org.example.birdhouse
app.scheme=birdhouse
app.version=1.0.0
app.versionCode=1
app.repo=example/birdhouse
app.support=

networks=Mastodon, Pixelfed
feature.messages=false

theme.primary=#FF8800
theme.dark.background=#101820
```

A setting with a typo or a wrong value stops the build and says what's wrong. Choose `app.id` with care: it can't
change once people have installed your app.

### What you can set

| Settings | For |
|---|---|
| `app.*` | Name, ID, version, the line on the welcome screen, and the links in Settings > About: website, contact, privacy policy, terms, bug reports, support. |
| `networks`, `server.*` | Which public networks the app has, and the server each is read from before people sign in. |
| `private.*`, `feature.privateNetworks` | Your own private network, and whether people can add others. |
| `feature.*` | Discover, For you, custom feeds, following without an account, messages, notifications, translation, topics, picture checks, YouTube, update checks. |
| `start.*` | How a new install starts: theme, autoplay, translation, on-device checks, the feeds offered in setup. |
| `theme.*` | Colors. |

### Some whole apps

**Without the fediverse:** only Bluesky and Nostr. Links to other networks open in the browser.

```properties
networks=Bluesky, Nostr
```

**One Mastodon server's app:** read before signing in, and first when picking a server.

```properties
networks=Mastodon
server.mastodon=social.example
feature.privateNetworks=false
```

**Only your own private network:** people open the app, tap Sign in, and see your network's name with nothing to type.
Everything that needs public networks goes: Discover, For you, All, custom feeds and following without an account.

```properties
networks=
private.server=friends.example
private.name=Friends
feature.privateNetworks=false
```

Add `private.signUp=false` if accounts are made elsewhere: the app then only offers signing in.

`private.server` is your backend's address. It has to serve the description and API in
[private-networks.md](private-networks.md), over https. If the API is at another address, the description says where.

## 2. Give it your look

| File | What it changes |
|---|---|
| `brand/icon.png` | The app icon on Android and iPhone. Square, 1024 pixels or more, no transparency. |
| `brand/icons/<Name>.svg` | One icon in the app, such as `Home.svg` and `HomeBold.svg`. The names are in [Icons.kt](../shared/src/commonMain/kotlin/app/marumaru/ui/theme/Icons.kt). Use a square `viewBox`, paths and circles. Icons take the theme's color; opacity is kept. |
| `brand/icons/Mark.svg` | Your logo on the welcome screen, which is black. In one color it takes the theme's; in more it keeps its own. |
| `brand/android/res/` | Any Android resource, replacing the app's file of the same name. |

Colors come from `theme.*` in `brand/app.properties`. The welcome screens stay black.

## 3. Build it

- **Android:** `native/bergamot/build.sh` once (not needed with `feature.translation=false`), then `./gradlew assembleDebug`.
- **iPhone:** `iosApp/generate.sh`, then open `iosApp/Aloha.xcworkspace` and choose your team under Signing. Run the
  script again after changing a setting.

"Aloha" and `app.marumaru` in file and package names are internal. Leave them: renaming them makes every update conflict.

## 4. Pull updates from Alo-ha

On GitHub, press **Sync fork** on your repository's page. Or from a terminal:

```
git remote add upstream https://github.com/alekoii/alo-ha.git   # once
git fetch upstream
git merge upstream/main
```

New settings arrive with Alo-ha's defaults, so read what changed in `config/app.properties` after an update.

To keep merges easy, put your own features in new files and touch existing ones as little as you can. If you need a
setting that isn't there, a pull request adding it helps every fork.

### Keep it private

GitHub can't make a fork of a public repository private. Use a repository of your own instead: make an empty private one,
then

```
git clone https://github.com/alekoii/alo-ha.git my-app && cd my-app
git remote rename origin upstream
git remote add origin https://github.com/you/my-app.git
git push -u origin main
```

Updates come with the same `git fetch upstream && git merge upstream/main`; only the **Sync fork** button is missing. Leave
`app.repo` empty, or people get links they can't open.

## 5. Before you release

- Write your own README, privacy policy and terms, and the store texts in `fastlane/`. They describe Alo-ha.
- Use your own signing key, always the same one: phones refuse an update signed with another. Pushing a tag such as
  `v1.0.0` makes a signed draft release, with `brand/changelogs/<app.versionCode>.txt` as its notes, once your repository
  has these secrets (Settings > Secrets and variables > Actions):

  | Secret | What it is |
  |---|---|
  | `KEYSTORE` | Your key file in base64: `base64 -i my.jks`. A `.jks` or `.p12` both work. |
  | `KEYSTORE_PASSWORD` | Its password. |
  | `KEY_ALIAS` | The key's name in it. |
  | `KEY_PASSWORD` | The key's own password, if it differs. |
- Keep the [license](../LICENSE): Apache 2.0 lets you change and sell the app, and asks you to keep its notices.
- Use your own name and app icon, so people can tell your app from Alo-ha.

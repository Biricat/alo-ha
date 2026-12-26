# Build your own app on Alo-ha

Take a copy of the repository, add a `brand/` folder with what you want to change, and keep pulling updates from Alo-ha.
This repository never contains a `brand/` folder, so your changes and its updates don't touch the same files.

1. [Get your copy](#1-get-your-copy), public or private
2. [Name it](#2-name-it) and choose its networks and features
3. [Give it your look](#3-give-it-your-look)
4. [Build it](#4-build-it)
5. [Pull updates from Alo-ha](#5-pull-updates-from-alo-ha)
6. [Before you release](#6-before-you-release)

Working with an AI agent? [AGENTS.md](../AGENTS.md) tells it how to do this with you.

## 1. Get your copy

| | Public fork | Private copy |
|---|---|---|
| Who sees your code, icons and settings | Everyone | People you invite |
| Updates from Alo-ha | **Sync fork** button, or `git merge` | `git merge` |
| Builds on GitHub | Free | Your plan's minutes. The costly checks are left out. |

GitHub can't make a fork of a public repository private, now or later, so choose before you add anything of yours. What was
pushed to a public fork can stay reachable after you delete it.

**Public:** press **Fork** on [Alo-ha's page](https://github.com/alekoii/alo-ha), then

```
git clone https://github.com/you/alo-ha.git my-app && cd my-app
git remote add upstream https://github.com/alekoii/alo-ha.git
```

**Private:** make a new, empty, private repository on GitHub, then

```
git clone https://github.com/alekoii/alo-ha.git my-app && cd my-app
git remote rename origin upstream
git remote set-url --push upstream no-pushing-to-alo-ha
git remote add origin https://github.com/you/my-app.git
git push -u origin main
```

The third line makes sure your private work can't go to Alo-ha by mistake. In a private copy leave `app.repo` empty, or
people get links they can't open.

## 2. Name it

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

## 3. Give it your look

| File | What it changes |
|---|---|
| `brand/icon.png` | The app icon on Android and iPhone. Square, 1024 pixels or more, no transparency. |
| `brand/icons/<Name>.svg` | One icon in the app, such as `Home.svg` and `HomeBold.svg`. The names are in [Icons.kt](../shared/src/commonMain/kotlin/app/marumaru/ui/theme/Icons.kt). Use a square `viewBox`, paths and circles. Icons take the theme's color; opacity is kept. |
| `brand/icons/Mark.svg` | Your logo on the welcome screen, which is black. In one color it takes the theme's; in more it keeps its own. |
| `brand/android/res/` | Any Android resource, replacing the app's file of the same name. |

Colors come from `theme.*` in `brand/app.properties`. The welcome screens stay black.

## 4. Build it

- **Android, to try it:** `native/bergamot/build.sh` once, for translation and language detection, then
  `./gradlew assembleDebug`.
- **Android, to give to people or put on Google Play:** signed with your key, on GitHub or on your computer. See
  [signing.md](signing.md).
- **iPhone:** `iosApp/generate.sh`, then open `iosApp/Aloha.xcworkspace` and choose your team under Signing. Run the
  script again after changing a setting.

"Aloha" and `app.marumaru` in file and package names are internal. Leave them: renaming them makes every update conflict.

## 5. Pull updates from Alo-ha

```
git fetch upstream
git merge upstream/main
git push
```

On a public fork, the **Sync fork** button does the same. New settings arrive with Alo-ha's defaults, so read what changed in
`config/app.properties` after an update.

**To hear about updates,** turn on **Actions > Alo-ha updates**. Once a week it opens an issue in your repository listing what's
new, and closes it when you've merged.

**To keep merges easy,** put your own features in new files and touch existing ones as little as you can. If you need a
setting that isn't there, a pull request adding it helps every fork.

## 6. Before you release

- Write your own README, privacy policy and terms, and the store texts in `fastlane/`. They describe Alo-ha.
- Use your own signing key, always the same one ([signing.md](signing.md)).
- Keep the [license](../LICENSE): Apache 2.0 lets you change and sell the app, in public or in private, and asks you to keep
  its notices.
- Use your own name and app icon, so people can tell your app from Alo-ha.

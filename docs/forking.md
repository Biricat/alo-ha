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

Try [Cove, a one-server example](../examples/cove/README.md), before creating a fork. Its server is fictional. You can build the sample without editing the app.

## 1. Get your copy

| | Public fork | Private copy |
|---|---|---|
| Who sees your code, icons and settings | Everyone | People you invite |
| Updates from Alo-ha | **Sync fork** button, or `git merge` | `git merge` |
| Builds on GitHub | Free | Your plan's minutes. The costly checks are left out. |

GitHub can't make a fork of a public repository private, now or later, so choose before you add anything of yours. What was
pushed to a public fork can stay reachable after you delete it.

**Public:** press **Fork** on [Alo-ha's page](https://github.com/Biricat/alo-ha), then

```
git clone https://github.com/you/alo-ha.git my-app && cd my-app
git remote add upstream https://github.com/Biricat/alo-ha.git
```

**Private:** make a new, empty, private repository on GitHub, then

```
git clone https://github.com/Biricat/alo-ha.git my-app && cd my-app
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
| `brand/icons/Mark.svg` | Your logo on the black welcome screen and in the Home header. A single color follows the theme. A multicolor logo keeps its colors. |
| `brand/refresh/Refresh.kt` | Your pull-to-refresh animation. Without it, the app gently moves your `Mark.svg`. Without either file, it uses the blue flower. |
| `brand/android/res/drawable/ic_notification.xml` | Your Android notification icon. Without this file, Android uses [Alo-ha’s flower](../app/src/main/res/drawable/ic_notification.xml). |
| `brand/android/res/` | Any Android resource, replacing the app's file of the same name. |

**Preview your assets.** With JDK 17, run the following from the repository root.

```sh
java tools/BrandPreview.java brand /tmp/preview.html
```

Open the output locally. Replace `brand` with `examples/cove` to try the sample. The preview checks a complete set of overrides. Missing files are reported even when a normal build would inherit Alo-ha’s artwork. It checks the PNG dimensions and opacity, the SVG viewBox and the drawable viewport, paths and fill. Inspect the dotted safe area, light and dark tints and the small notification silhouette. These are approximate masks and static marks. Check the real splash, animation and icon on a device before release.

**Android notifications.** Keep the editable artwork in `brand/media/ic_notification.svg`. Use a single silhouette with
transparent cutouts on a 24 × 24 canvas. Import the SVG in Android Studio as a vector drawable, then save the 24 dp
XML to `brand/android/res/drawable/ic_notification.xml`. The build reads the XML. Commit both files together.
Android tints this icon in the status bar and may use the launcher icon in the notification shade. The Inbox tab
uses `brand/icons/Notification.svg` and `NotificationBold.svg` independently.

Colors come from `theme.*` in `brand/app.properties`. The welcome screens stay black.

To make an animation, copy [Logo.kt](../shared/src/refresh/Logo.kt) to `brand/refresh/Refresh.kt`.
Keep its package, `REFRESH_ROUND` (milliseconds per loop) and `RefreshMark` signature. Draw in the supplied modifier.
Read `pull()` while drawing for the drag distance (1 at release threshold, sometimes higher), and `round()` for the
loop from 0 to 1 while refreshing. Match the resting logo at zero pull. For reduced motion, the app supplies
a full pull and holds the loop at zero. [Flower.kt](../shared/src/refresh/Flower.kt) shows how to draw in a 100-unit square.

## 4. Build it

**Without installing anything:** let GitHub do it. See [signing.md](signing.md#2-build-on-github).

**Android, on your computer** (Mac or Linux; on Windows, inside WSL):

1. Install [Android Studio](https://developer.android.com/studio), and JDK 17.
2. In Android Studio, **Settings > Languages & Frameworks > Android SDK > SDK Tools**: tick **NDK (Side by side)** and
   **CMake**. The first build fetches the rest of the SDK by itself.
3. Tell the terminal where the SDK is. Android Studio shows the path at the top of that same page:

   ```
   export ANDROID_HOME=~/Library/Android/sdk     # on Linux: ~/Android/Sdk
   ```

4. Build translation and language detection, once. It compiles a lot, so give it a while. Name your phone's kind to build only
   that one; nearly all are `arm64-v8a`. If you skip this step, the app works but can't translate or detect languages.

   ```
   export CMAKE_POLICY_VERSION_MINIMUM=3.5       # for CMake 4
   native/bergamot/build.sh arm64-v8a
   ```

5. Turn on USB debugging on your phone, plug it in, and:

   ```
   ./gradlew :app:installDebug
   ```

For files to give to people or put on Google Play, build all kinds in step 4 (no name after `build.sh`) and sign them:
[signing.md](signing.md#3-or-build-on-your-computer).

**iPhone, on a Mac** with Xcode and JDK 17:

1. `brew install xcodegen cocoapods`
2. `iosApp/generate.sh`. Run it again after changing a setting.
3. Open `iosApp/Aloha.xcworkspace`, choose your team under **Signing & Capabilities**, pick your iPhone and press Run. A free
   Apple account works for your own phone, for a week at a time.

"Aloha" and `app.marumaru` in file and package names are internal. Leave them: renaming them makes every update conflict.

## 5. Pull updates from Alo-ha

Start with a clean working tree and a commit containing your own `brand/` files. Keep a record of your application ID, scheme, server and network list. Use a review branch so you can compare the result before publishing.

```sh
git switch -c update-alo-ha
before=$(git rev-parse HEAD)
git fetch upstream
git diff "$before" upstream/main -- config/app.properties
git merge upstream/main
git diff --exit-code "$before" HEAD -- brand/
git diff --name-status upstream/main HEAD
```

In a configuration-only fork, the first comparison after merging should be empty and the second should show only your own files. Review other intentional changes separately. Never resolve a conflict by replacing your whole settings file with upstream defaults.

Run `./gradlew :core:brandCode`. An unknown setting can indicate a rename. Read the removed setting and its replacement in the upstream diff, check what the new value means, then move your override to the new key in `brand/app.properties`. If a setting was removed without a replacement, check the resulting behavior before dropping the old line. New settings inherit the upstream default.

```sh
for key in app.name app.id app.scheme networks private.server; do
  printf '%s  ' "$key"
  config/get.sh "$key"
done
./gradlew :app:assembleDebug :core:testAndroidHostTest --tests app.marumaru.ForkTest
BRAND_FOLDER=none ./gradlew :core:testAndroidHostTest :shared:testAndroidHostTest :app:assembleDebug
```

Inspect the branded APK before the default build reuses its output path. Regenerate the iPhone project in the fork and use the [release checklist](ios-release.md). Verify sign-in choices, app links, launcher and alert marks. Merge the review branch into your fork after its checks pass.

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

## Android updates after a repository rename

For public GitHub releases, set `app.repo` to your own `owner/name`. To keep update checks working through renames, set `app.repoId` to the numeric ID from `gh api repos/OWNER/REPO --jq .id`. The ID is optional and defaults to empty in forks. Leave `app.repo` empty and set `feature.updates=false` to turn off update checks for a private app.

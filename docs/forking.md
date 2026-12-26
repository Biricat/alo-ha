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

## 2. Give it your look

| File | What it changes |
|---|---|
| `brand/icon.png` | The app icon on Android and iPhone. Square, 1024 pixels or more, no transparency. |
| `brand/icons/<Name>.svg` | One icon in the app, such as `Home.svg` and `HomeBold.svg`. The names are in [Icons.kt](../shared/src/commonMain/kotlin/app/marumaru/ui/theme/Icons.kt). Use a square `viewBox`, paths and circles. Icons take the theme's color; opacity is kept. |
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

## 5. Before you release

- Write your own README, privacy policy and terms, and the store texts in `fastlane/`. They describe Alo-ha.
- Use your own signing key. Pushing a tag such as `v1.0.0` makes a signed draft release once your repository has the
  secrets `HIROBA_KEYSTORE` (your key file in base64, with the alias `hiroba`) and `HIROBA_KEYSTORE_PASSWORD`.
- Keep the [license](../LICENSE): Apache 2.0 lets you change and sell the app, and asks you to keep its notices.
- Use your own name and app icon, so people can tell your app from Alo-ha.

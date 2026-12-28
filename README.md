# Alo-ha

Alo-ha brings your social networks together in one feed on **Android and iOS**. Browse public posts without an account, or sign in to read and post on Bluesky, Mastodon, Misskey, Pixelfed, Lemmy, PeerTube, Loops, Nostr, Friendica and Hubzilla.

[Website](https://aloha.biricat.com/) · [Support](https://aloha.biricat.com/support/) · [Privacy](https://aloha.biricat.com/privacy/) · [Terms](https://aloha.biricat.com/terms/)

Compare [features and limits by network](docs/networks.md). See what’s planned for Alo-ha on the [public roadmap](https://github.com/users/Biricat/projects/1/views/2).

| Timeline | Gallery | Compact | Shorts |
| --- | --- | --- | --- |
| ![Timeline shows posts with inline media and replies](docs/screenshots/ios/timeline.png) | ![Gallery puts photos first](docs/screenshots/ios/gallery.png) | ![Compact fits more posts on screen](docs/screenshots/ios/compact.png) | ![Shorts shows one vertical video at a time](docs/screenshots/ios/shorts.png) |

Long-press **Home** and choose **Display** to change the layout or how media appears in your feed.

<details>
<summary>See Grid, Cards, Video and display options</summary>

| Grid | Cards | Video | Display |
| --- | --- | --- | --- |
| ![Grid shows three photos per row](docs/screenshots/ios/grid.png) | ![Each card pairs a short post preview with its thumbnail](docs/screenshots/ios/cards.png) | ![Video shows wide previews from video posts](docs/screenshots/ios/video.png) | ![Display settings for layout and media](docs/screenshots/ios/display.png) |

| Thumbnails | Hidden | Dark | Black |
| --- | --- | --- | --- |
| ![Posts with small thumbnails beside the text](docs/screenshots/ios/thumbnails.png) | ![Posts with media hidden](docs/screenshots/ios/hidden.png) | ![Timeline in dark mode](docs/screenshots/ios/dark.png) | ![Timeline on a black background](docs/screenshots/ios/black.png) |

</details>

<sub>Captured on an iPhone XR with fictional posts. Photos and video previews use images from <a href="https://unsplash.com/">Unsplash</a>.</sub>

## Install

### Android

Download an APK from [Releases](https://github.com/Biricat/alo-ha/releases) or [build the Android app](#build-for-android). Most phones use `arm64-v8a`. Alo-ha requires Android 8.0 or later. Translation needs a 64-bit device.

**Moving from 0.4.0 or earlier?** Version 0.4.1 installs as a separate app. Your accounts, drafts and settings won’t transfer automatically. Before removing the old app, back up any Nostr private keys, copy drafts you want to keep and make sure you can sign in to the new app.

**Already on 0.4.1?** Install [0.4.2 or later](https://github.com/Biricat/alo-ha/releases/latest) over your current app once. Version 0.4.1 cannot find updates after the GitHub account rename. No uninstall is needed.

Alo-ha checks for updates once a day under Settings → About. You can also track [Alo-ha on GitHub](https://github.com/Biricat/alo-ha) with [Obtainium](https://github.com/ImranR98/Obtainium). If you tracked the old app, add the new installation separately.

### iPhone

Check the [Alo-ha website](https://aloha.biricat.com/) for TestFlight availability or [build and sign the app in Xcode](#build-for-ios). Alo-ha requires iOS 18.5 or later. Translation requires iOS 26 or later and both languages installed on your iPhone.

## Build for Android

Requires JDK 17 and the Android SDK. For tool versions and first launch, see [Android setup](CONTRIBUTING.md#android).

```
./gradlew assembleDebug
```

For a signed build, to install or for Google Play, see [Sign and publish](docs/signing.md).

Translation (Mozilla's Bergamot) and language detection (fastText) are native libraries, built from source and not kept in the repository. Before the first Android build, with the Android NDK and CMake from the SDK installed, run `native/bergamot/build.sh`; it puts them in `app/src/main/jniLibs`. Without them the app builds and runs, but can't translate or detect languages.

## Build for iOS

On a Mac, install Xcode, XcodeGen, CocoaPods and JDK 17. Set `JAVA_HOME` to your JDK 17 installation. From the repository root, run

```sh
iosApp/generate.sh
open iosApp/Aloha.xcworkspace
```

Select the **Aloha** target in Xcode. Under **Signing & Capabilities**, choose your development team. Select your iPhone as the run destination and press **Run**.

For a release build, follow the [iPhone archive and device checklist](docs/ios-release.md).

## Docs

- [Notifications by network](docs/notifications.md) covers inbox events, background checks and privacy.
- [Private networks](docs/private-networks.md): run your own network and use it from Alo-ha.
- [Build your own app on Alo-ha](docs/forking.md): your name, icons, colors, networks and features, with updates from here. In public or in private.
- [Sign and publish the Android app](docs/signing.md): your key, APKs, and the bundle for Google Play.
- [AGENTS.md](AGENTS.md): for AI agents working on Alo-ha or on an app built from it.
- [Privacy policy](PRIVACY.md)
- [Terms](TERMS.md)

## Contributing

[Start with a clean checkout and make your first change](CONTRIBUTING.md).

[Translate Alo-ha](docs/translating.md) for Android and iPhone.

Report bugs in [Issues](https://github.com/Biricat/alo-ha/issues). See the [Code of Conduct](CODE_OF_CONDUCT.md).

## License

[Apache 2.0](LICENSE)

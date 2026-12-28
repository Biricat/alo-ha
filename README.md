# Alo-ha

Alo-ha is a social app for **Android and iOS**. Read and post on Bluesky, Mastodon, Misskey, Pixelfed, Lemmy, PeerTube, Loops and Nostr in one place. Sign in to any of them or browse without an account.

[Website](https://aloha.biricat.com/) · [Support](https://aloha.biricat.com/support/) · [Privacy](https://aloha.biricat.com/privacy/) · [Terms](https://aloha.biricat.com/terms/)

Compare [features and limits by network](docs/networks.md). See what’s planned for Alo-ha on the [public roadmap](https://github.com/users/alekoii/projects/1/views/2).

| Timeline | Grid | Compact | Shorts |
| --- | --- | --- | --- |
| ![Timeline shows posts with inline media and replies](docs/screenshots/ios/timeline.png) | ![Grid shows three photos per row](docs/screenshots/ios/grid.png) | ![Compact fits more posts on screen](docs/screenshots/ios/compact.png) | ![Shorts shows one vertical video at a time](docs/screenshots/ios/shorts.png) |

Long-press **Home** and choose **Display** to change the layout or how media appears in your feed.

<details>
<summary>See Gallery, Cards, Video and display options</summary>

| Gallery | Cards | Video | Display |
| --- | --- | --- | --- |
| ![Gallery puts photos first](docs/screenshots/ios/gallery.png) | ![Each card pairs a short post preview with its thumbnail](docs/screenshots/ios/cards.png) | ![Video shows wide previews from video posts](docs/screenshots/ios/video.png) | ![Display settings for layout and media](docs/screenshots/ios/display.png) |

| Thumbnails | Hidden | Dark | Black |
| --- | --- | --- | --- |
| ![Posts with small thumbnails beside the text](docs/screenshots/ios/thumbnails.png) | ![Posts with media hidden](docs/screenshots/ios/hidden.png) | ![Timeline in dark mode](docs/screenshots/ios/dark.png) | ![Timeline on a black background](docs/screenshots/ios/black.png) |

</details>

<sub>Captured on an iPhone XR with fictional posts. Photos and video previews use images from <a href="https://unsplash.com/">Unsplash</a>.</sub>

## Install

### Android

Check [Releases](https://github.com/alekoii/alo-ha/releases) for APKs. Most phones use `arm64-v8a`. If there are no published releases yet, you can [build the Android app](#build-for-android).

Alo-ha looks for a new version once a day and shows it in Settings, under About. To have updates installed for you, add `https://github.com/alekoii/alo-ha` to [Obtainium](https://github.com/ImranR98/Obtainium).

Requires Android 8.0 or later. Translation needs a 64-bit phone.

### iPhone

To install Alo-ha on an iPhone running iOS 18.5 or later, [build and sign the app in Xcode](#build-for-ios).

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

Report bugs in [Issues](https://github.com/alekoii/alo-ha/issues). See the [Code of Conduct](CODE_OF_CONDUCT.md).

## License

[Apache 2.0](LICENSE)

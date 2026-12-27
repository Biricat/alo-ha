# Alo-ha

An Android app for reading and posting on Bluesky, Mastodon, Misskey, Pixelfed, Lemmy, PeerTube, Loops and Nostr from one place. You can sign in to any of them, or browse without an account.

See what’s planned for Alo-ha on the [public roadmap](https://github.com/users/alekoii/projects/1/views/2).

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1_welcome.png" width="19%" alt="Welcome screen with the networks Alo-ha supports">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2_for_you.png" width="19%" alt="Picking topics for the For you feed">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3_hide.png" width="19%" alt="Choosing what to hide">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4_topics.png" width="19%" alt="Filters for topics and emotions">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5_appearance.png" width="19%" alt="Appearance settings">
</p>

## Install

Download the APK for your phone from [Releases](https://github.com/alekoii/alo-ha/releases). Most phones need `arm64-v8a`.

Alo-ha looks for a new version once a day and shows it in Settings, under About. To have updates installed for you, add `https://github.com/alekoii/alo-ha` to [Obtainium](https://github.com/ImranR98/Obtainium).

Requires Android 8.0 or later. Translation needs a 64-bit phone. No Google Play Services needed.

## Build

Requires JDK 17 and the Android SDK.

```
./gradlew assembleDebug
```

For a signed build, to install or for Google Play, see [Sign and publish](docs/signing.md).

Translation (Mozilla's Bergamot) and language detection (fastText) are native libraries, built from source and not kept in the repository. Before the first Android build, with the Android NDK and CMake from the SDK installed, run `native/bergamot/build.sh`; it puts them in `app/src/main/jniLibs`. Without them the app builds and runs, but can't translate or detect languages.

## Docs

- [Private networks](docs/private-networks.md): run your own network and use it from Alo-ha.
- [Build your own app on Alo-ha](docs/forking.md): your name, icons, colors, networks and features, with updates from here. In public or in private.
- [Sign and publish the Android app](docs/signing.md): your key, APKs, and the bundle for Google Play.
- [AGENTS.md](AGENTS.md): for AI agents working on Alo-ha or on an app built from it.
- [Privacy policy](PRIVACY.md)
- [Terms](TERMS.md)

## Contributing

Report bugs in [Issues](https://github.com/alekoii/alo-ha/issues). See the [Code of Conduct](CODE_OF_CONDUCT.md).

## License

[Apache 2.0](LICENSE)

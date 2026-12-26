# Hiroba

An Android app for reading and posting on Bluesky, Mastodon, Misskey, Pixelfed, Lemmy, PeerTube, Loops and Nostr from one place. You can sign in to any of them, or browse without an account.

## Install

Download the APK for your phone from [Releases](https://github.com/alekoii/hiroba/releases). Most phones need `arm64-v8a`.

Hiroba looks for a new version once a day and shows it in Settings, under About. To have updates installed for you, add `https://github.com/alekoii/hiroba` to [Obtainium](https://github.com/ImranR98/Obtainium).

Requires Android 8.0 or later. Translation needs a 64-bit phone. No Google Play Services needed.

## Build

Requires JDK 17 and the Android SDK.

```
./gradlew assembleDebug
```

A release build is signed with the key named in `keystore.properties`, which isn't in the repository.

Translation (Mozilla's Bergamot) and language detection (fastText) are native libraries, built from source and not kept in the repository. Before the first Android build, with the Android NDK and CMake from the SDK installed, run `native/bergamot/build.sh`; it puts them in `app/src/main/jniLibs`. Without them the app builds and runs, but can't translate or detect languages.

## Docs

- [Private networks](docs/private-networks.md): run your own network and use it from Hiroba.
- [Privacy policy](PRIVACY.md)
- [Terms](TERMS.md)

## Contributing

Report bugs in [Issues](https://github.com/alekoii/hiroba/issues). See the [Code of Conduct](CODE_OF_CONDUCT.md).

## License

[Apache 2.0](LICENSE)

# MaruMaru

An Android app for reading and posting on Bluesky, Mastodon, Misskey, Pixelfed, Lemmy, PeerTube and Nostr from one place. You can sign in to any of them, or browse without an account.

## Install

- **F-Droid:** add the repository `https://2d2cat.gitlab.io/marumaru/repo` in an F-Droid client.
- **APK:** download it from [Releases](https://gitlab.com/2d2cat/marumaru/-/releases), or track that page with Obtainium.

Requires Android 8.0 or later. Translation, language detection and image labels need Google Play Services.

## Build

Requires JDK 17 and the Android SDK.

```
./gradlew assembleDebug
```

A release build is signed with the key named in `keystore.properties`, which isn't in the repository.

## Docs

- [Private networks](docs/private-networks.md): run your own network and use it from MaruMaru.
- [Privacy policy](PRIVACY.md)
- [Terms](TERMS.md)

## Contributing

Report bugs in [Issues](https://gitlab.com/2d2cat/marumaru/-/issues). See the [Code of Conduct](CODE_OF_CONDUCT.md).

## License

[Apache 2.0](LICENSE)

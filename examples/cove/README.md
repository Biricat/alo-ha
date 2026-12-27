# Cove

Cove is a fictional, invite-only community. It has one private server, no public networks, no open registration and no Firebase dependency. The example domain has no live sign-in service.

From the repository root, with JDK 17 and the [Android tools](../../docs/forking.md#4-build-it) installed, run

```sh
java tools/BrandPreview.java examples/cove /tmp/cove.html
BRAND_FOLDER=examples/cove ./gradlew :core:brandCode :app:assembleDebug :core:testAndroidHostTest --tests app.marumaru.ForkTest
```

Open the HTML file locally. Check the horizon mark inside both masks, the black welcome screen, the light and dark headers and the monochrome Android notification silhouette. The dotted circle shows the middle two thirds of the adaptive icon. Inspect the edges visually before publishing.

The APKs appear under `app/build/outputs/apk/debug/`. Check the application ID `org.example.cove`, launcher label `Cove` and the absence of public sign-in choices. Rebuild with `BRAND_FOLDER=none ./gradlew :app:assembleDebug` to restore the default APKs at that path. Neither command edits shared source or the default settings.

## Make a community app

In your own fork, start with an absent `brand/` folder. Copy the example with `cp -R examples/cove brand`. Replace the fictional identity, URL scheme, server, artwork and contact information. Use [the private network contract](../../docs/private-networks.md). Keep credentials out of these files. iPhone project generation reads artwork from `brand/` directly, so use the copied folder for iPhone builds.

- [app.properties](app.properties) contains the settings. With no public networks and no option to add other servers, `private.server` is required. Check with `./gradlew :core:brandCode`.
- [media/launcher.svg](media/launcher.svg) is the source for the opaque 1024 px launcher PNG.
- [icons/Mark.svg](icons/Mark.svg) supplies the welcome mark, header and default refresh animation.
- [media/ic_notification.svg](media/ic_notification.svg) is the editable silhouette. Android uses [the vector drawable](android/res/drawable/ic_notification.xml).

See the [upgrade checklist](../../docs/forking.md#5-pull-updates-from-alo-ha) before pulling the next release.

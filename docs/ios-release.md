# Preparing an iPhone release

Start with a clean checkout of the commit you intend to ship. Use macOS with Xcode and the iOS SDK, XcodeGen, CocoaPods and JDK 17. Set `JAVA_HOME` and select the intended Xcode installation. The deployment target is iOS 18.5.

## Check the version and identity

Read `app.id`, `app.version` and `app.versionCode` in `config/app.properties`. A private app can override them in its own `brand/app.properties`. Use a new build number for each upload and coordinate it with Android. The generator writes these values to the Xcode project. Regenerate after changing them.

A fork with `push.provider=fcm` also needs its own matching `iosApp/GoogleService-Info.plist` before generation. Supply it through the fork's private configuration. On GitHub the workflow uses the secret `FCM_IOS_CLIENT_PLIST`. Keep signing keys, profiles and server credentials outside the checkout.

## Verify an unsigned archive

From the repository root, run the following in a fresh shell.

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 17)"
iosApp/generate.sh
cd iosApp
archive="$(mktemp -d)/Aloha.xcarchive"
xcodebuild -workspace Aloha.xcworkspace -scheme Aloha -configuration Release \
  -sdk iphoneos -destination 'generic/platform=iOS' -derivedDataPath build \
  -archivePath "$archive" CODE_SIGNING_ALLOWED=NO archive
echo "$archive"
```

The [iPhone workflow](../.github/workflows/ios.yml) does this on a hosted Mac and checks the archived app's bundle ID, version, build number, arm64 executable, models and classifier data. Check the run summary for the exact commit. Private repositories can start the workflow manually. The downloadable project files are for build inspection. Installing or distributing the app requires a signed build.

## Sign and test

Open `iosApp/Aloha.xcworkspace` and select the Aloha target. In Signing & Capabilities, select the team with access to the bundle ID. Check that the profile covers the app's entitlements, including push where enabled. Follow Apple's [distribution preparation guide](https://developer.apple.com/documentation/xcode/preparing-your-app-for-distribution) to configure signing. Choose a physical iOS destination, use Product → Archive, then [validate and distribute the signed archive](https://developer.apple.com/documentation/xcode/distributing-your-app-for-beta-testing-and-releases) through Organizer for internal testing.

Record the commit, workflow run, version and build, phone model, iOS version and result of each check in the release PR. Use a test account on a server where you have permission to post.

- Launch from a fresh install. Check the app name and icon.
- Sign in and confirm that the browser returns to the intended account.
- Open the feed, refresh, open a thread, go offline and retry after reconnecting.
- Open a photo and play a video. Check audio after backgrounding and returning.
- Start a post, background the app and restore the draft. Confirm its audience, publish once, check the result and remove the test post.
- Sign out, relaunch and check that the previous account's drafts and private content are inaccessible.

List failures and any untested steps as release blockers. A successful unsigned archive only covers the build checks above.

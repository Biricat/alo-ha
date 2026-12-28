# Contributing to Alo-ha

Pick a small, open item from the [roadmap](https://github.com/users/Biricat/projects/1/views/2). Check the linked issue, its acceptance criteria and any open pull requests. If the scope is unclear, describe one reproducible case before changing shared behavior.

## Start from a clean checkout

Fork the repository on GitHub. Replace YOUR-LOGIN below with your username. Use JDK 17, Git and the checked-in Gradle wrapper. The first build needs internet access for dependencies.

```sh
git clone https://github.com/YOUR-LOGIN/alo-ha.git
cd alo-ha
git remote add upstream https://github.com/Biricat/alo-ha.git
git switch -c fix/inbox-label
java -version
```

Keep Alo-ha's default configuration when contributing upstream. For a separate community app, follow [the fork guide](docs/forking.md).

### Android

Install Android Studio and its SDK command-line tools. Set `ANDROID_HOME` to the SDK location shown in Android Studio. The usual paths are `$HOME/Library/Android/sdk` on macOS and `$HOME/Android/Sdk` on Linux. With the command-line tools on your PATH, run

```sh
sdkmanager "platform-tools" "platforms;android-37.2" "build-tools;37.0.0"
./gradlew :core:brandCode
./gradlew :app:assembleDebug
```

To run, open the repository in Android Studio, select **app** and a phone running Android 8 or later, then press **Run**. Alternatively, with one USB debugging device connected, run

```sh
adb devices
abi=$(adb shell getprop ro.product.cpu.abi | tr -d '\r')
adb install -r "app/build/outputs/apk/debug/app-$abi-debug.apk"
adb shell am start -n com.biricat.aloha/app.marumaru.MainActivity
```

Use a test device or a separate user profile. If an existing installation has a different signature, avoid uninstalling it and losing its data. A fresh launch should offer sign-in and browsing. No account is needed to check this screen.

**Optional offline language features.** A normal debug build opens without the native libraries. To enable language detection and translation, install the NDK and CMake through the SDK manager. The [native build](native/bergamot/build.sh) also needs Git and network access. For an arm64 phone, run

```sh
native/bergamot/build.sh arm64-v8a
./gradlew :app:assembleDebug
unzip -l app/build/outputs/apk/debug/app-arm64-v8a-debug.apk | grep libmarumaru_
```

Look for `libmarumaru_lid.so` and `libmarumaru_bergamot.so`. Reinstall and open a foreign-language public post. Check that its language is identified and that Translate offers the appropriate language pair. The first translation may download a model. Check for load failures with `adb logcat -d -s Alo-ha:W`. Translation requires a 64-bit build.

### iPhone

On macOS, install Xcode, XcodeGen, CocoaPods and JDK 17. Open Xcode once to complete setup. From the repository root, run

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 17)"
xcodebuild -version
xcodegen --version
pod --version
iosApp/generate.sh
open iosApp/Aloha.xcworkspace
```

Choose the Aloha target and your development team under Signing & Capabilities. Select a connected iPhone running iOS 18.5 or later and press Run. Verify the welcome screen. If your team requires a separate bundle ID, use a disposable local checkout with your own ID and keep that change out of the PR. Regenerate the workspace after changing the configuration. Use `./gradlew :shared:compileKotlinIosArm64` for a compile-only check on a Mac. See [release validation](docs/ios-release.md) for archiving.

## Make a first change

| What you want to change | Where to look |
| --- | --- |
| Network behavior and shared data | `core/src/commonMain`, especially `features`, `networks` and `model` |
| Screens, gestures and state | `shared/src/commonMain/kotlin/app/marumaru/ui` |
| Android and iPhone implementations | The matching `androidMain` and `iosMain` source sets |
| App startup and permissions | `app/src/main` and `iosApp/Aloha` |
| Interface text | [Translation guide](docs/translating.md) |

For a small practice change, locate the Inbox filter label with `git grep 'uiText.nothingMatchesTheInboxFilter'`. Find the matching key in `core/src/commonMain/strings/en.properties`, edit its wording and run `./gradlew :core:interfaceStrings`. Check the empty filtered Inbox at normal and large text sizes. Edit the source catalog directly and leave generated files out of the commit.

## Check and submit

```sh
git diff --check
./gradlew :core:testAndroidHostTest :shared:testAndroidHostTest :app:assembleDebug
```

Launch the app after changing startup or FeedViewModel. Check both platforms for shared UI changes when available. Push your branch to your fork and open a pull request against `Biricat/alo-ha` main. Include the issue, reproduction steps, what changed, checks run, device and OS versions and anything left untested. Verify Android tests, both sample forks and the iPhone build before merging.

For a visual change, include before and after screenshots at the same size. For a gesture, include a short recording of a complete and cancelled interaction. Use fictional names, posts and servers such as `home.example`. Crop out unrelated notifications. Never attach real private posts, tokens, signing material, raw account storage or unreviewed logs.

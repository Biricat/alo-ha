# Translate Alo-ha

Both apps read the same [interface catalog](../core/src/commonMain/strings/en.properties). It contains buttons, headings, messages and screen reader labels. Translation of posts is a separate feature.

## Try a small translation

From a clean checkout, follow the [build instructions](../README.md#build-for-android) for JDK 17 and the Android SDK. You can validate text without building the native translation libraries.

Add a UTF-8 file beside `en.properties`. Use a lowercase language code such as `es.properties` or a regional variant such as `pt-BR.properties`. Start with a few keys. Missing entries use English.

For example, put these lines in `core/src/commonMain/strings/es.properties` in a checkout that has no Spanish catalog yet.

```properties
signIn=Iniciar sesión
settings=Ajustes
signedInAsHandleOnNetwork=En {network} has iniciado sesión como {handle}.
countReplies.one={count} respuesta
countReplies.other={count} respuestas
```

Run the catalog check from the repository root.

```sh
./gradlew :core:interfaceStrings
```

Edit only the source files. Gradle rewrites `core/build/generated/strings/UiStrings.kt` on the next build.

## What to translate

| Term | Meaning |
| --- | --- |
| Home | The tab that holds feeds. |
| Following | Posts from accounts the reader follows. |
| Boost, renote, repost | Sharing another post on Mastodon, Misskey or Bluesky respectively. Use the network's term. |
| Handle | An account address such as `@lee@example.org`. |
| Server | The site where an account lives, sometimes called an instance. |
| Mute | Hide someone or a word from the reader's view. |
| Block | Prevent interactions with an account, subject to the network's rules. |

Keep keys, network names, addresses and placeholders intact. Write short, complete phrases. You can move `{handle}` and `{network}` to fit the sentence. The app inserts their values once. Use `\n` for a line break and `\\` for a literal backslash.

Counts have a required `.other` form. Include `{count}` in every form. Add `.zero`, `.one`, `.two`, `.few` and `.many` where the language uses them. Check [integer rules](../core/src/commonMain/kotlin/app/marumaru/i18n/Quantities.kt) before adding a language. If its rules differ from the default singular for 1 and plural elsewhere, add the rules and [tests](../core/src/commonTest/kotlin/app/marumaru/i18n/QuantitiesTest.kt) together.

## Preview and review

1. Build the app for [Android](../README.md#build-for-android) or [iPhone](../README.md#build-for-ios). Set the test device language to the language of your catalog and reopen Alo-ha. Check the translated labels and a missing key. In the example, Home should still read “Home”.
2. Check sign-in, feeds, a reply, inbox and settings at larger text sizes. Read the action labels with TalkBack or VoiceOver. Check mixed-language names and links. Test counts of 0, 1, 2 and 1,200.
3. To find missed strings and clipping, run `./gradlew :app:assembleDebug -PpseudoLocale=true` for Android. For iPhone, set `ORG_GRADLE_PROJECT_pseudoLocale=true` in the shell that runs the device build. This preview expands English and surrounds each message with brackets. Posts and account data should be unchanged. Remove the flag or environment variable and rebuild to return to normal.
4. To check validation, temporarily delete `{network}` from the example and repeat `./gradlew :core:interfaceStrings`. The error should name `es` and `signedInAsHandleOnNetwork`. Restore it and run the check again. Duplicate keys, empty values and unknown keys also fail.

In your pull request, include the language and region, screens checked and any phrases that need a second reader. Use sample content for screenshots.

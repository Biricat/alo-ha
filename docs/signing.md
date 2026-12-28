# Sign and publish the Android app

Android only installs signed apps, and only takes an update signed with the **same key** as the app it replaces. That key
lives in a keystore: a `.jks`, `.keystore` or `.p12` file with a password. This page is about using one you have, or making
one, and getting two kinds of file out:

- **APKs**, to install directly or publish on GitHub: one per kind of phone. Most need `arm64-v8a`.
- **An AAB** (`…-google-play.aab`), which is what Google Play takes.

## 1. The key

You need four things: the file, its password, the key's name in it (the **alias**), and the key's own password, which is
often the same as the file's.

**You have an app already.** Use its key, or people can't update. If it was built with Expo, `npx eas-cli credentials`
downloads the keystore together with a text file holding the other three.

**A new app.** Make a key once. It asks for a password:

```
keytool -genkeypair -v -keystore my-key.jks -alias my-app -keyalg RSA -keysize 4096 -validity 10000
```

**Keep it safe.** Back up the file and passwords somewhere that isn't your computer. Outside Google Play, a lost key means
nobody can ever update your app. Never put either in the repository, a public one or a private one: `.gitignore` leaves out
the usual names, but check with `git status` before you commit.

Forgot the alias? `keytool -list -keystore my-key.jks` shows it.

## 2. Build on GitHub

Public repositories use an `android-signing` environment with a required reviewer. Configure it under **Settings > Environments**, then add the signing secrets there using `gh secret set --env android-signing`. After confirming an approved build uses the environment secrets, remove duplicate signing secrets from repository scope. Keep the original signing key and its backups.

The build job tests the code and produces unsigned packages. A separate runner downloads that run's artifacts, signs them and verifies their certificates without checking out the project. Review the commit before approving a signing job.

Private apps can use repository secrets in **Settings > Secrets and variables > Actions**, or with
the [GitHub CLI](https://cli.github.com), which asks for each value so it isn't kept in your terminal's history:

```
base64 < my-key.jks | gh secret set KEYSTORE -R you/my-app
gh secret set KEYSTORE_PASSWORD -R you/my-app
gh secret set KEY_ALIAS -R you/my-app
gh secret set KEY_PASSWORD -R you/my-app     # skip it if it's the same as KEYSTORE_PASSWORD
```

Then **Actions > Release > Run workflow**. When it's done, download **signed** at the bottom of the run's page: a zip with
the APKs and the AAB, kept for a week. The first run takes the longest, as it builds the translation library.

In a public repository, anyone signed in to GitHub can download that zip too.

**A release on GitHub** is the same with a tag: raise `app.version` and `app.versionCode`, write
`brand/changelogs/<versionCode>.txt`, and push the tag. You get a draft release with the APKs, to look at and publish.

```
git tag v1.0.0 && git push origin v1.0.0
```

## 3. Or build on your computer

Set the computer up as in [Build it](forking.md#4-build-it). Then make `keystore.properties` in the repository's top folder. Git
ignores it.

```properties
storeFile=/full/path/to/my-key.jks
storePassword=…
keyAlias=my-app
keyPassword=…
```

Write a backslash in a password as `\\`.

```
./gradlew :app:assembleRelease    # APKs, in app/build/outputs/apk/release
./gradlew :app:bundleRelease      # the AAB, in app/build/outputs/bundle/release
```

Without `keystore.properties` you still get files, but signed with a throwaway debug key: fine for trying out, useless for
publishing.

## 4. Publish on Google Play

1. In [Play Console](https://play.google.com/console), open your app or create it. `app.id` has to be the app's package name.
2. Raise `app.versionCode`. Play refuses a number it has seen before, in any track.
3. **Test and release > Testing > Internal testing**: create a release and upload the `.aab`. Install it from there before
   you send it to everyone.
4. A personal developer account made after 13 November 2023 also needs a closed test with 12 testers for 14 days before Play
   lets it publish to everyone.

Set `feature.updates=false` in an app on Play. Play delivers the updates, and its rules don't allow apps to update
themselves another way.

**Two keys.** With Play App Signing, which new apps get by themselves, Google signs what people install with a key of its own; yours
is the *upload key* that proves the file comes from you. So an app from Play can't be updated with an APK you signed, or the
other way around. If you lose the upload key, ask for
a new one under **Manage Play app signing**.

## When it goes wrong

| What you see | Why |
|---|---|
| `KEYSTORE, KEYSTORE_PASSWORD and KEY_ALIAS don't go together` | One of them is wrong. Try them with `keytool -list -keystore my-key.jks -alias my-app`. |
| `Failed to read key … from store` | `KEY_PASSWORD` is wrong, or missing where it differs from the keystore's. |
| Play: "signed with the wrong key" | Not the upload key Play knows. The run's page shows the SHA-256 of the one you used; Play Console has its own under **Protected with Play > Manage Play app signing**. |
| Play: "Version code … has already been used" | Raise `app.versionCode`. |
| A phone: "App not installed" | The installed app has another key. That's usually the Play one or a debug build; uninstall it first, which deletes its data. |

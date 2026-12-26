# Releasing for Android

Pushing a version tag makes a signed draft release on GitHub. Nothing reaches users until you publish the draft.

## Once: the signing key

Android installs an update only if it's signed with the same key as the installed app. **If the key is lost, nobody can update again**, so keep a backup of the file and its password outside this computer.

```
openssl req -x509 -newkey rsa:4096 -sha256 -days 10950 -subj "/CN=Hiroba" -keyout key.pem -out cert.pem
openssl pkcs12 -export -name hiroba -inkey key.pem -in cert.pem -out hiroba.p12
rm key.pem cert.pem
```

Give GitHub the key and the password you chose for `hiroba.p12`:

```
base64 -i hiroba.p12 | gh secret set HIROBA_KEYSTORE -R alekoii/hiroba
gh secret set HIROBA_KEYSTORE_PASSWORD -R alekoii/hiroba
```

## Each release

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`, and add `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`.
2. Push a tag with the same version: `git tag v0.5.0 && git push origin v0.5.0`.
3. Install the APK from the draft release over the previous version, then publish the draft. The app offers it within a day.

Keep the APK names (`hiroba-<version>-<cpu>.apk`): the app and Obtainium pick the file by its ending.

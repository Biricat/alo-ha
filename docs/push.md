# Faster inbox checks for a private fork

Alo-ha defaults to `push.provider=none`. With that setting the apps use scheduled inbox checks and ship without Firebase Messaging. A fork can enable Firebase Cloud Messaging (FCM) for its own `private.server`. The switch is separate from scheduled notifications, starts off, and applies to signed-in accounts on that server only.

## Set up the server first

Implement the [private API](private-networks.md). Advertise both `notifications` and `push` only when delivery is configured. Serve the API on the same HTTPS origin as the manifest, without redirects.

| Request | Behavior |
| --- | --- |
| `POST /me/push` | Accept `{"fid":"<Firebase installation ID>","platform":"android"}` or platform `ios`. Replace the registration for this authenticated session and refresh its timestamp. Return 204. |
| `DELETE /me/push` | Remove only the caller's session registration. Return 204 even when already absent. |

Use the authenticated session as the owner. Handle multiple devices per account, remove expired sessions and stale registrations, and drop targets rejected as UNREGISTERED. Signing out or turning the switch off stops local delivery immediately. Server removal is best effort when offline.

After saving a permitted inbox item, send a data-only [HTTP v1 message](https://firebase.google.com/docs/cloud-messaging/migrate/tokens-to-fids) targeting its recipient's registered FID. The entire data object is `{"inbox":"1"}`. For Android use high priority for user-visible notifications, a short TTL and an inbox collapse key. For iOS use a background APNs payload with `content-available: 1`, priority 5 and push type background. The app fetches the inbox with the member's existing credentials, filters it and creates a local notification with the sender and a preview of a visible reply or mention. The phone’s notification preview settings apply. Keep names, text, group IDs, credentials and links out of the Firebase payload. Never send a notification payload from the Firebase console for this flow. The OS could display it directly.

## Configure a fork

1. Register both platforms in the fork's own Firebase project with the exact `app.id`. Enable the Cloud Messaging API. Only the server needs [sending credentials](https://firebase.google.com/docs/cloud-messaging/auth-server).
2. Set `push.provider=fcm` in the fork's `brand/app.properties`. Set `private.server` and keep `feature.notifications=true`.
3. Put the [Android client file](https://firebase.google.com/docs/cloud-messaging/android/get-started) at `app/google-services.json`. Put the [Apple client file](https://firebase.google.com/docs/cloud-messaging/ios/get-started) at `iosApp/GoogleService-Info.plist`. Both are ignored by Git. For CI store their full text in the fork's repository secrets `FCM_ANDROID_CLIENT_JSON` and `FCM_IOS_CLIENT_PLIST`. Never put server credentials in either file.
4. For iOS enable Push Notifications for the explicit App ID, refresh provisioning, and upload the APNs authentication key to Firebase. Run `iosApp/generate.sh` again after changing providers. The optional project adds the entitlement and background mode. The current Podfile pins Firebase Messaging 12.19.0. Use Swift Package Manager for future SDK upgrades.
5. Build a signed test version. On a supported Android phone and a physical iPhone, sign in and enable Notifications, then Faster notifications. Send a reply from another test account. Check for one alert with the sender and reply text, tap to open Inbox, and wait for the scheduled check to confirm no duplicate. Test a muted sender, sign-out, opt-out and offline recovery.

FCM and APNs can observe delivery metadata including timing. Disclose that to members. Background delivery is best effort, especially on iOS. The scheduled check remains available if push is throttled or unavailable. Public networks still use their existing checks.

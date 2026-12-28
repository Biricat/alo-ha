# Private networks in Alo-ha

Run your own social network for your friends, family or team, and let people use it from Alo-ha next to Bluesky,
Mastodon and the rest. People add it by typing its address (or opening an invite link) and signing in.

A private network stays private: Alo-ha never federates it, lists it in a directory, shares its posts to other
networks, offers reposts or share links for them, or sends them to AI.

You can also build an app of your own that opens straight to your network, with or without the public ones: set
`private.server` ([forking.md](forking.md)).

## 1. Describe your network

Serve this file at `https://<your-domain>/.well-known/alo-ha.json`:

```json
{
  "alo-ha": 1,
  "name": "Friends",
  "icon": "/icon.png",
  "signup": "invite",
  "features": ["media", "notifications", "remove-replies"]
}
```

| Field | Meaning |
|---|---|
| `alo-ha` | Version of this spec. Always `1` for now. |
| `name` | Shown in Alo-ha. |
| `icon` | Optional. A URL, or a path on your domain. |
| `api` | Optional. Defaults to `https://<your-domain>/alo-ha/v1`. Use a path such as `/api/v1` or an HTTPS URL on the same host and port. |
| `signup` | `"open"`: anyone can sign up. `"invite"` (default): sign-up needs an invite code. `"closed"`: you create accounts yourself, people only sign in. |
| `audiences` | Optional. Who a new post can be for, e.g. `[{"id": "following", "label": "People who follow me"}, {"id": "public", "label": "Everyone"}]`. Alo-ha shows the choice in the composer, starting on the `audience` from `GET /me`. |
| `maxLength` | Optional. The most characters a post can have. Alo-ha counts down to it, and shows only the count without it. |
| `features` | Optional extras: `"reset-password"` (people who forgot theirs get a code by email), `"media"` (photo and video posts), `"reply-media"` (photos in replies too), `"notifications"`, `"remove-replies"` (a post's author can delete replies under their post; Alo-ha's comment rules use it), `"edit"` (people can edit their own posts). |

Networks set up when the app was called MaruMaru keep working: Alo-ha also reads `/.well-known/marumaru.json`, and expects
the API of a network that has only that file at `/marumaru/v1`. To move, serve the new file with `"alo-ha": 1` and set `api`
to wherever your API is.

## 2. Implement the API

All requests and responses are JSON. Everything except `/login`, `/signup` and `/password/…` needs
`Authorization: Bearer <token>`, and must be refused without one. Errors are any non-2xx status with
`{"error": "message shown to the person"}`.

### Accounts

| Request | Body | Response |
|---|---|---|
| `POST /signup` | `{"username", "password", "invite"?}` | `{"token", "user": Person}` |
| `POST /login` | `{"username", "password"}` | `{"token", "user": Person}` |
| `POST /password/code` | `{"username"}` | `204`, whether or not there is such an account. Emails the person a code. Only with `reset-password`. |
| `POST /password/reset` | `{"username", "code", "password"}` | `204`. Only with `reset-password`. |
| `GET /me` | | `Person` |
| `PATCH /me` | `{"name"?, "bio"?}` | `Person` |
| `POST /me/avatar` | multipart: `file` (JPEG) | `Person` |

With `reset-password`, `username` can also be the person's email address, in `/login` and both `/password` requests. Limit
how often codes are sent and tried, and let them expire.

### Reading

| Request | Response |
|---|---|
| `GET /posts?limit=30&cursor=…` | `{"items": [Post], "next": "cursor or null"}`: every post on the network, newest first. Alo-ha shows it as the network's own Home tab. |
| `GET /feed?limit=30&cursor=…` | Same shape: posts by the people you follow, plus your own, newest first. Alo-ha mixes it into Following. |
| `GET /posts/:id/thread` | `{"ancestors": [Post], "post": Post, "replies": [Post]}`: replies at any depth, each with `replyTo` set. |
| `GET /people/:id` | `Person` |
| `GET /people/:id/posts?limit=30&cursor=…` | `{"items": [Post], "next"}` |
| `GET /people/:id/followers?limit=50&cursor=…` | `{"items": [Person], "next"}`; `/following` likewise |
| `GET /notifications?limit=30&before=…` | `{"items": [Notification]}` (only with the `notifications` feature); `before` is an ISO time, for older ones |

### Writing

| Request | Body | Response |
|---|---|---|
| `POST /posts` | `{"text", "replyTo"?, "cw"?, "media"?: [mediaId], "audience"?}` | `Post` |
| `PATCH /posts/:id` | `{"text", "cw"?}` | `Post`. Your own posts, with the `edit` feature. |
| `DELETE /posts/:id` | | `204`. Your own posts, or with `remove-replies` a reply under your post. |
| `POST /posts/:id/like` / `DELETE /posts/:id/like` | | `204` |
| `POST /people/:id/follow` / `DELETE /people/:id/follow` | | `204` |
| `POST /media` | multipart: `file`, `alt`? | `{"id"}` (only with the `media` feature) |

### Shapes

```jsonc
// Post
{
  "id": "p_123",
  "author": { "id": "u_1", "username": "sam", "name": "Sam", "avatar": "/avatars/u_1.jpg" },
  "text": "Plain text. Links, @mentions and #tags are recognised by Alo-ha.",
  "cw": null,                       // content warning, optional
  "media": [{ "url": "/m/1.jpg", "type": "image", "alt": "A dog", "width": 1200, "height": 800, "thumb": null }],
  "replyTo": null,                  // id of the post this answers
  "created": "2026-11-09T10:00:00Z",
  "likes": 3, "replies": 1,
  "liked": false                    // whether the signed-in person liked it
}

// Person (GET /me may add "audience": the person's default audience id)
{ "id": "u_1", "username": "sam", "name": "Sam", "avatar": "/avatars/u_1.jpg", "bio": "",
  "followers": 4, "following": 5, "posts": 20, "followed": true }

// Notification: type is "reply", "like", "follow" or "mention"
{ "id": "n_9", "type": "reply", "who": Person, "text": "optional summary", "post": Post, "created": "2026-11-09T10:05:00Z" }
```

Use HTTPS URLs or paths on your domain for images and avatars. Alo-ha sends the person's token with image
requests to your HTTPS host and port only. Serve discovery and authenticated API requests directly, without
redirects. If another service runs your API, proxy it through the same origin as the network description.

### Private video

Return a short-lived signed HTTPS URL in each video attachment's `url` field. The Android and iPhone
players use that URL directly and receive no account token. Only issue links to members allowed to view
the post. Limit each link to one video, set an expiry that allows time for playback and seeking, and
issue a fresh link each time you return the post. Support byte-range requests. For streaming playlists,
protect the segments and encryption keys too. Never put a member's sign-in token in the link.

Keep permanent public access disabled. Avoid logging signed URLs and serve private video with
`Cache-Control: private, no-store`. A `thumb` can use the same protected image route as a photo.

## 3. Invite people

Share your address, or a link Alo-ha opens directly:

```
alo-ha://join?network=friends.example&code=ABC123
```

Use a plain domain name with an optional port for `network`. Alo-ha shows the address and waits for a tap
before contacting it. People can also paste `https://friends.example/join?code=ABC123` into the
"Private network" screen. The app fills in the code for them.

For optional Firebase wake-ups on your own server, see [private push](push.md).

# For AI agents

Part 1 is about working on this code. Part 2 is about apps built from it: how to tell whether this repository is one, and how
to set one up for a private network. Read part 2 before you change anything if you find a `brand/` folder.

# Part 1: Working on the code

Alo-ha is a social app for Android and iPhone in Kotlin Multiplatform and Compose Multiplatform. No Google services, no
analytics, no server of its own.

| Folder | What's in it |
|---|---|
| `core/` | Logic without UI: `features/`, one folder per network in `networks/`, `model/`, on-device models in `ai/`. |
| `shared/` | The UI and its state, for both platforms: `ui/screens/`, `ui/components/`, `ui/state/FeedViewModel.kt`, `ui/theme/`. |
| `app/` | The Android app around it. |
| `iosApp/` | The iPhone app around it. The Xcode project is generated: `iosApp/generate.sh`. |
| `config/`, `buildSrc/` | The app's settings, and what turns them into the `Brand` object and the manifests. |
| `native/` | Translation (Bergamot) and language detection (fastText), built from source. |

Code for one platform goes in `androidMain` or `iosMain`; everything else in `commonMain`. A fix for one platform often has
to be made on the other: look for the matching file.

## Commands

| | |
|---|---|
| Check that shared code compiles, without the Android SDK (needs a Mac) | `./gradlew :shared:compileKotlinIosArm64` |
| Tests (need the Android SDK) | `./gradlew :core:testAndroidHostTest :shared:testAndroidHostTest` |
| Android app | `./gradlew :app:assembleDebug` |
| Check the settings | `./gradlew :core:brandCode` |

JDK 17. In an app with a `brand/` folder, put `BRAND_FOLDER=none` before the tests: they expect Alo-ha's settings. If you can't
run something here, say so, and let the checks on GitHub do it.

The unit tests don't open the app. After a change to `FeedViewModel` or to startup, open the app before you call it done:
properties declared below an `init` that uses them crash it at launch.

## Rules

- **Names:** the package `app.marumaru` and the project name `Aloha` are internal and stay. Text people see uses `Brand.NAME`.
- **Settings:** a new one goes in `config/app.properties` with a comment, is checked in `buildSrc/src/main/kotlin/Brand.kt`, and
  is read through `Brand`, or `Has` when it depends on which networks there are. Defaults keep Alo-ha as it is. `ForkTest` has
  to hold for any settings.
- **No `brand/` folder in Alo-ha, ever.** It belongs to the apps built from it.
- **Networks can be missing.** Ask `publicNetworks` or `Has`; don't assume Mastodon or Bluesky is there.
- **Private networks stay private:** their posts are never shared to other networks, sent to AI services, or offered as public
  links, and a person's token goes only to that network's own server, over https (`PrivateNet.imageToken`).
- **Design:** flat, no shadows. Words that open a menu have a small arrow (`MenuArrow`); pictures and icons that open one never do. Buttons and chosen pills are in the text color; the main color is for switches and what's active.
- **Words:** short and plain, and honest about what failed.
- **Never commit** keys, keystores, passwords, notes or test scripts.

`main` is protected: work on a branch and open a pull request. Tests and both pretend-fork checks have to pass.

# Part 2: Apps built from Alo-ha

## Is this one?

```
ls brand/app.properties
git remote -v
gh repo view --json nameWithOwner,isFork,visibility    # if gh is there
```

| What you find | What it is | What to do |
|---|---|---|
| `brand/app.properties` exists | Someone's own app | The rules below |
| No `brand/`, and `origin` is `alekoii/alo-ha` | Alo-ha | Part 1 |
| No `brand/`, and `origin` is another repository | A copy to contribute from, or an app not set up yet | Ask which |

Don't go by "forked from" on GitHub alone: private copies aren't forks to GitHub, but they are apps like any other.

## Rules in someone's app

- **Change `brand/` and new files of the app's own. Leave the rest as Alo-ha has it,** so updates keep merging. This should
  print only files the app added itself:

  ```
  git fetch upstream && git diff --name-only upstream/main...HEAD -- . ':!brand'
  ```

- **Something is missing or broken in Alo-ha?** Suggest the change for Alo-ha as a setting or a fix, which then comes back with
  the next update. Alo-ha is public: a pull request there must have nothing in it from the app, such as its name, icons,
  addresses or people.
- **`brand/` is often edited by the person while you work.** List it right before you write there, and never replace a file you
  didn't make without asking.
- **Find out who can see the repository before you push.** In a public one, whatever is pushed can stay reachable even after
  it's deleted.
- **`brand/app.properties` isn't a place for secrets.** It ends up inside the app, where anyone can read it.
- **`app.id` and the signing key are for good** once people have the app. Don't change either without asking. Signing is in
  [docs/signing.md](docs/signing.md); the person enters passwords, not you.

Updates: `git fetch upstream && git merge upstream/main`, then see what's new in `config/app.properties`. No `upstream`? Add
`https://github.com/alekoii/alo-ha.git`. In a private copy also run
`git remote set-url --push upstream no-pushing-to-alo-ha`.

## Setting up a private network

A private network is the person's own server with their own members. The app needs its address; the server has to follow
[docs/private-networks.md](docs/private-networks.md).

### 1. Ask

- What's the server's address? Is it running already?
- Should the app have only this network, or the public ones too?
- Can people make an account in the app, or are accounts made elsewhere?
- May people add other private networks?

### 2. See what the server says

```
curl -sS https://friends.example/.well-known/alo-ha.json
```

- **JSON with `"alo-ha": 1`:** good. Note `name`, `signup`, `features`, and `api` if it's there.
- **404 or a web page:** it isn't set up for this. If the server's code is yours to change, implement the spec there first:
  the description, `/login`, `/me`, `/posts`, `/feed`, then the rest. If it isn't, tell the person what's missing.
- **No answer, or a certificate error:** the app will fail the same way. It only talks https.

Then try the API without an account. Use a made-up username, never a real person's:

```
API=https://friends.example/alo-ha/v1      # or what "api" says
curl -s -o /dev/null -w '%{http_code}\n' $API/posts      # 401: posts are for members only
curl -s -w ' %{http_code}\n' -H 'Content-Type: application/json' -d '{"username":"nobody-8417","password":"x"}' $API/login
                                                          # 401 and {"error": "…"}
```

With `reset-password`, `POST /password/code` for that made-up name has to answer `204`, the same as for a member. Anything
else tells strangers who has an account.

**Never ask for a member's password or sign in as one.** Test with an account made for testing, or let the person sign in.

### 3. Write the settings

Only this network, accounts made elsewhere, no others:

```properties
networks=
private.server=friends.example
private.name=Friends
private.signUp=false
feature.privateNetworks=false
```

| The person wants | Setting |
|---|---|
| The public networks as well | Leave `networks` out for all of them, or name some: `networks=Mastodon, Bluesky` |
| People can sign up in the app | Leave `private.signUp` out. The server's `signup` has to be `open` or `invite`. |
| People can add other private networks | Leave `feature.privateNetworks` out |

With `networks=` empty, Discover, For you, All, custom feeds and following without an account go away by themselves. The rest
of the settings are in `config/app.properties`; name, ID and icons are in [docs/forking.md](docs/forking.md).

### 4. Check it

1. `./gradlew :core:brandCode` accepts the settings, or says what's wrong with them.
2. `./gradlew :core:testAndroidHostTest --tests "app.marumaru.ForkTest"` passes with them.
3. In the app: the welcome screen has no "Just look around" when there are no public networks, **Sign in** shows the
   network's name with no address to type, and a wrong password says so.
4. The person signs in. Then look at the feed, a thread, a profile and the inbox, and at pictures: they come from the same
   server and may need the person's sign-in too.

### When it doesn't work

| What you see | Look at |
|---|---|
| "… isn't set up for …" | The description at `/.well-known/alo-ha.json`: 404, or not JSON |
| "Try again" on the sign-in screen | The server can't be reached, or its certificate is wrong |
| Signed in, but the feed is empty | What `GET /posts` returns for that account. Who may see what is up to the server. |
| Letters instead of profile pictures | Whether the server has a picture for that person, then whether its address answers with their token |
| No "Forgot password?" | `reset-password` isn't in the server's `features` |
| "Create account" is missing or refused | `private.signUp` in the app, `signup` on the server |

Tell the person which of these you tried yourself and which only they can.

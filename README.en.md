# JomyutChest

[ภาษาไทย](README.md) | English

An Android app from [jomyutguide.com](https://jomyutguide.com) for Sword of Justice players on mobile.
A small round button floats over the game and shows the coordinates of the next point to collect (chests, puzzles, monsters, and map collectible pickup spots). When you have collected it, hold the button and the app moves on to the nearest next point.

This source is public so that anyone can check what the app does with your device and your account.

Current version 1.7.0

## Download

- The APK for every version is on the [Releases](https://github.com/jomyutguide/JomyutChest/releases) page. Each release lists the file's SHA-256, a link to its VirusTotal report, and the source commit it was built from.
- Download page on the website: [jomyutguide.com/en/app](https://jomyutguide.com/en/app). The SHA-256 and the certificate fingerprint shown there must match the ones here.
- Download only from these two places. Files from anywhere else may have been modified.

## What the app does, and does not do

- It shows its own small window on top of the screen. It does not read other apps' screens, does not tap anything for the player, and does not touch the game.
- It connects to `jomyutguide.com` only, over HTTPS only. No ads, no analytics, no third-party libraries.
- You can sign in with your website account (optional). The password is sent to the website once at sign-in and is never stored on the device. Only the session value issued by the website is stored.
- Progress (which points you have collected) is kept on the device. It is also saved to your website account only if you sign in and choose to turn on sync yourself (version 1.7.0 and later, see the next section).
- It does not run in the background, except to keep the floating button alive while you have turned it on.

### Syncing collected marks with your account (optional, version 1.7.0 and later)

- It is off until you sign in and choose to turn it on. The app asks once after sign-in, and you can turn it off any time from the Account button.
- What is sent to the website: only the codes of the points you marked or unmarked, such as `hangzhou-gp-12`, and the last revision number this device received. No player position, nothing about the device.
- It is stored with your website account and shared with the website's exploration pages. Mark a point in the app and the website shows it, and the other way round.
- Marks that were on the device before you turned sync on are kept and merged with the account. Turning sync off keeps everything on the device.
- When you mark a point the app saves it on the device right away, as before. Sending happens later on a background thread, and marking works without a connection.
- The code is in `core/TickSync.java` (rules), `core/TickEngine.java` (steps) and `Api.ticks()` (the request).

The app asks for 5 permissions, listed in `AndroidManifest.xml`

| Permission | Used for |
|---|---|
| INTERNET | Fetching point data from the website, signing in, and syncing collected marks when you turn it on |
| SYSTEM_ALERT_WINDOW | Showing the floating button over the game |
| FOREGROUND_SERVICE, FOREGROUND_SERVICE_SPECIAL_USE | Keeping the floating button alive while you switch to the game |
| POST_NOTIFICATIONS | A notification that the floating button is running, with a button to close it |

## Where the point data comes from, and who sees what

- The app does not decide access. The website decides how many points each account can see, and the app shows whatever the website sends.
- The APK ships with a starter set equal to what anyone can already see on the website, so it works right away without signing in.
- This repo contains no point data. The script `tools/make-seed.mjs` fetches the public set from the website at build time.

## How requests to the website are signed

The website has a dedicated door for the app (`/api/app/*`) that only accepts correctly signed requests, to stop requests from other tools.

- Signature = HMAC-SHA256 over the method, path, time, a single-use random number, and the session value. See `src/.../core/Signer.java`
- The signing key is not in this repo. It is injected at build time from a file the team keeps privately, and it is bound to the certificate that signs the APK (`src/.../AppKey.java`)
- If you build from this source, your app gets a random key of its own, which the website does not know. A self-built app therefore works with the public set through the website's normal path.
- We do not claim this stops someone determined to take the APK apart. The goal is to stop requests from general-purpose tools. Real access is always controlled on the website by the user's account.

## Check that an APK is really ours

The certificate that signs the team's files has this SHA-256 fingerprint

```
B4:7E:66:54:D3:EA:D9:24:B7:1B:07:74:FC:35:45:CE:6B:56:1B:6E:1E:A3:67:92:97:A8:2B:5A:7C:11:EB:23
```

Check with the Android SDK tool

```
apksigner verify --print-certs JomyutChest.apk
```

## Build it yourself

You need JDK 17 or later, the Android SDK (build-tools and platform android-34), and Node.js 20 or later. No Gradle, and no libraries are downloaded.

```
node tools/build.mjs --seed
```

- Set `JAVA_HOME` and `ANDROID_HOME` to point at your JDK and SDK
- The result is at `build/JomyutChest-<version>.apk`. Your own signing key is created in `keystore/` (not in git)
- `node tools/check.mjs` tests the app's core on a computer, no phone needed. Checks that compare against the website's code are skipped in this repo

## Source layout

| Where | What |
|---|---|
| `src/.../core/` | Core, no Android dependency: JSON reader, website response converter, route sorter, walk state, website client, request signer |
| `src/.../` | Android part: main screen, floating button, on-device storage |
| `test/` | Tests that run on a computer |
| `tools/` | Build script and checker |

Code comments are in Thai.

## Reporting security issues

Read [SECURITY.md](SECURITY.md)

## License

This source is under the [PolyForm Strict License 1.0.0](LICENSE.md)

- Allowed: reading, auditing, building, and using it yourself for noncommercial purposes
- Not allowed: redistributing it, publishing modified versions, or commercial use
- Why: the source is open so that anyone can verify the app is safe, and we do not want modified copies using our name to trick players into giving up their passwords

This is a fan-made app. It is not affiliated with the game's developer or publisher.

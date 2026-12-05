# Contributing

Thanks for helping with Saikou Neo.

## What isn't accepted here

The app ships with no video sources, and this repo never will. Pull requests
and issues that add a source, link to one or ask for one are closed.

Sources live in their own repos. To build one, start from the
[extension template](https://github.com/kemuriXD/saikou-neo-extension-template)
and read [Building a source](README.md#building-a-source).

## Build and run the app

You need:

- Android Studio 2026.2 or newer. It brings the Android SDK and a JDK.
- JDK 21 or newer, if you build from the command line. CI uses Temurin 21.

Open the repo folder in Android Studio and let Gradle sync. The Gradle wrapper
downloads the right Gradle, so don't install one yourself.

### local.properties

Android Studio writes `local.properties` with `sdk.dir`. Git ignores the file,
so keys you put there never get committed. Every key below is optional. Without
one, the app leaves that service out and still builds.

| Key | What it turns on |
| --- | --- |
| `tmdb.apiKey` | Artwork from TMDB |
| `fanartTv.apiKey` | Logos and artwork from fanart.tv |
| `omdb.apiKey` | IMDb and Rotten Tomatoes ratings through OMDb |
| `animeSchedule.token` | The airing schedule from AnimeSchedule.net |
| `anilist.previewClientId` | AniList sign-in on the phone, for alpha and beta builds |
| `anilist.stableClientId` | AniList sign-in on the phone, for stable builds |

AniList client IDs are numbers, not secrets. To get one, create an API client
in your AniList developer settings with the redirect URL
`ani.saikou.neo.preview://oauth/anilist`. For stable builds, use
`ani.saikou.neo://oauth/anilist`.

Crash and bug reports go to Firebase, and the build only adds them when
`app/google-services.json` exists. Leave it out and the app builds without
them.

### Run it

The same APK runs on a TV and a phone. A TV opens the full app, and a phone
opens the companion for sign-in and pairing.

1. In Android Studio's Device Manager, add a TV device, such as Television
   (1080p), with a recent Android TV system image. For the companion, add a
   phone too.
2. Pick the `alphaDebug` build variant for `:app`.
3. Run the `app` configuration on the TV emulator.

From the command line:

```bash
./gradlew :app:assembleAlphaDebug
adb install -r app/build/outputs/apk/alpha/debug/*.apk
```

Before you push, run the formatter and the checks CI runs:

```bash
./gradlew spotlessApply
./gradlew spotlessCheck detekt :shared:check :extension-api:check :ui-tv:testAlphaDebugUnitTest :ui-phone:testAlphaDebugUnitTest :app:testAlphaDebugUnitTest
```

## How work happens

You don't need an issue to open a pull request. If you're planning something
big, opening an issue first lets us agree on it before you spend the time.

Keep each pull request to one change. A fix and an unrelated feature go in
separate pull requests.

Title the pull request with
[Conventional Commits](https://www.conventionalcommits.org), for example
`feat(tv): show Home rows` or `fix(shared): keep progress after sign-out`. Use
the scope for the part of the app it changes:

| Scope | Part |
| --- | --- |
| `tv` | TV screens and the player (`:ui-tv`) |
| `phone` | Phone screens (`:ui-phone`) |
| `shared` | Networking, storage and logic (`:shared`) |
| `app` | The app module that picks TV or phone (`:app`) |
| `extensions` | The extension API and source loading |
| `ci` | GitHub workflows |
| `build` | Gradle and the build logic |
| `deps` | Dependency updates |

`main` only takes changes through pull requests, and a branch has to be up to
date with `main` before it merges. Pull requests are squash-merged, so the
title becomes the commit on `main`.

## What a pull request needs

- CI is green: the build and tests, and markdownlint for any Markdown.
- The code is formatted. Run `./gradlew spotlessApply`. Spotless runs
  ktlint, and Kotlin warnings count as errors.
- `./gradlew detekt` passes. It catches coroutine mistakes, catches that
  swallow errors, and networking or storage code outside `:shared`. Existing
  findings are in each module's `detekt-baseline.xml`; don't add new ones there.
- User-facing text is in string resources, not in the code.
- There are no secrets in the code. API keys go in `local.properties`, which
  is never committed. AniList and MyAnimeList use client IDs only.
- Networking, storage, state and business logic live in `:shared`, and the TV
  and phone modules hold the UI. Screen state uses a ViewModel with a
  StateFlow.

Tests are welcome but not required. JVM tests live next to the code, in
`src/test` or `src/commonTest`. A bug fix with a test that fails without it is
the quickest kind to review.

## Using AI tools

You can use AI tools for anything you contribute: code, tests, docs, issues,
pull requests, reviews and comments. Say where you used them and which tool it
was. In a pull request, that goes in the AI use section of the description. In
an issue or a comment, add a line at the end.

You're responsible for everything you contribute, whoever or whatever wrote
it. Read and check it before you post it, and be ready to answer questions
about it.

## Licence

Saikou Neo is under [GPL-3.0-only](LICENSE). By opening a pull request, you
agree that your contribution is licensed under GPL-3.0-only too.

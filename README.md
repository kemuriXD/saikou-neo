<!-- markdownlint-disable MD033 MD041 -->

<div align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset=".github/assets/saikou-neo-header-dark.png">
    <img src=".github/assets/saikou-neo-header-light.png" alt="Saikou Neo" width="520">
  </picture>
  <h1>Saikou Neo</h1>
  <p><strong>Anime, made for your TV.</strong></p>
  <p>
    <a href="https://github.com/kemuriXD/saikou-neo/actions/workflows/android.yml"><img src="https://github.com/kemuriXD/saikou-neo/actions/workflows/android.yml/badge.svg?branch=main" alt="Android build status"></a>
    <a href="LICENSE"><img src="https://img.shields.io/badge/licence-GPL--3.0--only-blue" alt="Licence: GPL-3.0-only"></a>
    <img src="https://img.shields.io/badge/platform-Android%20TV%20%7C%20Fire%20TV-3DDC84?logo=android&amp;logoColor=white" alt="Platform: Android TV and Fire TV">
    <img src="https://img.shields.io/badge/Kotlin-Multiplatform-7F52FF?logo=kotlin&amp;logoColor=white" alt="Kotlin Multiplatform">
    <a href="https://github.com/kemuriXD/saikou-neo/commits/main"><img src="https://img.shields.io/github/last-commit/kemuriXD/saikou-neo" alt="Last commit"></a>
  </p>
  <h3>Visitor Count</h3>
  <p><img src="https://count.getloli.com/@kemurixd-saikou-neo?theme=booru-lewd&amp;padding=6&amp;scale=0.6&amp;darkmode=0" alt="Approximate README visits, displayed with pixel-art anime characters" width="360"></p>
</div>

Saikou Neo is an anime app for Android TV and Fire TV. You browse and search on
the TV, sign in to AniList from your phone, and your progress syncs as you
watch.

It ships with no video sources. Playback comes from extensions you install
separately.

> [!IMPORTANT]
> Saikou Neo does not host or distribute any video or other media, and it ships
> with no extensions. Its developers don't make or endorse extensions that give
> access to content without the rights holder's permission, and aren't liable
> for how the app or any extension is used. You're responsible for what you
> install and watch. Read the full [disclaimer and terms of use](DISCLAIMER.md).

## Downloads

[![Download Alpha](https://img.shields.io/badge/Download-Alpha-FF0080?style=for-the-badge&logo=android&logoColor=white)](https://github.com/kemuriXD/saikou-neo/releases)
[![Download Beta](https://img.shields.io/badge/Download-Beta-FF0080?style=for-the-badge&logo=android&logoColor=white)](https://github.com/kemuriXD/saikou-neo/releases)
[![Stable: coming with 1.0.0](https://img.shields.io/badge/Stable-coming%20with%201.0.0-555555?style=for-the-badge&logo=android&logoColor=white)](https://github.com/kemuriXD/saikou-neo/milestone/13)

![Total downloads](https://img.shields.io/github/downloads/kemuriXD/saikou-neo/total?label=total%20downloads)
![Newest build downloads](https://img.shields.io/github/downloads-pre/kemuriXD/saikou-neo/latest/total?label=newest%20build)
![Stable downloads](https://img.shields.io/github/downloads/kemuriXD/saikou-neo/latest/total?label=stable)

- **Beta** is the one to get for now. The first, 0.9.0, came out on 9 December
  2026. More beta updates with new features and a refreshed design follow before
  1.0.0.
- **Alpha** is for trying new things early and reporting what breaks, so expect
  rough edges. The last alpha was 0.7.0, which is older than the beta.
- **Stable** is for everyone else. The first stable release is 1.0.0, once
  the beta has nothing left blocking it.

Alpha and Beta share one preview app, so you can switch between them. A newer
build of either installs over the one you have and keeps your sign-in and
sources. Stable installs beside it as its own app.

Every build keeps its own release on the
[Releases page](https://github.com/kemuriXD/saikou-neo/releases), so you can
still download an older one. Alpha and Beta are marked as pre-releases. The
newest build count is for whichever build came out last, and the total covers
every release.

### Install it

The same APK goes on the TV and the phone. A TV opens the full app, and a phone
opens the companion for sign-in and pairing. Download the APK under **Assets**
on the release: `saikou-neo-alpha-<version>.apk`,
`saikou-neo-beta-<version>.apk` or `saikou-neo-<version>.apk` for Stable.

- **Fire TV:** install a downloader app, such as Downloader, from the Appstore.
  Turn on **Settings > My Fire TV > Developer options > Install unknown apps**
  for it. If you don't see Developer options, open **Settings > My Fire TV >
  About** and select your device's name seven times. Then open the Releases
  page in the downloader app and pick the APK.
- **Android TV and Google TV:** install a file manager or downloader app from
  Google Play, and allow it to install apps under **Settings > Apps > Security
  & restrictions > Unknown sources**. The menu differs between TVs. Then
  download the APK with it and open it.
- **Phone:** download the APK in your browser, open it, and allow your browser
  to install apps when asked.

If you use ADB, `adb install` with the APK works on either device.

## Status

Saikou Neo is in beta. Beta 0.9.0 is out, and the updates after it add the
remaining features, a design refresh and casting from the phone. Stable 1.0.0
comes after those. Follow the work on the
[project board](https://github.com/users/kemuriXD/projects/2) or in the
[milestones](https://github.com/kemuriXD/saikou-neo/milestones).

What it can do today:

- Browse and search: Home rows, Details with episodes and the watch order of
  the whole series, Discover, search and the airing schedule.
- Extensions and the player: add a source with a link or a short code, on
  the TV or from your phone. Pick a server and play, with subtitles, a choice
  of quality and resume. Skip openings and endings when their times are known.
- Phone sign-in and pairing: sign in to AniList on your phone and pair it
  with the TV by scanning a QR code.
- AniList sync: watched episodes update your AniList progress, and Continue
  watching comes from your list. Your lists are on your profile, and list
  changes made while AniList is down are kept and sent later.
- MyAnimeList: connect an account from your phone and it gets the same list
  changes as AniList.
- Discord: show what you're watching as your Discord status, set up from your
  phone.
- First-run setup on the TV, and app updates from inside the app.

| Milestone | What it adds | Progress |
| --- | --- | --- |
| [v0.0.1 Foundation](https://github.com/kemuriXD/saikou-neo/milestone/7) | Project setup, CI, house rules and the TV design | Done |
| [v0.0.2 Browse](https://github.com/kemuriXD/saikou-neo/milestone/8) | Browse, search and open anime on the TV, with episode lists | Done |
| [v0.0.3 Design v2](https://github.com/kemuriXD/saikou-neo/milestone/12) | A new TV look: a side rail, Home and Details led by full-screen artwork, and sections that fill the screen | Done |
| [v0.0.4 Play](https://github.com/kemuriXD/saikou-neo/milestone/9) | The extension API, the source chooser and the player with resume | Done |
| [v0.0.5 Sign in](https://github.com/kemuriXD/saikou-neo/milestone/10) | The phone companion, AniList sign-in on the phone and pairing with the TV | Done |
| [v0.1.0 Sync](https://github.com/kemuriXD/saikou-neo/milestone/11) | Progress syncing to AniList and Continue watching from your list. Ended with the first public build, alpha 0.1.0 | Done |
| [Alpha Issues](https://github.com/kemuriXD/saikou-neo/milestone/15) | Problems found while testing alpha 0.1.0 | Done |
| [v0.2.0 Skip](https://github.com/kemuriXD/saikou-neo/milestone/17) | Skip openings and endings, playback settings, and updates from inside the app | Done |
| [v0.3.0 Player and episodes](https://github.com/kemuriXD/saikou-neo/milestone/18) | Episode details after a long pause, tools for long episode lists, and media keys during Up next | Done |
| [v0.4.0 MyAnimeList](https://github.com/kemuriXD/saikou-neo/milestone/19) | An optional MyAnimeList account that mirrors AniList, and Home and Details that keep working when AniList is down | Done |
| [v0.5.0 Profile](https://github.com/kemuriXD/saikou-neo/milestone/20) | Your profile with your AniList lists | Done |
| [v0.6.0 Watch order](https://github.com/kemuriXD/saikou-neo/milestone/21) | The watch order of a whole series on Details | Done |
| [v0.7.0 Discord](https://github.com/kemuriXD/saikou-neo/milestone/22) | What you're watching as your Discord status, set up from your phone | Done |
| [v0.8.0 Setup and extensions](https://github.com/kemuriXD/saikou-neo/milestone/25) | A first-run setup, and a template and docs for building extensions | Done |
| [v0.9.0 Beta](https://github.com/kemuriXD/saikou-neo/milestone/24) | Fixes only. Ended with the first beta, 0.9.0 | Done |
| [v0.9.1 Features](https://github.com/kemuriXD/saikou-neo/milestone/26) | More ways to set up the Discord status, better genre rows in Discover, renaming TVs from the phone, and About pages | ![v0.9.1 progress](https://img.shields.io/github/milestones/progress/kemuriXD/saikou-neo/26?label=) |
| [v0.9.2 Design + Build](https://github.com/kemuriXD/saikou-neo/milestone/27) | A design refresh for the TV and the phone | ![v0.9.2 progress](https://img.shields.io/github/milestones/progress/kemuriXD/saikou-neo/27?label=) |
| [v0.9.3 Cast to TV](https://github.com/kemuriXD/saikou-neo/milestone/28) | Browse on the phone, send a show or episode to the TV, and control playback from the phone | ![v0.9.3 progress](https://img.shields.io/github/milestones/progress/kemuriXD/saikou-neo/28?label=) |
| [v1.0.0 Stable](https://github.com/kemuriXD/saikou-neo/milestone/13) | The first stable release, 1.0.0, once the beta has nothing left blocking it | Not yet |

## Coming later

An iPhone companion that pairs with Android TV and Fire TV is planned, with no
date yet. Plans can change.

> [!NOTE]
> The Apple TV app won't go ahead. If you're after one, look to DartotsuTV
> instead when it comes out. It isn't out yet.

## How it's built

One APK holds the TV app and the phone companion, which share a Kotlin
Multiplatform core. Video sources come from separately installed extensions.

## Building a source

The quickest start is the
[extension template](https://github.com/kemuriXD/saikou-neo-extension-template).
Copy it, name your source in `gradle.properties`, write two functions and run
its Release workflow. You get a signed APK, plus a link and a short code to add
in **Settings > Sources > Add a source**.

A source is an Android app (APK) that implements the extension API. The app
loads it in-process and provides the API, so a source depends on it with
`compileOnly` and doesn't bundle it. The API is on Maven Central:

```kotlin
// settings.gradle.kts: mavenCentral() in dependencyResolutionManagement
dependencies {
    compileOnly("io.github.kemurixd:saikou-neo-extension-api:5")
}
```

The version is the API version, `ExtensionApi.VERSION`. Build with Kotlin 2.2
or newer, as the template does.

The source names its class and API version in its manifest:

```xml
<application android:label="My source">
    <meta-data android:name="ani.saikou.neo.extension.api" android:value="5" />
    <meta-data android:name="ani.saikou.neo.extension.class" android:value="com.example.MySource" />
</application>
```

`MySource` implements `SourceExtension` and has a constructor with no
arguments. The app loads sources built for its API version or an older one
that's still compatible. Because sources run inside the app, their licence has
to be compatible with GPL-3.0.

## Credits

| What | From |
| --- | --- |
| Anime information | [AniList](https://anilist.co), [AniZip](https://ani.zip), filler and recaps from MyAnimeList through Tenrai, air times from [AnimeSchedule.net](https://animeschedule.net), and watch orders from [Chiaki](https://chiaki.site) |
| Artwork | [TMDB](https://www.themoviedb.org), [fanart.tv](https://fanart.tv) and [TheTVDB](https://thetvdb.com) |
| Ratings | AniList, [MyAnimeList](https://myanimelist.net) through [Tenrai](https://api.tenrai.org), and IMDb and Rotten Tomatoes through [OMDb](https://www.omdbapi.com) |

This product uses the TMDB API but is not endorsed or certified by TMDB. See
[CREDITS.md](CREDITS.md) for what each service provides and its terms.

## Contributing

Read [CONTRIBUTING.md](CONTRIBUTING.md) for how to build the app and open a
pull request. Video sources aren't accepted here.

## Licence

[GPL-3.0-only](LICENSE). Libraries, fonts and other third-party material keep
their own licences; see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

Using the app means agreeing to the [disclaimer and terms of use](DISCLAIMER.md).
See also the [privacy policy](PRIVACY.md).

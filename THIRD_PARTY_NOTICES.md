# Third-party notices

Saikou Neo's own code is licensed under [GPL-3.0-only](LICENSE). Everything
listed here keeps its own licence.

Both apps carry these files, and the full licence texts under `licenses/`, in
their APK assets under `legal/`.

## Libraries in the apps

| Library | Authors | Licence |
| --- | --- | --- |
| AndroidX: Activity, Compose, Compose for TV, Core, Lifecycle and their AndroidX dependencies | The Android Open Source Project | [Apache-2.0](licenses/Apache-2.0.txt) |
| Kotlin standard library, kotlinx.coroutines, kotlinx.serialization and atomicfu | JetBrains and contributors | [Apache-2.0](licenses/Apache-2.0.txt) |
| JetBrains annotations | JetBrains | [Apache-2.0](licenses/Apache-2.0.txt) |
| OkHttp and Okio | Square, Inc. | [Apache-2.0](licenses/Apache-2.0.txt) |
| Conscrypt, which includes BoringSSL (used on Android 9 and older) | The Android Open Source Project and the BoringSSL authors | [Apache-2.0](licenses/Apache-2.0.txt) |
| Guava ListenableFuture | The Guava authors | [Apache-2.0](licenses/Apache-2.0.txt) |
| JSpecify annotations | The JSpecify authors | [Apache-2.0](licenses/Apache-2.0.txt) |
| Coil | Coil Contributors | [Apache-2.0](licenses/Apache-2.0.txt) |
| Apollo Kotlin | Apollo Graph, Inc. | [MIT](licenses/Apollo-Kotlin-MIT.txt) |
| uuid | Ben Asher | [MIT](licenses/uuid-MIT.txt) |

## Fonts

| Font | Authors | Licence |
| --- | --- | --- |
| Atkinson Hyperlegible Next | The Atkinson Hyperlegible Next Project Authors | [SIL OFL 1.1](licenses/fonts/AtkinsonHyperlegibleNext-OFL.txt) |
| Bricolage Grotesque | The Bricolage Grotesque Project Authors | [SIL OFL 1.1](licenses/fonts/BricolageGrotesque-OFL.txt) |
| Geist and Geist Mono | The Geist Project Authors | [SIL OFL 1.1](licenses/fonts/Geist-OFL.txt) |
| Space Grotesk | The Space Grotesk Project Authors | [SIL OFL 1.1](licenses/fonts/SpaceGrotesk-OFL.txt) |

The TV app is set in Geist, with Geist Mono for codes. Each bundled file joins
the project's own Latin, Vietnamese and Cyrillic subsets into one, with the
letters unchanged. Atkinson Hyperlegible Next, unchanged, is a font viewers can
choose for subtitles, and the phone app is set in it and Bricolage Grotesque.
The TV banner draws "Saikou Neo" in Space Grotesk as
outlines. No Space Grotesk font file is shipped.

## Artwork

The Signal icon and TV banner are original Saikou Neo artwork. They are covered
by the project licence. Preview builds use the same artwork in green. No anime artwork or stock images are bundled.

The Details screen shows the AniList, MyAnimeList, IMDb and Rotten Tomatoes
logos beside their ratings. They're trademarks of their owners, drawn from each
site's own logo, and used only to say where a rating comes from. See
[CREDITS.md](CREDITS.md).

## Build tools

The Gradle wrapper (`gradlew`, `gradlew.bat` and `gradle/wrapper/`) is from the
Gradle project under Apache-2.0. Build and test tools such as JUnit and
Robolectric are not shipped in the apps.

## When dependencies change

Adding or upgrading a runtime library means checking its licence and updating
this file in the same pull request.

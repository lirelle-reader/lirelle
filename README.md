<p align="center"><img src="art/lirelle.svg" width="128" alt="Lirelle"></p>

# Lirelle

<p>
  <a href="https://github.com/lirelle-reader/lirelle/actions/workflows/release.yml?query=branch%3Amain"><img src="https://img.shields.io/github/actions/workflow/status/lirelle-reader/lirelle/release.yml?branch=main&amp;label=main" alt="State of the checks on main"></a>
  <a href="https://github.com/lirelle-reader/lirelle/releases/latest"><img src="https://img.shields.io/github/v/release/lirelle-reader/lirelle" alt="Latest release"></a>
  <a href="https://play.google.com/store/apps/details?id=app.tfdn.lirelle"><img src="https://img.shields.io/badge/Google_Play-Lirelle-34A853?logo=googleplay&amp;logoColor=white" alt="Get it on Google Play"></a>
  <a href="https://apps.apple.com/app/lirelle/id6848706037"><img src="https://img.shields.io/badge/App_Store-Lirelle-0D96F6?logo=apple&amp;logoColor=white" alt="Download on the App Store"></a>
  <a href="#requirements-and-install"><img src="https://img.shields.io/endpoint?url=https://raw.githubusercontent.com/lirelle-reader/lirelle/badges/downloads.json" alt="Downloads"></a>
  <a href="#supporting-lirelle"><img src="https://img.shields.io/badge/Sponsor-Lirelle-EA4AAA?logo=githubsponsors&amp;logoColor=white" alt="Sponsor Lirelle"></a>
</p>

Books, comics and audiobooks from your own [BookOrbit](https://github.com/bookorbit/bookorbit),
[Komga](https://github.com/gotson/komga), [Audiobookshelf](https://github.com/advplyr/audiobookshelf) or
[Kavita](https://github.com/Kareadita/Kavita) server, on Android and iOS.

Lirelle is a client: it signs in to a server you or a friend runs, and reads, shows and plays what that server holds.

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" width="200" alt="The home screen">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" width="200" alt="A page of Alice's Adventures in Wonderland, with an illustration by John Tenniel">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.jpg" width="200" alt="Read-along: the sentence being read is highlighted">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.jpg" width="200" alt="A page of Pepper&amp;Carrot">
</p>
<p align="center"><a href="https://www.youtube.com/watch?v=NtrIebKgAYQ">Watch the 40-second overview video</a></p>
<p align="center"><sub>Pepper&amp;Carrot art: David Revoy, <a href="https://www.peppercarrot.com">www.peppercarrot.com</a> (CC BY 4.0).
Books and audiobooks from Standard Ebooks and LibriVox, in the public domain. See <a href="fastlane/CREDITS.md">the credits</a>.</sub></p>

## What it does

- **Four kinds of servers**: BookOrbit, for everything below; Komga, for comics, EPUBs and PDFs; Audiobookshelf, for
  audiobooks and books; Kavita, for books, comics and manga. Each server and account is a profile of its own, and their
  data are kept apart; you switch from one to the other in two taps, from the profile button of the home screen.
- **Books**: EPUB, MOBI, AZW/AZW3 and FB2, paged or scrolled, with bookmarks, highlights, notes and search.
- **A reader to your liking**: themes (light, sepia, dark, black), fonts (serif, sans-serif, one made for dyslexic
  readers, or the book's own), text size, line spacing, margins, alignment and hyphenation, a header and a footer of
  your choice, configurable page-turn animations (slide, cover, fade, or none), brightness and page-turn gestures,
  volume keys (Android).
- **Comics and manga** (CBZ, CBR, CB7) **and page-based documents** (PDF, DjVu): fit to the page or the width, two
  pages side by side, configurable page-turn animations (slide, cover, fade, or none), left-to-right or right-to-left
  reading set per series, and page notes on comics and DjVu (on BookOrbit); comics can also be read vertically (a
  continuous scroll, for webtoons).
- **Comics panel by panel**: the panels are found on the device, with no server work and no editing by hand, and are
  shown one after the other; a page that does not cut well is shown whole.
- **Audiobooks**, with read-along for the books that carry it, audio bookmarks, playback speed and a sleep timer.
- **Chromecast (Android)**: cast audiobooks (online and downloaded offline) to Chromecast, Google TV and Google Home / Nest
  speakers over an open-source CastV2 client, with no Google Play Services required.
- **Smartwatch companion apps (Wear OS 5+ & Apple Watch / watchOS 10+)**: send audiobooks and read-along narrations to
  your paired smartwatch for standalone offline Bluetooth listening (chapters, playback speed, sleep timer) with
  progress and listening sessions synced back to your server — using BookOrbit `watch-downloads` tickets over Wi-Fi
  when available, or an automatic fallback (100 % open-source phone-to-watch local relay on Android with no Google Play
  Services required; `WatchConnectivity` file transfers on Apple Watch). Watch UI stays hidden on iPad and on phones
  without a paired watch.
- **In the car, with Android Auto (Android)**: the audiobooks and read-along books of the open profile — the Home rows, the
  audio library and its series, downloaded books, search, and switching profiles from **More → Profiles** when at
  least two qualifying profiles exist (BookOrbit or Audiobookshelf accounts, plus the active profile if it has no
  audio). A build installed outside Google Play shows in Android Auto once "Unknown sources" is turned on in
  Android Auto's developer settings.
- **Offline**: download books, comics and audiobooks to read and listen without a network; your progress is sent to
  the server when the network is back.
- **Reading history**, per-book reading sessions, progress timeline and completion estimate (on BookOrbit), optional
  CAWPILE ratings when enabled in your BookOrbit 3.13+ account settings, and the progress made on your other devices.
- **One library at a time**: when your server has several libraries, the Library's title lets you choose which one
  to browse; each profile remembers its choice.
- **Editions**: the page of a book lists the other editions of its work (another language, the audiobook, another
  printing), with their names and your progress in each from BookOrbit 3.10.0.
- **Secondary text formats (BookOrbit)**: when a book carries several text or page-based formats (such as EPUB and
  MOBI, or EPUB and PDF), pick which one to read online from the format selector under **Read** or open any readable
  file directly from **Files**, each keeping its own progress. Offline downloads stay scoped to the primary format.
- **Reading journal**: dated reflections and optional quotes per book from the book page, the EPUB reader (including
  pre-filled quotes from text selections), the comics/PDF reader, and the audiobook player (create, edit, trash,
  restore, and permanently delete) when connected to a BookOrbit server with open journal routes.
- **Spoiler-free Story Guides**: chapter recaps, characters, places, groups, and relationships scoped strictly to your
  current reading position (with unrevealed aliases kept separate), available from both the EPUB reader and the book
  page when connected to a BookOrbit server with open Story Guide routes.
- **Reading statistics and Year in Review**: activity snapshot, annual heatmap calendar with daily sessions, weekly
  rhythm, time by genre, and an annual retrospective (reader profile, monthly activity, highlight of the year, and top
  books, authors, and genres) from the History screen when connected to a BookOrbit server with open statistics routes.
- **Reading achievements and celebrations**: tiered achievement catalogue grouped by progression series, category and
  status filters, actionable hints with recommended books, and unlock celebration modals when connected to a BookOrbit
  server (catalogue and hints work on standard servers; celebrations require open attested routes).
- **Global Notebook and custom annotation color names**: library-wide stream of highlights, reading journal entries,
  bookmarks, and reviews with search, type/color/starred filters, per-book grouping, daily & shuffled highlight review,
  "On this day" memories, and synced custom highlight color names shown in both the Notebook and the EPUB reader when
  connected to a BookOrbit server with open Notebook routes.
- **TTS read-along (on-device & server-side)**: read any plain EPUB aloud with synchronized paragraph and word
  highlighting, voice previews, speed controls, background playback, and mini-player controls — using your device's
  built-in voices on every server and offline, or optional BookOrbit server-side TTS (such as Kokoro) when available.
  For more natural on-device voices, download Enhanced or Premium voices in iOS **Settings → Accessibility → Spoken
  Content → Voices**, or additional offline voice packs in Android's **Text-to-speech output** settings.
- **English and French**, and layouts made for phones and tablets (Android, iPhone, and iPad).

## What it does not do

- It is not a server: you need a BookOrbit, Komga, Audiobookshelf or Kavita server.
- It does not read files outside a server, and has no store, no purchases and no DRM.
- It does not manage the library (metadata, imports): that is the server's job.
- It does not mix several servers in one library: each profile shows its own.
- With Komga, there are no audiobooks, no bookmarks, highlights or notes, and no ratings; reading an EPUB or a PDF and
  downloading need the account's File Download role.
- With Audiobookshelf, it plays audiobooks and reads books (EPUB, MOBI, AZW3 and PDF): comics (Komga or Kavita are the
  servers for comics), podcasts and supplementary files are not supported; there is no read-along, no bookmarks,
  highlights or notes in books, no notes on audio bookmarks, no ratings, and no server transcoding; listening again to a
  finished audiobook clears its finished mark on the server, so it leaves the History until it is finished again;
  downloading needs the account's download permission.
- With Kavita, there are no audiobooks, no bookmarks, highlights or notes, and no ratings; reading an EPUB and
  downloading need the account's Download role.
- Cars with Android built in (Android Automotive) are not supported.
- It runs on Android 14 or later, and iOS 18 / iPadOS 18 or later.
- On iOS and iPadOS, Chromecast and CarPlay are not supported yet.

## Built with AI

Lirelle is developed with AI: most of its code is written by AI tools under the maintainer's direction, and every
change is reviewed and tested on real devices by a human before it ships. Contributions follow the same idea: see the
[AI policy](CONTRIBUTING.md#ai-policy).

## Requirements and install

- **Android**: Android 14 or later (Wear OS 5 or later for the smartwatch companion app). Books need Android System WebView 120 or later, which the Play Store keeps up to date.
- **iOS, iPadOS, and watchOS**: iOS 18 or iPadOS 18 or later (watchOS 10 or later for the Apple Watch companion app).
- A BookOrbit server, 3.8.0 or later, a Komga server (tested with Komga 1.30), an Audiobookshelf server, 2.26 or later
  (tested with Audiobookshelf 2.26.3 and 2.38.0), or a Kavita server, 0.8.9 or later (tested with Kavita 0.9.1.4). The
  editions of a book are grouped from BookOrbit 3.10.0; half-star ratings, rating a book from its page, series
  volumes, chapters, issues and comic runs, and comic and DjVu page notes require BookOrbit 3.11.0 or later.
- On BookOrbit and Audiobookshelf, sign in with your password or through the server's identity provider in your browser
  (passkeys work; Audiobookshelf uses `lirelle://oauth` when allowed in the server's redirect URIs, else
  `audiobookshelf://oauth`).
- On Komga and Kavita, sign in with your password, through the server's identity provider, or with a key pasted from
  the server's settings; a passkey cannot be used through the provider inside the app: paste a key instead.

### Stable releases (recommended)

- **Android**: install from [Google Play](https://play.google.com/store/apps/details?id=app.tfdn.lirelle), or download
  the signed APK (`lirelle-<version>.apk`, plus `lirelle-wear-<version>.apk` for Wear OS watches) from the
  [latest release](https://github.com/lirelle-reader/lirelle/releases/latest) on GitHub. To get
  new releases automatically outside Google Play, add the repository to
  [Obtainium](https://github.com/ImranR98/Obtainium). Google Play and all GitHub APKs use the same signing key, so you
  can switch between them without reinstalling.
- **iOS and iPadOS**: install from the [App Store](https://apps.apple.com/app/lirelle/id6848706037) on iPhone and iPad.

### Beta channel (pre-releases from `main`)

Pre-release candidates promoted from `develop` to `main` ahead of each stable release:

- **Android**: join the public beta (Open Testing) on
  [Google Play](https://play.google.com/store/apps/details?id=app.tfdn.lirelle), or download a `beta-*` pre-release APK
  from the [GitHub releases page](https://github.com/lirelle-reader/lirelle/releases) (in Obtainium, enable
  pre-releases, filter release titles by `\(beta\)$`, and enable fallback to older releases so newer alphas are
  skipped).
- **iOS and iPadOS**: join the open [TestFlight public beta](https://testflight.apple.com/join/1EjFu2kc) on iPhone and
  iPad.

### Alpha channel (development builds from `develop`)

Every merge to `develop` builds an Android `alpha-*` pre-release APK on the
[GitHub releases page](https://github.com/lirelle-reader/lirelle/releases): signed with the same key, intended for early
testing and not a stable release. Alpha builds on iOS are distributed to internal testers only.

## Building

It needs a JDK 25 that has `jlink` (the one shipped with Android Studio does) and the Android SDK.

```
export JAVA_HOME=/path/to/jdk ANDROID_HOME=/path/to/android/sdk
./gradlew -Dorg.gradle.java.home="$JAVA_HOME" assembleDebug
```

The checks are `detekt`, `lintDebug` and `testDebugUnitTest`, with the same command.

For iOS, open `iosApp/Lirelle.xcodeproj` in Xcode (on macOS with JDK 25 and the Android SDK configured) and run the
`Lirelle` scheme.

## Contributing

Issues and pull requests are welcome: read [CONTRIBUTING.md](CONTRIBUTING.md) first. To report a vulnerability, see
[SECURITY.md](SECURITY.md). Everyone taking part follows the [code of conduct](CODE_OF_CONDUCT.md). What the app does
with your data is in the [privacy policy](PRIVACY.md).

## Supporting Lirelle

Lirelle is free and open source, with no ads, no tracking, and no in-app purchases. If you find it useful and would
like to help cover its running costs (Apple Developer membership, development tools, and test infrastructure), you can
support the project through [GitHub Sponsors](https://github.com/sponsors/foux) or
[Liberapay](https://liberapay.com/foux).

## Licence

Lirelle is free software, under the [GNU General Public License](LICENSE), version 3 or (at your option) any later
version. Copyright © 2026 François-Xavier Payet and contributors.

Some files come from other projects under their own licences (the reading engine under MIT, the reading fonts under
the SIL Open Font License, the Gradle wrapper under the Apache License 2.0): [`REUSE.toml`](REUSE.toml) says which,
and their texts are in [`LICENSES/`](LICENSES/).

Lirelle is not affiliated with BookOrbit, Komga, Audiobookshelf or Kavita.

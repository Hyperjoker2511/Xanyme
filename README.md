<p align="center">
  <img src="assets/icon.png" width="128" height="128" alt="Xanyme icon">
</p>

<h1 align="center">Xanyme</h1>

<p align="center">
  An anime app for Android TV and phone — your library, progress and
  watch history in one place, with AniList sync and episodes from
  sources you add yourself.
</p>

<p align="center">
  <strong>Android TV &amp; phone</strong> · Android 8.0 or newer · Bring your own sources
</p>

💬 Join the Telegram group for updates, help and suggestions: https://t.me/xreader_xanyme

## Screenshots

<p align="center">
  <img src="docs/screenshots/home.jpg" alt="Xanyme Home on TV">
</p>

<p align="center">
  <img src="docs/screenshots/phone-home.jpg" alt="Xanyme Home on phone" width="360">
</p>

## Features

**Home**

- A full-screen hero with rotating featured anime — Play, My List and
  More Info right on the artwork
- Rows for Continue Watching, Upcoming, Popular, Trending,
  recommendations and genres
- Browse and search from Home, with Sources as its own door
- A History page on the nav bar, alongside Continue Watching

**Anime pages**

- A premium Details page: the full-size poster on the left, title
  and story on the right, in one normal scroll — the poster
  scrolls away with the page, it never shrinks or stays pinned
- Rounded Play, Trailer, Download and status buttons, with your
  progress, status and score on the page
- Five tabs — Overview, Episodes, Sources, Related and
  Recommendations — opened with a tap or the remote's OK button
- A complete episode list with thumbnails, titles, summaries,
  durations and watched state
- Related shows covering every season of a series, with
  Recommendations in its own tab
- A trailer button when AniList has one, plus tags and airing
  information

**Player**

- Pause and play from the centre button, media keys, and skip
  forward/back by the amount you choose
- Skip intro and skip song prompts
- Switch source mid-episode and continue from the same place, with
  your chosen source carried into the next episode
- An episode list inside the player, grouped playback settings, and
  volume remembered between episodes
- Or watch in another player app you have installed, chosen from
  a simple list on TV — subtitles and your place are passed over
  when that player accepts them

**Navigation**

- A floating nav rail built for the remote — every section is one
  move away

**Sources, downloads and sync**

- The Sources door shows only the sources you have installed;
  Manage Sources is where you add, update, enable, disable or
  remove them
- Add your own sources from repositories you choose, or from a
  source file you pick inside the app — no sideloading needed
- Auto source picking with failover and an on-screen note when the
  source changes
- Download episodes from plain, unprotected streams for offline
  watching
- Two-way AniList sync, including On hold and Dropped lists

## Install

1. Download the latest APK from the
   [Releases page](https://github.com/Hyperjoker2511/Xanyme/releases).
2. Install it on your Android TV or phone (Android 8.0 or newer). You
   may need to allow installing from your file manager or browser.
3. Updating? Install the new version over the old one — your library,
   progress and settings stay.

## About sources

Xanyme is a player and library for sources you choose. AniList
provides the catalogue information (titles, artwork, episode lists);
the episodes themselves come from sources you add and install
yourself. Each installed source can be enabled or disabled whenever
you like.


## Support and community

💬 Telegram group: https://t.me/xreader_xanyme. That is where
updates, help and suggestions for Xanyme and Xreader happen.

🐛 Found a bug, or a source that stopped working? Please open a
[GitHub issue](https://github.com/Hyperjoker2511/Xanyme/issues) and
include the app version, the source name and where it came from, the
anime and episode, and what happened. A short screen recording
helps a lot.

## For developers: fork and contribute

Xanyme is open source (MIT), and we try to keep it easy to fork.

[`CODEMAP.md`](CODEMAP.md) is one page showing where playback, the
resolver, sources, Details and Settings live.
[`CONTRIBUTING.md`](CONTRIBUTING.md) covers the requirements,
building from source, the project structure, how to add a feature or
a source, what testing and proof we expect, and the pull-request
rules.

To get started, install JDK 17 and Android SDK 36, then run
`./gradlew assembleDebug`. One warning before you upgrade any
libraries: Xanyme hosts Aniyomi-style extensions, so the Kotlin,
coroutines, OkHttp, jsoup and Media3 versions are pinned to the
extension contract. Read `CONTRIBUTING.md` before bumping them, or
every source can break at once.

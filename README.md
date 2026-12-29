# IFL Gamecast — Android app

A native Android client (Kotlin, Jetpack Compose, Material 3) for the [IFL Gamecast](https://github.com/Soms-IFL/Gamecast) public API,
built for the Season 5 Gamecast: two conferences (OFC and RFC), 24 clubs and a conference playoff bracket.
It talks to a Gamecast server (default `https://iflgamecast.colebolebole.xyz`, changeable in Settings) and needs no API key.

Download the latest APK from [Releases](https://github.com/Soms-IFL/Gamecast-Android/releases/latest) (Android 8.0 or newer).

## Features

- **Look:** the broadcast style of the Season 5 site: navy pages and panels (cool grey in light mode), a blue accent, red for live, gold for
  champions, bold italic condensed headings, club crests and pill controls. The header slides away as you scroll down and returns as you
  scroll up.
- **My club:** pick a club and its colour becomes the app's accent; its games are starred and its title chances show on Home.
- **Sections:**
  - **Home:** score ticker, the live game (or the next one with a countdown), a headlines carousel written from results, streaks and
    champions, a crest panel for each conference, your club's title chances, coming up and latest results.
  - **Scores:** every week and the playoffs, filtered by All / OFC / RFC / My club. A game page has the summary (line score, scoring,
    inactive players, saved replay video), play-by-play and box score.
  - **League:** standings by division or conference with playoff seeds, the bracket (semifinals and conference title in each conference,
    then the IFL Bowl) and title odds.
  - **Stats:** season leaders and the league record book (each record links to its game and, for single plays, the replay).
  - **Clubs:** all clubs by conference and division, club pages with home field, roster, injuries and schedule, and retired players with careers.
  - **Timeline:** the league's story, from the founding eight to the split, with every IFL Bowl to replay.
  - **Seasons:** browse any archived season; game and replay links remember their season.
- **Game viewer:** watch the live broadcast in sync, or replay any finished game from any season. The Gamecast game engine
  (`android/app/src/main/assets/sim/engine.js`, MIT, © Soms-IFL) runs inside an embedded QuickJS interpreter, and the field, ball, routes,
  scoreboard, win probability and play-by-play are drawn natively on a Compose Canvas. Speeds up to 10×, a play-by-play scrubber,
  fullscreen, score celebrations with the scoring club's crest and a result screen.
- **Playoff odds:** each club's chance to make the playoffs, win its conference, reach the IFL Bowl and win it, simulated from the engine's
  pre-game win model over the rest of the season and the bracket (`assets/sim/glue.js`).
- **Notifications in sync with the broadcast:** pick all games or any set of clubs. Alerts use exact alarms, and from just before a followed
  game's kickoff a foreground service follows the server's live stream (`/api/v1/games/live/stream`), so the kickoff alert arrives when the
  game actually starts, the live score updates after every play and the final score arrives as the game ends. Scores can follow every
  game you picked or just one club. Alarms are restored after a reboot.
- **Your own server:** point the app at any Gamecast server in Settings. https works anywhere; plain http is accepted for a server on this device or network (localhost, 192.168.x.x, 10.x.x.x, the emulator's 10.0.2.2). "Use official server" switches back.
- **Updates:** checks this repository's GitHub releases and can download (checksum-verified) and install a newer version from Settings.
- **Tablets and foldables:** navigation rail and two-pane Home, Game, Club and viewer layouts.
- **Speed:** requests run in parallel, responses are cached (slow-changing ones on disk, shown at once on the next launch), crests are
  pre-loaded after launch.

See [CHANGELOG.md](CHANGELOG.md) for what changed in each release.

## Requirements

- Android 8.0 (API 26) or newer.
- To build: JDK 17 and the Android SDK (platform 34, build-tools 34). The Gradle wrapper is included.

## Build

```powershell
cd android
./gradlew assembleRelease        # app/build/outputs/apk/release/app-release.apk
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # unit tests
```

Set `ANDROID_HOME` (or put `sdk.dir=...` in `android/local.properties`). The release build is shrunk and signed with the debug key,
so it installs directly for sideloading; use your own keystore for anything you distribute.

## Tests

`testDebugUnitTest` parses real server responses (fixtures in `android/app/src/test/resources`) with the app's own parsers and covers
Season 5 data (conferences, playoff rounds, club ids that differ from their abbreviation), notification planning and wording, the record
book, the updater and the viewer's animation maths.

## Project layout

```
android/
  app/src/main/java/com/iflgamecast/app/
    MainActivity.kt          app shell: header, navigation, sheets
    Screen*.kt, Timeline.kt  Compose screens (Home, Scores / game page, League / Clubs / Stats, Timeline)
    Records.kt, Careers.kt   record book, careers and retired players
    Sheets.kt                player, season and settings sheets
    Watch.kt                 game viewer (live + replay, Canvas field, fullscreen)
    Ui.kt, Theme.kt          shared components and the colour / type / shape system
    Sim.kt, Data.kt          QuickJS bridge, replay and odds loaders
    Api.kt, Models.kt        API client (with caching) and parsers; TeamData.kt builds club pages
    LiveFeed.kt              the server's live stream, and the feed that keeps Home current
    LiveService.kt, GameAlarms.java, GameAlarmReceiver.java, NotifyText.java, Notifications.kt   game notifications
    Updater.kt, UpdateUi.kt  in-app updates from GitHub releases
  app/src/main/assets/sim/   engine.js (game engine), glue.js (simulate / odds entry points), ENGINE-LICENSE.txt
  app/src/test/              unit tests and captured API fixtures
```

## Notes

- The viewer needs each game's seed, which the public API deliberately doesn't expose. The app reads it from the server's own data
  endpoints (`/api/state`, `/api/history/N`), which are not part of the stable `/api/v1` contract.
- The bundled engine is the server's engine with its `??` and `?.` rewritten for the embedded interpreter. If the server's engine changes,
  replace `engine.js` the same way; each game's `simVersion` picks the rules it was played under.
- The server's `GET /api/v1/teams/{id}` only accepts three-letter ids, so four Season 5 clubs (`OC1`, `OE1`, `OE2`, `RE2`) get their club
  page assembled from other endpoints.
- Server addresses must be `https`, except plain `http` for localhost and private-network addresses (the app refuses http for anything else).

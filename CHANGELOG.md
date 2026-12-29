# Changelog

All notable changes to the IFL Gamecast Android app are documented here.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow [Semantic Versioning](https://semver.org/).

## [Unreleased]

## [1.1.0] - 2026-12-29

### Added
- **Home fields:** each club's page shows the field it plays its home games at and the town it's in. Clubs that share a field also show whose
  it is, and past seasons show the field used that season.

## [1.0.7] - 2026-12-27

### Changed
- **Live scores on Home are instant:** the score strip and the live game on Home now follow the server's live stream, so a score, a play, a
  kickoff or a final shows about when it airs instead of at the next check (up to 4 seconds for plays, 15 for a kickoff). If the stream is
  down, Home checks every 3 seconds during a game.
- Home and Scores stop using data while the app is in the background, and catch up at once when you come back.

### Fixed
- **Finished games on Home** go straight to the results. They used to disappear from the score strip for up to 15 seconds.
- **Missed final score alerts:** if the connection dropped just as a followed game ended, its final score was never sent.
- **Live score notification** no longer goes back to "Connecting to the live broadcast…" when you open the app during a game, and the
  service no longer reconnects non-stop when the server keeps closing the stream, or restarts every second for an overdue game.
- "1st & 10" no longer shows during the coin toss, kickoffs, extra points and after the final whistle.
- Conference standings number the clubs within the conference, not by their place in the whole league.
- Injuries and two-point conversions are labelled once in the play-by-play, and safeties and two-point scores get the scoring colour.
- A game page keeps updating at live speed after a failed request, and picks up the kickoff sooner.
- Home keeps its place when a game starts or ends, title chances stay up while they are recalculated, a finished season is no longer
  called "Playoffs under way", and checking for updates no longer discards one that is ready to install.

## [1.0.6] - 2026-12-26

### Fixed
- **Tabs that did nothing or opened the wrong page:** after opening a game from Home, tapping Home left you on the game, and a tab could
  bring back a club or game page you had opened from it earlier. Tapping a tab now always opens that tab.
- **"Waiting for your next game to start" after turning game alerts off** during a game: the live score notification now goes away as soon
  as alerts are off (or none of the teams you pick is playing).
- **Score strip on Home** stays at the live game. It moved one game along each time you came back to Home, hiding the live one. Coming back
  to Home during a game also no longer flashes "Up next" first.
- **Missed alerts for games running late:** opening the app while a followed game was overdue (the one before it ran long) dropped its alerts.
- **Live scores on the Scores page** update every 10 seconds as intended, instead of every 20.
- **Game alerts switch** looked off after allowing notifications in Android settings and turning it on.
- **Test notifications** open the app instead of a "Not found" page, and the live score sample can be swiped away.
- **Headlines** keep rotating after you swipe them.
- Win probabilities always add up to 100%, the team with fewer penalties is the one highlighted in the box score, the IFL Bowl is no longer
  named twice in the viewer, ties show in archived standings, and the notes under the standings and odds fit seasons before the
  conference split and seasons that are over.

## [1.0.5] - 2026-12-21

### Changed
- **New logo:** the app icon and the logo in the app are now the new IFL shield, drawn as a vector so it stays sharp at every size.
  The app icon sits on a navy background.
- **Faster team logos:** logos saved on your device are always shown straight away; ones older than a week are refreshed in the
  background instead of every logo expiring at once each week. At startup the small logos load before the large ones, no logo is
  downloaded twice, and the conference crests load too, so they no longer flash a placeholder tile.
- Logos saved by earlier versions are cleared once, so they download again after updating.

## [1.0.4] - 2026-12-21

### Fixed
- **Empty Scores, Standings and Clubs pages:** with the OFC, RFC or "My club" filter picked, switching to a season before the conference
  split (or clearing your club) hid every game or club, and the filter buttons were gone so it couldn't be undone. A filter that no longer
  applies now falls back to showing everything.
- **Viewer play-by-play:** scoring plays are tinted in the scoring team's colour again.
- **"Watch again" / "Replay"** now start the replay from kickoff instead of waiting for another tap on Play.
- **Viewer crash** when a replay link pointed at a play in a game with no plays.
- **Kickoff alerts for games you no longer follow:** a leftover alarm could still send one when the backup polling path handled it.
- **Update check:** numbered pre-releases are compared as numbers (`alpha.10` is newer than `alpha.9`).
- Reopening the app after Android had closed it in the background no longer jumps back to the game from the notification that opened it.
- The "Up next" notification no longer reads "null @ null" when the server leaves out a team.

## [1.0.3] - 2026-12-14

### Added
- **Local servers over http:** the server address can now be a plain `http` server on your own device or network: `localhost`, `127.x`,
  `192.168.x.x`, `10.x.x.x`, `172.16–31.x.x`, `*.local`, or `10.0.2.2` (how the Android emulator reaches your computer). A bare local
  address such as `192.168.1.20:3000` is completed with `http://`; everything else still defaults to `https`. Plain http is refused for
  any other address, and the update check and downloads always use https.
- **Use official server:** a button in Settings → Server that switches back to the official Gamecast server
  (`https://iflgamecast.colebolebole.xyz`). Settings also says which server you are on.

## [1.0.2] - 2026-12-13

### Changed
- **The header hides while you scroll:** the top bar slides away as a page scrolls down and comes back as soon as it scrolls up.
- **README** rewritten for the redesigned app.

### Fixed
- **Cropped text:** the header wordmark ("IFL GAMECAST"), page titles ("LEAGUE HO…") and the headline cards' titles and buttons were cut off,
  especially with a large system font size. Titles can now wrap, cards grow to fit, the season chip is a compact trophy, and very large
  font sizes are capped at 115% so the condensed type fits its boxes. Clubs shows two columns on phones again.
- **"No game P-SF1 in season 5":** after watching an archived season's replay, switching back to the current season and opening Scores
  reopened that replay as a current-season game. Game and replay links now carry their season, and tabs start over after a season switch.

## [1.0.1] - 2026-12-13

### Fixed
- **"Unknown endpoint" on some club pages:** the server's `GET /api/v1/teams/{id}` only accepts three-letter ids, so Fillmore Park (`OC1`),
  Bordenville (`OE1`), Syndicate (`OE2`) and Mt. Lebanon (`RE2`) failed to open. Their pages are now built from the teams list, the
  standings, the club's games and the season's rosters and injuries.

## [1.0.0] - 2026-12-13

The first full release: the app rebuilt for the Season 5 Gamecast (two conferences, 24 clubs), with notifications that keep pace with the broadcast.

### Changed
- **New design:** the look of the Season 5 site. Navy pages and panels (cool grey in light mode), a blue accent (or your club's colour),
  bold italic headings, club crests shown as they are, rounded panels and pill controls.
- **New sections:** Home, Scores, League, Stats and Clubs.
  - **Home:** the live game (or the next one, with a countdown), a headlines carousel written from the latest results, streaks and
    champions, a panel per conference with every club's crest by division, your club's title chances, coming up and latest results.
  - **Scores:** week pills (a red dot marks a week with a game on), filters for All / OFC / RFC / My club, playoff games grouped by round.
  - **League:** standings by division or by conference (playoff seeds marked), a bracket per conference (1 v 4, 2 v 3, conference title)
    ending in the IFL Bowl, and title odds.
  - **Clubs:** all clubs by conference and division, plus retired players.
- **Notifications are in sync with the broadcast.** Alerts use exact alarms (granted at install on Android 13+), and from just before
  a followed game's kickoff the app follows the server's live stream: the kickoff alert goes out when the game actually starts (even if
  the game before it ran long), the live score updates after every play, and the final arrives as the game ends. Previously alerts could
  be minutes late and the live score was refreshed only every 45 seconds (less often while the phone slept).

### Added
- **Season 5 support:** the OFC and RFC conferences, conference playoff rounds, club ids that differ from their abbreviation (Fillmore Park
  is `OC1` but shows as FPF), and per-game simulation versions. The bundled game engine is the site's new one, so Season 5 games replay
  exactly as they aired (checked against the server's results).
- **Playoff odds for the new bracket:** chances to make the playoffs, win the conference, reach the IFL Bowl and win it.
- **Timeline:** the league's story: the founding eight, every champion (with the Bowl to replay), the split, and the season in progress.

## [0.4.3-alpha] - 2026-12-11

### Fixed
- **Replaying a game from the Records tab played a different game:** game ids (W6G6…) repeat every season, and the Watch button on a game page
  opened the replay without the page's season, so it played that id from the season being browsed. It now keeps the game's own season.

## [0.4.2-alpha] - 2026-12-11

### Fixed
- **Cropped "TOUCHDOWN" in the score graphic:** the call and the score line were sized from an estimated text width, which was too small for
  wide letters, so the last letters were cut off. They are now measured with the real font and shrunk to fit.

## [0.4.1-alpha] - 2026-12-11

### Fixed
- **"No such season" when watching a record from the current season:** the replay data of the season in progress lives in the server's
  `/api/state`, not in `/api/history/N` (finished seasons only), and a record's link names its season explicitly. A season that history
  doesn't know is now looked up in the current state, so records from the current season replay like any other.

## [0.4.0-alpha] - 2026-12-11

Brings over the Gamecast updates of 10–11 December 2026 that apply to the app (the record book and saved replay videos), and reworks notifications.

### Added
- **Records:** a Records tab next to Leaders shows the league record book (`GET /api/v1/records`): longest plays, best player and team games,
  longest drives, single-season marks, win/loss streaks and titles, and career totals, each top 10 with ties shared. Switch between all-time
  and any season. Tapping a record opens its game (from any season); a record about one play has a Watch button that starts the replay just
  before that play.
- **Replay videos:** when the server has a saved replay video for a finished game (`video` on `GET /api/v1/games/{id}`), the game page shows
  a card with its quality, length and size, and Play (streams in your video player) and Download buttons.
- **Choose which teams' games you hear about:** notifications can cover all games or just the teams you tick (any number, not only your
  favourite). A "My team" shortcut adds your favourite.
- **Scores in notifications:** a live-score notification that updates in place every ~45 seconds with the score, quarter and clock
  ("ARG 14 – 7 MON · Q2 4:12 · Silvers lead Monarchs by 7"), and a final-score notification when the game ends. Choose whose scores to
  show: every game you follow, or one team only (written from that team's side: "Silvers lead by 3"). Kickoff, live score and final score
  can each be switched off, and "Send a test" shows a sample of each.
- Notification taps open the game; a Watch / Replay button on the notification opens the viewer.

- **Updates from inside the app:** Settings has an App updates section that checks this repository's GitHub releases (when the app opens, at
  most every 6 hours, or when you tap Check for updates). A newer version shows a banner under the header and a card with its release notes;
  Download update fetches the APK, checks its SHA-256 against the release's published checksum, and Install hands it to Android's installer
  (the first time, Android asks you to allow this app to install updates). Options: check when the app opens, include pre-releases (every
  release so far is an alpha). Downloads are only accepted from this repository's releases.

### Changed
- Notifications are smarter: one notification per game that evolves from kickoff to live score to final result instead of separate alerts;
  live updates are skipped while the app is open (it already shows them); a game that is already on air when you turn alerts on is picked up;
  moved games are re-timed and finished games stay quiet; old alarms are restored after a reboot, including score tracking for a game in
  progress. Settings from the old "my team only" switch carry over.
- Game and viewer routes can carry a season and a starting play, so records and notifications always open the right game.

## [0.3.0-alpha] - 2026-12-10

Brings over the Gamecast server/site updates of December 2026 (careers, retired players, replay scrubbing, faster loading) that apply to the app.

### Added
- **Retired players:** a new Retired tab next to Teams lists everyone who has left the league (`GET /api/v1/players/former`), grouped by the
  season they left, their last team or position, with a search box. Each row shows the career summary, the seasons played and the peak rating.
- **Player careers:** the player sheet now has a Career section (from `career` on `GET /api/v1/players/{id}`): championships, how the player
  joined (original roster, expansion or draft round and pick), career totals and one row per season with team, rating and key stats.
  Retired players open with their career instead of an error. Servers without the update simply don't show the section, and the Retired tab
  says the server needs updating.
- **Replay scrubbing:** a slider under the field moves through a replay play by play, with a tick at each quarter and a dot in the scoring
  team's colour at every score. There is a Previous play button next to Next play, and tapping a play in the play-by-play jumps back to it.
  The scrubber is also in fullscreen (with the controls).

### Performance
- **Smaller logos:** logos are requested at 128 px (badges) or 256 px (large) from the server's resized copies instead of the full file
  (a 380 KB logo becomes 30 KB), so a first launch downloads far less.
- **Instant Home:** Home opens with what it showed last time and refreshes in the background (the live-game card always waits for fresh data).
- The Games list refreshes every 10 s instead of 20 s, so live scores in it keep up with the game.

## [0.2.6-alpha] - 2026-12-10

### Fixed
- **Live viewer stuck at kickoff:** watching a live game stayed on "Q1 15:00 · Waiting for the next play…" for the whole game. The viewer synced to
  the server's clock from a `now` field that `/api/state` no longer sends, read it as 0 and pinned the playhead at the start. It now takes the
  server time from `/api/v1/status` (`nowMs`), only corrects the phone's clock when the two differ by more than a few seconds, and falls back
  to the phone's clock if the server time can't be read.

## [0.2.5-alpha] - 2026-11-22

### Fixed
- A player out for the season showed "Out 989 more games": the server sent a placeholder length with its season-ending flag set to false.
  Injuries longer than a season's worth of games are now treated as season-ending ("Out for the rest of the season" / "OUT – SEASON").
- Standings showed shortened team names ("Kyleton Polar", "New Southington", "Argiroupolis"): the second word wrapped onto a line that was cut off.
  Names are now shown in full, city over nickname, in the Standings tables and the playoff-odds table. In the Standings tables the team column
  stays in place while the stats scroll sideways, so W-L, PF, PA and DIFF are no longer hidden off the edge.
- The "STANDINGS" label in the bottom bar and side rail was cut off on the right; labels are no longer clipped to their slot.

## [0.2.4-alpha] - 2026-11-22

### Changed
- **New result screen:** when a game ends, both teams' logos and final scores (counting up) are shown, the winner enlarged with a trophy and
  confetti, over a band in the winner's colours that names them ("… WIN"), with "Watch again" for replays. Phones in portrait get a compact
  one-row version.

### Fixed
- In fullscreen, banners such as "FLAG" or "TURNOVER ON DOWNS" crept up into the bottom of the score bug; they now sit clear of it.

## [0.2.3-alpha] - 2026-11-22

### Changed
- **More refined, consistent UI:** every selector is now the same underlined-tab control (Standings views, team and game pages, the box-score team
  switch, plays filter, Teams divisions, Leaders categories) instead of a mix of pill chips and segmented buttons. Buttons and bottom sheets have
  squarer corners to match the cards. Section titles share one style (accent bar and capitals) and Settings groups use small capitalised captions.
  Standings and playoff-odds tables have a grey header band and dividers between rows. The live-game card on Home is flat with a red top edge
  instead of a tinted gradient. The team page's rating tiles and tags use the same corner size.
- **Cleaner fullscreen:** the field now fills the whole screen with a small score bug (teams, scores, quarter, clock, down & distance) at the
  top and the latest play as a caption at the bottom. The controls (play / pause, next play, speed, skip, exit) float over the picture,
  fade away a few seconds after you stop touching the screen and come back with a tap. Overlays keep clear of a display notch.
- **Score celebrations:** touchdowns, field goals, safeties and two-point conversions now play a broadcast-style graphic: the picture dims,
  a band in the scoring team's colours wipes across the field, the team's logo spins in with a ring pulse, the call and the new score slide
  out beside it and confetti bursts from the logo. Turnovers, penalties and quarter breaks get a small banner that drops in and fades out.
  The final-score panel fades in with the winner's logo. The animations follow the playback clock, so they work at any speed, pause with the
  game and restart when you skip to the next play.
- A paused or finished replay no longer redraws every frame.

## [0.2.2-alpha] - 2026-11-22

### Fixed
- **Stuck in landscape:** leaving the viewer's fullscreen mode left the screen locked to landscape and the system bars hidden; both are now restored.
- **Players and ball behind the logo:** the home logo in the middle of the field was a view drawn on top of the field; it is now painted on the
  turf, so the players, routes and ball pass over it.
- A game that moved to a later start time lost its alert after a reboot (the old time was restored); the new time is now stored.
- The check mark on a light team colour in Settings was invisible (white on yellow); it now picks a readable colour.
- The Home scoreboard strip could crash if a game that had just gone live was briefly in two of its lists.

### Performance
- **Instant screens:** Games, Standings, Teams, a team page and Leaders now open with what was stored last time and refresh in the background,
  instead of showing a spinner; they also open offline.
- **Earlier start:** the first screen's requests and the team-logo downloads begin as the app process starts, and identical requests made at
  the same moment share one network call.
- **One connection:** the API and the logo downloads share a single HTTP/2 connection (OkHttp), and extra pages of a long game list load in parallel.
- **Faster logos:** logos are kept on disk regardless of the server's cache headers (refreshed weekly), decoded once per size and reused by
  every badge, and no longer fade in; a logo that is already in memory is drawn on the first frame.
- **Baseline profile:** the app's start-up code is pre-compiled when installed, so the first screens draw sooner.

### Changed
- Loading screens show pulsing placeholder blocks instead of a spinner.
- Tidier lists: the Games tab no longer repeats the week and day on every row (they are already in the tabs and date bands), Home shows
  three upcoming and three recent games under the scoreboard strip, and the status divider is drawn rather than measured.
- Player stats are ordered by type (passing, rushing, receiving, defence, kicking) with dividers, instead of the server's order.

## [0.2.1-alpha] - 2026-11-18

### Changed
- **Games screen as a scoreboard:** underlined week tabs (with a "My team" toggle), grey date bands, and rows with the winner's score bold
  and marked with a pointer, the loser dimmed, and a divided status / kick-off column. The same rows are used on Home and Team pages.

### Fixed
- Player stats showed the raw codes "sk" and "sky"; they now read "Sacks taken" and "Sack yards lost".

## [0.2.0-alpha] - 2026-11-18

### Changed
- **Sports-network look:** near-black header with a coloured accent line, white cards on a light grey page (near-black in dark mode),
  bold condensed headings and scores, squarer corners, red "LIVE" tags, and a bottom bar / rail that highlights the current tab in the accent colour.
- **Scoreboard strip** across the top of Home: recent results, the live game and upcoming games, starting at the live or next game.
- **My team** now sets the accent colour (header line, tabs, links, highlights) instead of re-colouring every surface.

## [0.1.0-alpha] - 2026-11-18

First alpha of the native Android app (Kotlin, Jetpack Compose, Material 3).

### Added
- **Screens:** Home, Games (by week), Game (summary, plays, box score), Standings (divisions, league, seeds, odds), Teams, Team
  (roster, schedule), Leaders, a player sheet, a season picker for archived seasons, and settings.
- **Live scores:** the live game appears on Home with win probability and the latest plays; scores refresh every few seconds.
- **Game viewer:** watch the live broadcast in sync, or replay any finished game, including past seasons. The Gamecast game engine runs in
  an embedded QuickJS interpreter and the field, ball, routes, scoreboard, win probability and play-by-play are drawn on a Compose Canvas.
  Includes play/pause, next play, 1x/2x/4x/10x speed, skip to end, and a fullscreen mode (landscape, immersive).
- **Playoff odds:** each team's chance to make the playoffs, reach the IFL Bowl and win it, simulated over the rest of the season; shown on
  Home for your team, on team pages and in the Standings "Odds" tab. The last result is cached on the device.
- **Game-start notifications:** one alarm per upcoming game (all games or just your team), restored after a reboot, with a shortcut to allow
  exact alarms. Tapping a notification opens the game.
- **My team:** choose a team to colour the whole app with its palette (a Material 3 scheme generated from one seed colour), highlight its
  games and show its title chances. Light, dark and system themes.
- **Tablets and foldables:** navigation rail, two-pane Home, Game, Team and Viewer layouts, and grid layouts for Games, Standings and Leaders.
- **Performance:** requests run in parallel, responses are cached briefly, and other tabs and team logos are pre-loaded after launch.
- **IFL logo** as the launcher icon and in the top bar.
- Unit tests that parse real server responses, including a full replay of the Season 2 IFL Bowl.

### Known limitations
- Alpha: compiled, linted and unit-tested, but not yet run on an emulator or many devices.
- The APK is signed with a debug key (it installs directly, but is not suitable for store distribution).
- The viewer reads game seeds from the server's `/api/state` and `/api/history` endpoints, which are not part of the stable `/api/v1` API.
- The server address must be `https`.

[Unreleased]: https://github.com/Soms-IFL/Gamecast-Android/compare/v0.4.1-alpha...HEAD
[0.4.1-alpha]: https://github.com/Soms-IFL/Gamecast-Android/compare/v0.4.0-alpha...v0.4.1-alpha
[0.4.0-alpha]: https://github.com/Soms-IFL/Gamecast-Android/compare/v0.3.0-alpha...v0.4.0-alpha
[0.3.0-alpha]: https://github.com/Soms-IFL/Gamecast-Android/compare/v0.2.6-alpha...v0.3.0-alpha
[0.2.6-alpha]: https://github.com/Soms-IFL/Gamecast-Android/compare/v0.2.5-alpha...v0.2.6-alpha
[0.2.5-alpha]: https://github.com/Soms-IFL/Gamecast-Android/compare/v0.2.4-alpha...v0.2.5-alpha
[0.2.4-alpha]: https://github.com/Soms-IFL/Gamecast-Android/compare/v0.2.3-alpha...v0.2.4-alpha
[0.2.3-alpha]: https://github.com/Soms-IFL/Gamecast-Android/compare/v0.2.2-alpha...v0.2.3-alpha
[0.2.2-alpha]: https://github.com/Soms-IFL/Gamecast-Android/compare/v0.2.1-alpha...v0.2.2-alpha
[0.2.1-alpha]: https://github.com/Soms-IFL/Gamecast-Android/compare/v0.2.0-alpha...v0.2.1-alpha
[0.2.0-alpha]: https://github.com/Soms-IFL/Gamecast-Android/compare/v0.1.0-alpha...v0.2.0-alpha
[0.1.0-alpha]: https://github.com/Soms-IFL/Gamecast-Android/releases/tag/v0.1.0-alpha

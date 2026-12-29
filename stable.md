
## Version 1.5.0-stable (30/12/2026)

### Features
- **Offline library:** Save anime episodes, manga chapters  in Saikou.
- **Language preferences** — The player remembers your latest audio and subtitle choices separately, including “None” for subtitles. Both default to English if available.
- **Torrentio:** Download MKV and MP4 videos through TorrServer.
- **Discord:** Sign in through the Discord app or your browser and toggle Rich Presence in Accounts.

### Changes
- **Subtitles** — AniZone, KickAssAnime and MegaPlay now offer all available subtitle languages.
- **Storage:** Downloads now use app directory. Removed 1DM, ADM and the download manager selector.(Still open for changes before stable releases)
- **Misc** — Removed unused fonts.
- **Graphql** — Aggressive caching invalidated when TTL is reached or mutation to user entry list.
- **P2P:** The notification now reads “P2P service is active”.
- **Discord:** Reuse the saved avatar when reopening Accounts.
- **Settings:** Re-written in compose.

### Fixes
- **Playback** — Fixed audio switching to the wrong language when track order changed between episodes.
- **Subtitle rendering** — The player now waits for track setup before starting playback and uses embedded and Android system fonts to reduce missing symbols.
- **Anime:** Fix KickAssAnime.
- **Playback recovery** — After a connection drop, the player keeps the last frame visible with a buffering spinner and tries to resume from the same position when you’re back online.If automatic retries fail, tap Play to try again.
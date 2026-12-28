## Version 1.5.0-beta (30/12/2026)

### Features
- **Offline subtitles** — New downloads keep all available subtitle tracks.
- **Language preferences** — The player remembers your latest audio and subtitle choices separately, including “None” for subtitles. Both default to English if available.

### Changes
- **Subtitles** —Anime extractors  now offer all available subtitle languages.
- **Misc** — Removed unused fonts.
- **Graphql** — Aggressive caching invalidated when TTL is reached or mutation to user entry list.

### Fixes
- **Playback** — Fixed audio switching to the wrong language when track order changed between episodes.
- **Subtitle rendering** — The player now waits for track setup before starting playback and uses embedded and Android system fonts to reduce missing symbols.
- **Discord Rich Presence** — Downloaded episodes now pass their thumbnail to Discord, with the series cover as a fallback.

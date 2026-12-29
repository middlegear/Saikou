## Version 1.5.0-beta (29/12/2026)

### Features
- **Offline Library** — Long-press to select and delete multiple titles, individual episodes or chapters. Active downloads keep running.
- **Series shortcuts** — Tap the series header in Offline Library to open the full online episode or chapter list.

### Changes
- **Saved episodes** — The server selector shows **Offline Library** with the saved quality, file size and delete button. Play the local file even if the original server is gone. Continue Watching and episode navigation also prefer downloaded files.
- **Saved chapters** — The manga reader opens downloaded pages directly, including when moving to the next chapter.
- **Downloads** — The server selector closes when a download is queued. Downloads now follows Saikou’s theme, with smoother transitions between Downloading and Queued.


### Fixes
- **Playback recovery** — After a connection drop, the player keeps the last frame visible with a buffering spinner and tries to resume from the same position when you’re back online. This also applies to P2P streams through TorrServer. If automatic retries fail, tap Play to try again.
- **Episode metadata** — Fixed missing TMDB titles, descriptions and thumbnails when opening the online episode list from Offline Library.
- **Server selection** — Fixed an issue where closing and reopening the selector could interrupt server loading.

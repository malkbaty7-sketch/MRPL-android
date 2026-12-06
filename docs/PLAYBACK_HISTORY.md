# Playback history & resume

MRPL keeps a **local** list of the files you played, together with the position where you
stopped. Nothing leaves the device: there is no account, no network request and no database.

## Where it lives

`PlaybackHistory` (`app/src/main/java/is/xyz/mpv/PlaybackHistory.kt`) stores everything as a single
JSON array inside the app's own SharedPreferences file:

| Preference key | Type | Meaning |
|---|---|---|
| `playback_history_v1` | String (JSON) | Up to 50 entries, newest first |
| `history_enabled` | Boolean | Master switch (default `true`) |
| `resume_playback` | Boolean | Automatically resume, or only record (default `true`) |

Each entry holds: `uri`, `title`, `position`, `duration`, `lastPlayed`, `finished`.

## Rules

* Positions are only offered as a resume point after **10 seconds** of playback.
* A file that is within **30 seconds** of its end is marked as *watched* (100 %) and stops
  offering a resume.
* Files without a known duration (live streams) are recorded but never auto-resumed.
* `memory://` playlists and files that failed to load are ignored.
* Playback resumes with `seek <seconds> absolute exact` once libmpv reports `MPV_EVENT_START_FILE`,
  and only if the file that started is the one the resume point belongs to.

## UI

* **Main screen** – a "Continue watching" card appears at the top when a resumable entry exists.
  Tap it to resume; long press to restart from the beginning.
* **Playback history button** – opens a dialog with all entries: tap to play (resume),
  long press for "from the start", `X` to forget one entry, "Clear all" to wipe everything.
* **Settings → Playback history** – enable/disable recording, enable/disable automatic resume,
  and clear the history.

## Recording points

`MPVActivity.recordHistory()` is called when

1. the activity pauses because the user left the player,
2. the player is finishing (`savePosition()`), and
3. a "play in background" transition happens (through `savePosition()`).

This is deliberately *not* called every second, to keep the preference write cost at zero during
playback.

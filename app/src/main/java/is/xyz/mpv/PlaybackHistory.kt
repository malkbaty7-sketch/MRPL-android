package `is`.xyz.mpv

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local playback history and resume positions.
 *
 * Everything is kept inside the app's own SharedPreferences file as a single JSON array:
 * no network access, no database and no user account. Entries are keyed by the media path
 * that libmpv reported for the file, so the same key can be looked up again on startup.
 *
 * The user can disable recording ("history_enabled") or only disable automatic resuming
 * ("resume_playback") from the settings screen, and can clear everything.
 */
object PlaybackHistory {
    private const val TAG = "mpv"

    private const val PREFS_KEY = "playback_history_v1"
    private const val MAX_ENTRIES = 50

    /** Progress below this is too small to be worth offering a resume for. */
    private const val MIN_RESUME_MS = 10_000L

    /** A file this close to its end counts as watched. */
    private const val FINISHED_THRESHOLD_MS = 30_000L

    private const val KEY_ENABLED = "history_enabled"
    private const val KEY_RESUME = "resume_playback"

    data class Entry(
        val uri: String,
        val title: String?,
        val positionMs: Long,
        val durationMs: Long,
        val lastPlayed: Long,
        val finished: Boolean,
    ) {
        val progressPercent: Int
            get() = when {
                durationMs <= 0L -> 0
                finished -> 100
                else -> ((positionMs * 100.0) / durationMs).toInt().coerceIn(0, 100)
            }

        /** true if we should offer "continue from ..." for this entry */
        val hasResumePoint: Boolean
            get() = !finished && durationMs > 0L && positionMs >= MIN_RESUME_MS &&
                    positionMs < durationMs - FINISHED_THRESHOLD_MS

        /** position to resume from, in milliseconds */
        val resumePositionMs: Long
            get() = positionMs.coerceIn(0L, (durationMs - 1000L).coerceAtLeast(0L))

        fun displayTitle(): String =
            title?.takeIf { it.isNotBlank() } ?: Utils.fileBasename(uri)
    }

    private fun prefs(context: Context) = Compat.getDefaultSharedPreferences(context)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, true)

    fun isResumeEnabled(context: Context): Boolean =
        isEnabled(context) && prefs(context).getBoolean(KEY_RESUME, true)

    /** All entries, most recently played first. */
    @Synchronized
    fun load(context: Context): List<Entry> {
        val raw = prefs(context).getString(PREFS_KEY, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            val list = ArrayList<Entry>(array.length())
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val uri = o.optString("uri", "")
                if (uri.isEmpty())
                    continue
                list.add(
                    Entry(
                        uri = uri,
                        title = o.optString("title", "").takeIf { it.isNotEmpty() },
                        positionMs = o.optLong("position", 0L),
                        durationMs = o.optLong("duration", 0L),
                        lastPlayed = o.optLong("lastPlayed", 0L),
                        finished = o.optBoolean("finished", false),
                    )
                )
            }
            list.sortedByDescending { it.lastPlayed }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read playback history, dropping it", e)
            emptyList()
        }
    }

    @Synchronized
    fun save(context: Context, entries: List<Entry>) {
        val array = JSONArray()
        for (e in entries.take(MAX_ENTRIES)) {
            array.put(
                JSONObject().apply {
                    put("uri", e.uri)
                    put("title", e.title ?: "")
                    put("position", e.positionMs)
                    put("duration", e.durationMs)
                    put("lastPlayed", e.lastPlayed)
                    put("finished", e.finished)
                }
            )
        }
        prefs(context).edit().putString(PREFS_KEY, array.toString()).apply()
    }

    /**
     * Insert or update an entry. Called when playback pauses, ends or the player is destroyed,
     * so it must stay cheap and must never throw.
     */
    @Synchronized
    fun record(
        context: Context,
        uri: String,
        title: String?,
        positionMs: Long,
        durationMs: Long,
    ) {
        if (!isEnabled(context))
            return
        if (uri.isEmpty() || uri.startsWith("memory://"))
            return
        // ignore files that failed to play at all (no position and no known length)
        if (durationMs <= 0L && positionMs < 5000L)
            return

        val finished = durationMs > 0L && positionMs >= durationMs - FINISHED_THRESHOLD_MS
        val entry = Entry(
            uri = uri,
            title = title?.takeIf { it.isNotBlank() },
            positionMs = positionMs.coerceAtLeast(0L),
            durationMs = durationMs.coerceAtLeast(0L),
            lastPlayed = System.currentTimeMillis(),
            finished = finished,
        )

        val entries = load(context).filterNot { it.uri == uri }
        save(context, listOf(entry) + entries)
        Log.v(TAG, "Recorded history for $uri at ${positionMs}ms (${entry.progressPercent}%)")
    }

    /** Resume position for [uri], or null when we should just start from the beginning. */
    fun getResumePosition(context: Context, uri: String): Long? {
        if (!isResumeEnabled(context))
            return null
        val entries = load(context)
        val entry = entries.firstOrNull { it.uri == uri }
            ?: entries.firstOrNull { baseNameOf(it.uri) == baseNameOf(uri) }
            ?: return null
        return entry.resumePositionMs.takeIf { entry.hasResumePoint }
    }

    private fun baseNameOf(uri: String): String = uri.substringAfterLast('/')

    /** Most recently played entry that is still worth resuming, for the "continue watching" card. */
    fun mostRecentResumable(context: Context): Entry? =
        load(context).firstOrNull { it.hasResumePoint }

    @Synchronized
    fun remove(context: Context, uri: String) {
        save(context, load(context).filterNot { it.uri == uri })
    }

    @Synchronized
    fun clear(context: Context) {
        prefs(context).edit().remove(PREFS_KEY).apply()
        Log.v(TAG, "Playback history cleared")
    }
}

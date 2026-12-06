package `is`.xyz.mpv

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.NestedScrollView
import java.text.DateFormat
import java.util.Date

/**
 * Dialog listing the local playback history, newest first.
 *
 * * tap a row            -> play the file, resuming where the user left off
 * * long press a row     -> play the file from the beginning
 * * X button             -> forget that single entry
 * * "clear all"          -> forget everything
 */
internal class HistoryDialog(private val context: Context) {

    interface Listener {
        fun onPlay(entry: PlaybackHistory.Entry, fromStart: Boolean)
        fun onRemoved(entry: PlaybackHistory.Entry)
        fun onCleared()
    }

    var listener: Listener? = null

    private var entries: List<PlaybackHistory.Entry> = emptyList()
    private lateinit var container: LinearLayout

    /** Builds and shows the dialog. */
    fun show(): AlertDialog {
        entries = PlaybackHistory.load(context)

        val builder = AlertDialog.Builder(context)
            .setTitle(R.string.history_title)
            .setNegativeButton(R.string.dialog_cancel, null)

        if (entries.isEmpty()) {
            return builder.setMessage(R.string.history_empty).show()
        }

        container = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        rebuildRows()

        val scroll = NestedScrollView(context).apply { addView(container) }
        Utils.handleInsetsAsPadding(container)

        builder.setView(scroll)
        builder.setPositiveButton(R.string.history_clear_all) { _, _ ->
            PlaybackHistory.clear(context)
            entries = emptyList()
            listener?.onCleared()
        }
        return builder.show()
    }

    private fun rebuildRows() {
        if (!::container.isInitialized)
            return
        container.removeAllViews()
        val inflater = LayoutInflater.from(context)
        for (entry in entries) {
            container.addView(buildRow(inflater, container, entry))
        }
    }

    private fun buildRow(
        inflater: LayoutInflater,
        parent: ViewGroup,
        entry: PlaybackHistory.Entry,
    ): View {
        val row = inflater.inflate(R.layout.item_history_entry, parent, false)
        row.findViewById<TextView>(R.id.historyTitle).text = entry.displayTitle()

        val subtitle = StringBuilder()
        if (entry.finished) {
            subtitle.append(context.getString(R.string.history_finished))
        } else {
            subtitle.append(context.getString(R.string.history_percent, entry.progressPercent))
            if (entry.durationMs > 0L) {
                subtitle.append(" · ")
                subtitle.append(Utils.prettyTime((entry.positionMs / 1000).toInt()))
                subtitle.append(" / ")
                subtitle.append(Utils.prettyTime((entry.durationMs / 1000).toInt()))
            }
        }
        subtitle.append(" · ")
        subtitle.append(
            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                .format(Date(entry.lastPlayed))
        )
        row.findViewById<TextView>(R.id.historySubtitle).text = subtitle.toString()
        row.findViewById<ProgressBar>(R.id.historyProgress).progress = entry.progressPercent

        row.findViewById<ImageView>(R.id.historyIcon).setImageResource(
            if (entry.hasResumePoint) R.drawable.ic_lg_play_24dp else R.drawable.ic_lg_history_24dp
        )

        row.setOnClickListener { listener?.onPlay(entry, false) }
        row.setOnLongClickListener {
            listener?.onPlay(entry, true)
            true
        }
        row.findViewById<View>(R.id.historyRemoveBtn).setOnClickListener {
            PlaybackHistory.remove(context, entry.uri)
            entries = PlaybackHistory.load(context)
            rebuildRows()
            listener?.onRemoved(entry)
        }
        return row
    }
}

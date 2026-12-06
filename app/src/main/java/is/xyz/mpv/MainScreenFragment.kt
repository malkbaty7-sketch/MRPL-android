package `is`.xyz.mpv

import `is`.xyz.filepicker.DocumentPickerFragment
import `is`.xyz.mpv.preferences.PreferenceActivity
import `is`.xyz.mpv.databinding.FragmentMainScreenBinding
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.view.ContextThemeWrapper
import androidx.preference.PreferenceManager
import android.util.Log
import android.view.View
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment

class MainScreenFragment : Fragment(R.layout.fragment_main_screen) {
    private lateinit var binding: FragmentMainScreenBinding

    private lateinit var documentTreeOpener: ActivityResultLauncher<Uri?>
    private lateinit var filePickerLauncher: ActivityResultLauncher<Intent>
    private lateinit var playerLauncher: ActivityResultLauncher<Intent>
    private lateinit var historyOpener: ActivityResultLauncher<Intent>

    private var firstRun = false
    private var returningFromPlayer = false

    private var prev = ""
    private var prevData: String? = null
    private var lastPath = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        firstRun = savedInstanceState == null

        documentTreeOpener = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
            it?.let { root ->
                requireContext().contentResolver.takePersistableUriPermission(
                    root, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                saveChoice("doc", root.toString())

                val i = Intent(context, FilePickerActivity::class.java)
                i.putExtra("skip", FilePickerActivity.DOC_PICKER)
                i.putExtra("root", root.toString())
                i.putExtra("allow_dir", true)
                filePickerLauncher.launch(i)
            }
        }
        filePickerLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (it.resultCode != Activity.RESULT_OK) {
                return@registerForActivityResult
            }
            it.data?.getStringExtra("last_path")?.let { path ->
                lastPath = path
            }
            it.data?.getStringExtra("path")?.let { path ->
                playFile(path)
                return@registerForActivityResult
            }
            it.data?.getStringArrayExtra("paths")?.let { paths ->
                // need to convert to playlist at this point
                if (paths.size == 1) {
                    playFile(paths[0])
                } else {
                    val memoryUri = Utils.makeMemoryPlaylist(paths.asIterable())
                    playFile(memoryUri)
                }
            }
        }
        playerLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            // we don't care about the result but remember that we've been here
            returningFromPlayer = true
            Log.v(TAG, "returned from player ($it)")
        }
        // result of an attempt to grant persisted access to a history entry
        historyOpener = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            val uri = it.data?.data
            if (it.resultCode == Activity.RESULT_OK && uri != null) {
                try {
                    requireContext().contentResolver.takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (e: SecurityException) {
                    Log.w(TAG, "Could not persist access to $uri", e)
                }
                playFile(uri.toString(), null)
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding = FragmentMainScreenBinding.bind(view)

        Utils.handleInsetsAsPadding(binding.root)
        applyGlassAppearance()

        binding.tileRecent.setOnClickListener {
            binding.historyBtn.callOnClick()
        }
        binding.tileVideo.setOnClickListener {
            binding.filepickerBtn.callOnClick()
        }

        binding.docBtn.setOnClickListener {
            try {
                documentTreeOpener.launch(null)
            } catch (e: ActivityNotFoundException) {
                // Android TV doesn't come with a document picker and certain versions just throw
                // instead of handling this gracefully
                binding.docBtn.isEnabled = false
            }
        }
        binding.urlBtn.setOnClickListener {
            saveChoice("url")
            val helper = Utils.OpenUrlDialog(requireContext())
            with (helper) {
                builder.setPositiveButton(R.string.dialog_ok) { _, _ ->
                    playFile(helper.text)
                }
                builder.setNegativeButton(R.string.dialog_cancel) { dialog, _ -> dialog.cancel() }
                create().show()
            }
        }
        binding.filepickerBtn.setOnClickListener {
            saveChoice("file")
            val i = Intent(context, FilePickerActivity::class.java)
            i.putExtra("skip", FilePickerActivity.FILE_PICKER)
            i.putExtra("allow_dir", true)
            if (lastPath != "")
                i.putExtra("default_path", lastPath)
            filePickerLauncher.launch(i)
        }
        binding.settingsBtn.setOnClickListener {
            saveChoice("") // will reset
            startActivity(Intent(context, PreferenceActivity::class.java))
        }
        binding.historyBtn.setOnClickListener {
            saveChoice("") // history is not a remembered choice
            showHistoryDialog()
        }
        binding.resumeContainer.resumeCard.setOnClickListener {
            playHistoryEntry(currentResumable ?: return@setOnClickListener, false)
        }
        binding.resumeContainer.resumePlayBtn.setOnClickListener {
            playHistoryEntry(currentResumable ?: return@setOnClickListener, false)
        }
        binding.resumeContainer.resumeCard.setOnLongClickListener {
            currentResumable?.let { playHistoryEntry(it, true) }
            true
        }

        if (BuildConfig.DEBUG) {
            binding.settingsBtn.setOnLongClickListener { showDebugMenu(); true }
        }

        onConfigurationChanged(view.resources.configuration)
    }

    private fun showDebugMenu() {
        assert(BuildConfig.DEBUG)
        val context = requireContext()
        with (AlertDialog.Builder(context)) {
            setItems(DEBUG_ACTIVITIES) { dialog, idx ->
                dialog.dismiss()
                val intent = Intent(Intent.ACTION_MAIN)
                intent.setClassName(context, "${context.packageName}.${DEBUG_ACTIVITIES[idx]}")
                startActivity(intent)
            }
            create().show()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // phone screens are too small to show the action buttons alongside the logo
        if (!Utils.isXLargeTablet(requireContext())) {
            binding.logo.isVisible = newConfig.orientation != Configuration.ORIENTATION_LANDSCAPE
        }
    }

    override fun onResume() {
        super.onResume()
        if (::binding.isInitialized)
            applyGlassAppearance()
        refreshResumeCard()
        if (firstRun) {
            restoreChoice()
        } else if (returningFromPlayer) {
            restoreChoice(prev, prevData)
        }
        firstRun = false
        returningFromPlayer = false
    }

    /**
     * Keeps the translucent surfaces in sync with the user's glass preference.
     * Called on every resume so flipping a switch in the settings takes effect immediately.
     */
    private fun applyGlassAppearance() {
        val context = context ?: return
        val round = GlassAppearance.surfaceDrawable(context, round = true)
        val surface = GlassAppearance.surfaceDrawable(context)

        binding.actionPanel.setBackgroundResource(surface)
        binding.historyBtn.setBackgroundResource(round)
        binding.settingsBtn.setBackgroundResource(round)
        binding.resumeContainer.resumeCard.setBackgroundResource(surface)

        // the gradient background is only shown while the glass look and translucency are on
        val glassy = GlassAppearance.isGlassEnabled(context) &&
                GlassAppearance.useTranslucency(context)
        activity?.window?.setBackgroundDrawableResource(
            if (glassy) R.drawable.lg_mesh_background else R.drawable.lg_mesh_flat
        )
    }

    // Playback history / resume

    private var currentResumable: PlaybackHistory.Entry? = null

    /** Updates the "continue watching" card at the top of the main screen. */
    private fun refreshResumeCard() {
        val context = context ?: return
        if (!PlaybackHistory.isEnabled(context)) {
            currentResumable = null
            binding.resumeContainer.root.isVisible = false
            binding.historyBtn.isVisible = false
            return
        }
        binding.historyBtn.isVisible = PlaybackHistory.load(context).isNotEmpty()

        val entry = PlaybackHistory.mostRecentResumable(context)
        currentResumable = entry
        val card = binding.resumeContainer
        if (entry == null) {
            card.root.isVisible = false
            return
        }
        card.root.isVisible = true
        card.resumeTitle.text = entry.displayTitle()
        card.resumeProgressBar.progress = entry.progressPercent
        card.resumeProgress.text = getString(
            R.string.history_continue_from,
            Utils.prettyTime((entry.resumePositionMs / 1000).toInt()),
            Utils.prettyTime((entry.durationMs / 1000).toInt()),
            entry.progressPercent
        )
    }

    private fun showHistoryDialog() {
        // the main screen uses the AppCompat based FilePickerTheme, so keep dialogs consistent
        val context = ContextThemeWrapper(requireContext(), R.style.FilePickerTheme)
        // lateinit: the listener is only invoked after show() has returned
        lateinit var shownDialog: AlertDialog
        val dialog = HistoryDialog(context)
        dialog.listener = object : HistoryDialog.Listener {
            override fun onPlay(entry: PlaybackHistory.Entry, fromStart: Boolean) {
                if (::shownDialog.isInitialized)
                    shownDialog.dismiss()
                playHistoryEntry(entry, fromStart)
            }

            override fun onRemoved(entry: PlaybackHistory.Entry) {
                refreshResumeCard()
            }

            override fun onCleared() {
                refreshResumeCard()
            }
        }
        shownDialog = dialog.show()
    }

    /** Opens the player, resuming at the stored position unless [fromStart] is set. */
    private fun playHistoryEntry(entry: PlaybackHistory.Entry, fromStart: Boolean) {
        val resumeMs = if (fromStart) null
            else PlaybackHistory.getResumePosition(requireContext(), entry.uri)
        // a content:// entry is only playable again while we still hold its read grant;
        // otherwise ask the system picker for access to that same document
        if (entry.uri.startsWith("content://") && !canRead(entry.uri)) {
            try {
                historyOpener.launch(
                    Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                        putExtra("android.provider.extra.INITIAL_URI", Uri.parse(entry.uri))
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                    }
                )
            } catch (e: ActivityNotFoundException) {
                Log.w(TAG, "No document picker available", e)
            }
            return
        }
        playFile(entry.uri, resumeMs)
    }

    private fun canRead(uri: String): Boolean = try {
        requireContext().contentResolver.openFileDescriptor(Uri.parse(uri), "r")?.use { true } ?: false
    } catch (e: Exception) {
        false
    }

    private fun saveChoice(type: String, data: String? = null) {
        if (prev != type)
            lastPath = ""
        prev = type
        prevData = data

        if (!binding.switch1.isChecked)
            return
        binding.switch1.isChecked = false
        with (PreferenceManager.getDefaultSharedPreferences(requireContext()).edit()) {
            putString("MainScreenFragment_remember", type)
            if (data == null)
                remove("MainScreenFragment_remember_data")
            else
                putString("MainScreenFragment_remember_data", data)
            commit()
        }
    }

    private fun restoreChoice() {
        with (PreferenceManager.getDefaultSharedPreferences(requireContext())) {
            restoreChoice(
                getString("MainScreenFragment_remember", "") ?: "",
                getString("MainScreenFragment_remember_data", "")
            )
        }
    }

    private fun restoreChoice(type: String, data: String?) {
        when (type) {
            "doc" -> {
                val uri = Uri.parse(data)
                // check that we can still access the folder
                if (!DocumentPickerFragment.isTreeUsable(requireContext(), uri))
                    return

                saveChoice(type, data)

                val i = Intent(context, FilePickerActivity::class.java)
                i.putExtra("skip", FilePickerActivity.DOC_PICKER)
                i.putExtra("root", uri.toString())
                i.putExtra("allow_dir", true)
                if (lastPath != "")
                    i.putExtra("default_path", lastPath)
                filePickerLauncher.launch(i)
            }
            "url" -> binding.urlBtn.callOnClick()
            "file" -> binding.filepickerBtn.callOnClick()
        }
    }

    private fun playFile(filepath: String, startPositionMs: Long? = null) {
        val i: Intent
        if (filepath.startsWith("content://")) {
            i = Intent(Intent.ACTION_VIEW, Uri.parse(filepath))
        } else {
            i = Intent()
            // if we pass 'filepath' it will go directly to mpv without any processing
            i.putExtra("filepath", filepath)
        }
        // resume where the user left off (read by MPVActivity.parseIntentExtras)
        if (startPositionMs != null && startPositionMs > 0L)
            i.putExtra("position", startPositionMs.toInt())
        i.setClass(requireContext(), MPVActivity::class.java)
        playerLauncher.launch(i)
    }

    companion object {
        private const val TAG = "mpv"

        // list of debug or testing activities that can be launched
        private val DEBUG_ACTIVITIES = arrayOf(
            "IntentTestActivity",
            "CodecInfoActivity"
        )
    }
}

package kittoku.mvc.fragment

import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kittoku.mvc.BuildConfig
import kittoku.mvc.R
import kittoku.mvc.update.GitHubUpdateChecker
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.io.IOException

class UpdateCheckDialogFragment : DialogFragment() {
    private var checkJob: Job? = null
    private var hasResult = false
    private var releasePage: String? = null

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.update_check_title)
            .setMessage(R.string.update_check_pending)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ -> releasePage?.let(::openReleasePage) }
            .create()

    override fun onStart() {
        super.onStart()
        if (hasResult) return
        val dialog = requireDialog() as AlertDialog
        val positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        positive.isVisible = false
        checkJob = lifecycleScope.launch {
            val installed = BuildConfig.VERSION_NAME
            val message = try {
                val release = GitHubUpdateChecker.check(installed)
                ensureActive()
                releasePage = release?.pageUrl
                if (release == null) getString(R.string.update_check_current, installed)
                else getString(R.string.update_check_available, installed, release.version)
            } catch (_: IOException) {
                ensureActive()
                getString(R.string.update_check_failed)
            }
            hasResult = true
            dialog.setMessage(message)
            if (releasePage == null) dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isVisible = false
            else positive.setText(R.string.update_open_release)
            positive.isVisible = true
        }
    }

    override fun onStop() {
        checkJob?.cancel()
        checkJob = null
        super.onStop()
    }

    private fun openReleasePage(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(requireContext(), R.string.update_open_release_failed, Toast.LENGTH_LONG).show()
        }
    }

    companion object { const val TAG = "update_check" }
}

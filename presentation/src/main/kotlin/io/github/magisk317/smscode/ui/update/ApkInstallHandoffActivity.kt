package io.github.magisk317.smscode.ui.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import io.github.magisk317.smscode.presentation.R
import io.github.magisk317.uikit.update.AppUpdateController
import io.github.magisk317.xposed.install.ApkInstallCoordinator
import io.github.magisk317.xposed.logging.XLog
import java.io.File
import org.koin.android.ext.android.inject

/**
 * Transparent relay that owns the third-party leg of the self-update install
 * handoff started through [SmsCodeApkHandoff].
 *
 * Why a relay exists: the kit's default handoff hands the APK to whatever
 * resolves a bare `ACTION_VIEW`, and a CI debug package carries
 * `android:testOnly="true"`. Strict ROMs then reject the system viewer with
 * `INSTALL_FAILED_TEST_ONLY`, the failure is invisible to this app, and every
 * reopen of the Ready-to-install dialog re-fires the same doomed handoff. The
 * kit's `ApkHandoff` hook routes the final step here instead, and this Activity
 * is the only place the result of a named third-party installer can be
 * observed: an installer started with `Intent.EXTRA_RETURN_RESULT` *for result*
 * answers Cancel vs Failed, which the host turns into a retryable
 * [AppUpdateController.markHandoffFailed] instead of a stuck Ready-to-install.
 *
 * Under single-package self-update a *confirmed* install is indistinguishable
 * from this process dying with the package replacement, so no strategy result
 * is escalated into UI success state; only Cancelled/Failed are reported.
 *
 * Registered only in the sideload (github) flavor manifest: the Play
 * distribution never reaches a Ready-to-install state.
 */
class ApkInstallHandoffActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_APK_PATH = "apk_path"
        private const val EXTRA_APK_URI = "apk_uri"
        private const val APK_MIME = "application/vnd.android.package-archive"

        /**
         * Starts the relay for [apk] staged under [apkUri] (the FileProvider URI
         * the controller already resolved and owns grants for). NEW_TASK because
         * the kit hands its handoff an application context, not an Activity.
         */
        fun createIntent(context: Context, apk: File, apkUri: Uri): Intent =
            Intent(context, ApkInstallHandoffActivity::class.java)
                .putExtra(EXTRA_APK_PATH, apk.absolutePath)
                .putExtra(EXTRA_APK_URI, apkUri.toString())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private val updateController: AppUpdateController by inject()

    private val installerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        when (InstallHandoffPolicy.mapInstallerResult(result.resultCode)) {
            InstallerHandoffResult.Confirmed ->
                // The installer says our own package was replaced; this process
                // is expected to die with it. Nothing to mark, nothing to show.
                finish()
            InstallerHandoffResult.Cancelled ->
                failWith(getString(R.string.update_install_handoff_cancelled))
            InstallerHandoffResult.InstallerFailed ->
                failWith(getString(R.string.update_install_handoff_failed))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val apkOk = intent.getStringExtra(EXTRA_APK_PATH)?.let(::File)?.isFile == true
        val target = if (apkOk) ApkInstallCoordinator(this).thirdPartyTarget() else null
        val apkUri = intent.getStringExtra(EXTRA_APK_URI)?.let(Uri::parse)
        if (target == null || apkUri == null) {
            // The installer vanished between resolution and start, or the relay
            // was recreated after process death with nothing staged left.
            XLog.w(message = "install handoff relay lost its apk or installer target")
            failWith(getString(R.string.update_install_handoff_failed))
            return
        }
        // The kit's own ThirdPartyInstaller stages through a
        // "<packageName>.fileprovider" authority this app does not declare, so
        // the handoff intent is built here around the controller's own
        // "<packageName>.files" URI instead; only target discovery is reused.
        val handOff = Intent(Intent.ACTION_VIEW)
            .setDataAndType(apkUri, APK_MIME)
            .setPackage(target.packageName)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .putExtra(Intent.EXTRA_RETURN_RESULT, true)
        runCatching { installerLauncher.launch(handOff) }
            .onFailure { error ->
                XLog.w(
                    message = "third-party handoff could not start (%s)",
                    error.message ?: error::class.java.simpleName,
                )
                failWith(getString(R.string.update_install_handoff_failed))
            }
    }

    private fun failWith(reason: String) {
        updateController.markHandoffFailed(reason)
        finish()
    }
}

package io.github.magisk317.smscode.ui.update

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import io.github.magisk317.uikit.update.AppUpdateController
import io.github.magisk317.uikit.update.ApkHandoff
import io.github.magisk317.xposed.install.ApkInstallCoordinator
import io.github.magisk317.xposed.install.ApkInstallOutcome
import io.github.magisk317.xposed.install.InstallPolicy
import io.github.magisk317.xposed.logging.XLog
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The host's stronger install path, passed to the kit's `AppUpdateController`
 * as its [ApkHandoff].
 *
 * The kit's default final step is a bare `ACTION_VIEW` handoff, which loses CI
 * debug packages (`android:testOnly="true"`) to `INSTALL_FAILED_TEST_ONLY` on
 * strict ROMs. This coordinator replaces that step with the ladder from the
 * kit-owned install module:
 *
 * 1. Root: `pm install -r -t -d` (`-t` is what makes the debug package
 *    installable), tried first whenever a root shell is available.
 * 2. A named third-party installer, started through [ApkInstallHandoffActivity]
 *    for result with `Intent.EXTRA_RETURN_RESULT`, so Cancel vs Failed is
 *    actually observed and reported back via
 *    [AppUpdateController.markHandoffFailed].
 * 3. The platform session installer only as the degradation path.
 *
 * Per the [ApkHandoff] contract, [ApkHandoff.initiate] arms the controller's
 * relaunch ritual right before an in-place install can replace the package
 * (root, session — this process may not survive to arm it later) and right
 * after a third-party handoff actually started. A *confirmed* install is
 * indistinguishable from this process dying with its own package replacement,
 * so nothing here waits for or reports success.
 *
 * The [InstallHandoffPolicy.HANDOFF_COOLDOWN_MS] window lives at this layer: a
 * repeat tap on Install while one handoff is already in flight is swallowed
 * (the in-flight attempt's own outcome still surfaces), instead of stacking a
 * second installer over the first.
 *
 * [controllerProvider] is invoked only from post-initiate callbacks, never
 * during initiate itself, so wiring it as `{ get() }` in Koin stays off the
 * controller's own construction cycle.
 */
class SmsCodeApkHandoff(
    context: Context,
    private val controllerProvider: () -> AppUpdateController,
) : ApkHandoff {

    private val appContext = context.applicationContext ?: context
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun initiate(
        context: Context,
        apk: File,
        apkUri: Uri,
        scheduleRelaunch: () -> Unit,
    ): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (!InstallHandoffPolicy.handoffAllowed(prefs.getLong(KEY_LAST_HANDOFF_AT, 0L), now)) {
            XLog.i(message = "install handoff already in flight; the repeat tap is suppressed")
            return true
        }
        prefs.edit().putLong(KEY_LAST_HANDOFF_AT, now).apply()
        val coordinator = ApkInstallCoordinator(appContext)
        if (coordinator.isRootAvailable()) {
            // In-place install: arm the ritual now, the replacement may take
            // this process down before any callback could.
            scheduleRelaunch()
            scope.launch {
                when (val outcome = coordinator.installAsRoot(apk)) {
                    is ApkInstallOutcome.Installed -> Unit
                    is ApkInstallOutcome.HandedOff -> Unit // unreachable for the pm path
                    is ApkInstallOutcome.Failed ->
                        fallThrough(apk, apkUri, scheduleRelaunch, "root install failed (${outcome.message})")
                    null ->
                        fallThrough(apk, apkUri, scheduleRelaunch, "root vanished between check and install")
                }
            }
            return true
        }
        if (coordinator.thirdPartyTarget() != null) {
            val started = runCatching {
                appContext.startActivity(ApkInstallHandoffActivity.createIntent(appContext, apk, apkUri))
            }.isSuccess
            if (!started) {
                XLog.w(message = "install handoff relay could not start; the kit viewer fallback takes over")
                return false
            }
            scheduleRelaunch()
            return true
        }
        startSessionInstall(apk, scheduleRelaunch)
        return true
    }

    private fun fallThrough(apk: File, apkUri: Uri, scheduleRelaunch: () -> Unit, why: String) {
        XLog.w(message = "%s; falling through the install ladder", why)
        if (ApkInstallCoordinator(appContext).thirdPartyTarget() != null) {
            val started = runCatching {
                appContext.startActivity(ApkInstallHandoffActivity.createIntent(appContext, apk, apkUri))
            }.isSuccess
            if (started) return
        }
        startSessionInstall(apk, scheduleRelaunch)
    }

    private fun startSessionInstall(apk: File, scheduleRelaunch: () -> Unit) {
        // Session last resort: still survives testOnly, still owned by us. The
        // root path reaching here already armed once; re-arming only rewrites
        // the same one-shot alarm (FLAG_UPDATE_CURRENT), so every in-place leg
        // can arm unconditionally at its own start.
        scheduleRelaunch()
        scope.launch {
            when (val outcome = ApkInstallCoordinator(appContext, SESSION_ONLY_POLICY).install(apk)) {
                is ApkInstallOutcome.Installed -> Unit
                is ApkInstallOutcome.HandedOff -> Unit // unreachable under this policy
                is ApkInstallOutcome.Failed ->
                    reportHandoffFailed("session install failed (${outcome.message})")
            }
        }
    }

    private fun reportHandoffFailed(reason: String) {
        XLog.w(message = "%s", reason)
        runCatching { controllerProvider().markHandoffFailed(reason) }
            .onFailure {
                XLog.w(message = "handoff controller unavailable (%s)", it.message ?: it::class.java.simpleName)
            }
    }

    companion object {
        private const val PREFS_NAME = "xsc_install_handoff"
        private const val KEY_LAST_HANDOFF_AT = "last_handoff_at"

        /** Third-party and root excluded; only the platform session remains. */
        private val SESSION_ONLY_POLICY = InstallPolicy(
            allowThirdPartyInstaller = false,
            allowRoot = false,
        )
    }
}

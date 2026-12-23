package io.github.magisk317.smscode.ui.update

import android.app.Activity

/**
 * What a third-party installer's `Activity.RESULT_*` code means for the
 * self-update flow.
 *
 * The mapping is deliberately asymmetric. Under single-package self-update the
 * installer commits *this* app's own replacement, which kills this process the
 * moment the install lands, so [Confirmed] is never observable as a usable
 * success and must not be waited for or turned into UI state — the app proving
 * it runs the new versionCode on next start is the only success signal. The
 * outcomes this process can actually survive and must react to are exactly
 * [Cancelled] and [InstallerFailed], the ones the caller renders as a retryable
 * failure.
 */
enum class InstallerHandoffResult {
    Confirmed,
    Cancelled,
    InstallerFailed,
}

/**
 * The pure half of the self-update handoff: [ApkInstallHandoffActivity]'s
 * installer result-code mapping and [SmsCodeApkHandoff]'s handoff cooldown
 * decision, kept off the Activity and the Koin graph so they are unit testable
 * without Robolectric.
 */
object InstallHandoffPolicy {

    /** Window during which a repeat third-party handoff is suppressed. */
    const val HANDOFF_COOLDOWN_MS = 60_000L

    /**
     * InstallerX — the installer the kit's `ThirdPartyInstaller` is validated
     * against — answers `EXTRA_RETURN_RESULT` with `RESULT_OK` on a confirmed
     * install, `RESULT_CANCELED` on cancel, and `RESULT_FIRST_USER` carrying the
     * legacy pm failure code on a failed install. Installers that ignore
     * `EXTRA_RETURN_RESULT` finish without a code and therefore surface as
     * `RESULT_CANCELED`; treating those as cancelled is the only mapping that
     * never claims an unobserved success.
     */
    fun mapInstallerResult(resultCode: Int): InstallerHandoffResult = when (resultCode) {
        Activity.RESULT_OK -> InstallerHandoffResult.Confirmed
        Activity.RESULT_CANCELED -> InstallerHandoffResult.Cancelled
        else -> InstallerHandoffResult.InstallerFailed
    }

    /**
     * True when a third-party handoff may start again. Both arguments are
     * `SystemClock.elapsedRealtime()` values so a wall-clock jump cannot reopen
     * or freeze the window. [lastHandoffAt] `0` means "never handed off" and is
     * always allowed: right after a reboot elapsedRealtime itself is below the
     * cooldown window, and a device that just came up must not be locked out
     * of its first install.
     */
    fun handoffAllowed(lastHandoffAt: Long, nowAt: Long, cooldownMs: Long = HANDOFF_COOLDOWN_MS): Boolean =
        lastHandoffAt == 0L || nowAt - lastHandoffAt >= cooldownMs
}

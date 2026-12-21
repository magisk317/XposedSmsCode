package io.github.magisk317.smscode.ui.update

import android.app.Activity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class InstallHandoffPolicyTest {

    @Test
    fun mapInstallerResult_confirmedInstallIsConfirmed() {
        assertEquals(
            InstallerHandoffResult.Confirmed,
            InstallHandoffPolicy.mapInstallerResult(Activity.RESULT_OK),
        )
    }

    @Test
    fun mapInstallerResult_cancelIsCancel() {
        assertEquals(
            InstallerHandoffResult.Cancelled,
            InstallHandoffPolicy.mapInstallerResult(Activity.RESULT_CANCELED),
        )
    }

    @Test
    fun mapInstallerResult_installerFailureCodeIsFailed() {
        // InstallerX attaches the legacy pm failure code on RESULT_FIRST_USER.
        assertEquals(
            InstallerHandoffResult.InstallerFailed,
            InstallHandoffPolicy.mapInstallerResult(Activity.RESULT_FIRST_USER),
        )
        assertEquals(
            InstallerHandoffResult.InstallerFailed,
            InstallHandoffPolicy.mapInstallerResult(99),
        )
    }

    @Test
    fun handoffAllowed_firstHandoffAlwaysAllowed() {
        assertTrue(InstallHandoffPolicy.handoffAllowed(lastHandoffAt = 0L, nowAt = 1L))
    }

    @Test
    fun handoffAllowed_repeatInsideCooldownIsSuppressed() {
        val last = 100_000L
        assertFalse(
            InstallHandoffPolicy.handoffAllowed(lastHandoffAt = last, nowAt = last + InstallHandoffPolicy.HANDOFF_COOLDOWN_MS - 1),
        )
    }

    @Test
    fun handoffAllowed_repeatAtCooldownBoundaryIsAllowed() {
        val last = 100_000L
        assertTrue(
            InstallHandoffPolicy.handoffAllowed(lastHandoffAt = last, nowAt = last + InstallHandoffPolicy.HANDOFF_COOLDOWN_MS),
        )
    }
}

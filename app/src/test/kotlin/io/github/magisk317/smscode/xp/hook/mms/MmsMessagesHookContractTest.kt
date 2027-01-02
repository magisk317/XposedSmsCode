package io.github.magisk317.smscode.xp.hook.mms

import io.github.magisk317.smscode.projectFile
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MmsMessagesHookContractTest {

    @Test
    fun `conflict suppression notifies when plugin context is available`() {
        val source = projectFile(
            "hook/src/main/kotlin/io/github/magisk317/smscode/xp/hook/mms/MmsMessagesHook.kt",
        ).readText()

        // The hook is now a thin binding over the shared entry-point hook, so the
        // behaviour to protect is the binding itself: relay arbitration and the
        // conflict notification must both stay wired.
        val suppressIndex = source.indexOf("ModuleConflictArbiter.shouldSuppressByRelay")
        val notifyIndex = source.indexOf("SmsCodeConflictNoticeHelper.notifyConflictOnSms")

        assertTrue(suppressIndex >= 0, "MMS conflict suppression guard must remain")
        assertTrue(notifyIndex >= 0, "MMS conflict suppression must notify the user")
    }

}

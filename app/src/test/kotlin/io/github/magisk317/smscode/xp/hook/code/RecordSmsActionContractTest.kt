package io.github.magisk317.smscode.xp.hook.code

import io.github.magisk317.smscode.projectFile
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RecordSmsActionContractTest {

    @Test
    fun `record action uses incoming message type for notification code records`() {
        val source = projectFile(
            "hook/src/main/kotlin/io/github/magisk317/smscode/xp/hook/code/action/impl/RecordSmsAction.kt",
        ).readText()

        assertTrue("enabled = enabled ?: recordEnabledForMessageType(mSmsMsg)" in source)
        assertTrue("SmsMsg.MSG_TYPE_APP_NOTIFY -> HookRuntimeBridge.prefsAccess.recordAppNotifyEnabled" in source)
        assertTrue("SmsMsg.MSG_TYPE_CALL_NOTIFY -> HookRuntimeBridge.prefsAccess.recordCallNotifyEnabled" in source)
        assertTrue("val selectionArgs = arrayOf(smsMsg.msgType.toString())" in source)
        assertTrue("msgType = smsMsg.msgType" in source)
    }

}

package io.github.magisk317.smscode.xp.hook.code

import io.github.magisk317.smscode.projectFile
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NotifyActionContractTest {

    @Test
    fun `app owned fallback delegates posting to the shared runtime and app receiver`() {
        val source = projectFile(
            "hook/src/main/kotlin/io/github/magisk317/smscode/xp/hook/code/action/impl/NotifyAction.kt",
        ).readText()

        assertTrue("CodeNotificationDeliveryHelper.requestAppOwnedNotification" in source)
        assertTrue("intentFactory = CodeNotificationBroadcastContract::createIntent" in source)
        assertTrue("PhoneOwnedNotificationDispatcher.isPackageAllowedToPost" in source)
    }

}

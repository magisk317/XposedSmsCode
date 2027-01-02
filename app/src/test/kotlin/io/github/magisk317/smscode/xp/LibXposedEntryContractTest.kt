package io.github.magisk317.smscode.xp

import io.github.magisk317.smscode.projectFile
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LibXposedEntryContractTest {

    @Test
    fun `libxposed entrypoint and hot reload metadata stay aligned`() {
        assertEquals(
            "io.github.magisk317.smscode.xp.LibXposedEntry",
            projectFile("app/src/main/resources/META-INF/xposed/java_init.list").readText().trim(),
        )

        val moduleProps = projectFile("app/src/main/resources/META-INF/xposed/module.prop").readText()
        assertTrue("minApiVersion=102" in moduleProps)
        assertTrue("targetApiVersion=102" in moduleProps)
        assertTrue("autoHotReload=true" in moduleProps)

        val scope = projectFile("app/src/main/resources/META-INF/xposed/scope.list")
            .readLines()
            .filter { it.isNotBlank() }
            .toSet()
        assertTrue("system" in scope)
        assertTrue("android" in scope)
        assertTrue("com.android.phone" in scope)
        assertTrue("com.xiaomi.phone" in scope)
        assertTrue("com.android.providers.telephony" in scope)
        assertTrue("com.android.mms" in scope)
        assertTrue("com.google.android.apps.messaging" in scope)
    }

    @Test
    fun `sms code entry does not install relay notification ingress`() {
        val entrySource = projectFile(
            "hook/src/main/kotlin/io/github/magisk317/smscode/xp/LibXposedEntry.kt",
        ).readText()
        val manifest = projectFile("app/src/main/AndroidManifest.xml").readText()

        assertFalse("NotificationManagerHook()" in entrySource)
        assertFalse("ForwardReceiver" in manifest)
        assertFalse("ACTION_FORWARD_SMS" in manifest)
    }

    @Test
    fun `release shrinking preserves libxposed entry and hook contracts`() {
        val rules = projectFile("app/proguard-common.pro").readText()

        assertTrue("-keep class io.github.magisk317.smscode.xp.** { *; }" in rules)
        assertTrue("-keep class io.github.magisk317.xposed.** { *; }" in rules)
        assertTrue("implements io.github.libxposed.api.XposedInterface\$Hooker" in rules)
        assertTrue("extends io.github.libxposed.api.XposedModule" in rules)
        assertTrue("-dontwarn io.github.libxposed.api.**" in rules)
    }

    // The hot-reload source guards this file read out of the kit gitlink moved
    // to the kit repository with Wave 1 of the artifact-first rollout:
    // BaseLibXposedEntryHotReloadTest there pins the same invariants, this
    // consumer's superset included.
}

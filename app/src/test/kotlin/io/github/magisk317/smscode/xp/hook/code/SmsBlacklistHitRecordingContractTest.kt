package io.github.magisk317.smscode.xp.hook.code

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Source-order contracts for the blacklist hit audit trail. The recorder is
 * fire-and-forget glue across four entry points, so what must not drift is the
 * ordering: evaluate -> record -> act, and gate-before-persist on the app side.
 */
class SmsBlacklistHitRecordingContractTest {

    @Test
    fun `dispatch chain records the hit between evaluation and delete scheduling`() {
        val source = resolveProjectFile(
            "hook/src/main/kotlin/io/github/magisk317/smscode/xp/hook/code/SmsHandlerHook.kt",
        ).readText()

        val evaluate = source.indexOf(
            """SmsBlockEvaluator.evaluate(pluginContext, intent, eventId, "dispatch_chain")""",
        )
        val record = source.indexOf("SmsBlacklistHitRecorder.record(")
        val delete = source.indexOf("if (evaluation.blacklistDeleteOnly && evaluation.smsMsg != null)")

        assertTrue(evaluate >= 0, "dispatch chain must evaluate the blacklist")
        assertTrue(record > evaluate, "dispatch chain must record the hit after evaluation")
        assertTrue(record < delete, "dispatch chain must record the hit before delete-only handling")
    }

    @Test
    fun `provider gate keeps its own match list and records the matched draft`() {
        val source = resolveProjectFile(
            "hook/src/main/kotlin/io/github/magisk317/smscode/xp/hook/telephony/SmsProviderHook.kt",
        ).readText()

        assertTrue(
            source.contains("SmsProviderBlacklistEngine.decide("),
            "provider host must keep the match list host-side and use the shared decide core",
        )
        val decide = source.indexOf("SmsProviderBlacklistEngine.decide(")
        val record = source.indexOf("SmsBlacklistHitRecorder.record(")
        val write = source.indexOf("return decision.write")

        assertTrue(record > decide, "provider host must record after the decision")
        assertTrue(record < write, "provider host must record before returning the write decision")
    }

    @Test
    fun `provider hit insert gates on the enable pref before persisting`() {
        val source = resolveProjectFile(
            "runtime/src/main/kotlin/io/github/magisk317/smscode/data/db/DBProvider.kt",
        ).readText()

        val gate = source.indexOf("KEY_ENABLE_SMS_BLACKLIST_HIT_RECORDS")
        val insert = source.indexOf("db.addSmsBlacklistHit(")
        val trim = source.indexOf("db.trimSmsBlacklistHits(")

        assertTrue(gate in 0 until insert, "hit insert must read the enable gate before persisting")
        assertTrue(insert >= 0 && insert < trim, "retention trim must run after the insert")
    }

    @Test
    fun `dispatch intent handler passes the recorder port to the shared handler`() {
        val source = resolveProjectFile(
            "hook/src/main/kotlin/io/github/magisk317/smscode/xp/hook/code/SmsDispatchIntentHandler.kt",
        ).readText()

        assertTrue(
            source.contains("blacklistHitRecorder = blacklistHitRecorder,"),
            "the recorder port must reach the shared dispatch-intent handler",
        )
    }

    @Test
    fun `mms host fills the match detail and records through the shared slot`() {
        val source = resolveProjectFile(
            "hook/src/main/kotlin/io/github/magisk317/smscode/xp/hook/mms/MmsMessagesHook.kt",
        ).readText()

        val evaluation = source.substringAfter("return BlockEvaluation(").substringBefore(")")
        assertTrue(
            evaluation.contains("blacklistResult = result.blacklistResult"),
            "the MMS BlockEvaluation must carry the match detail for the recorder",
        )
        assertTrue(
            source.contains("override fun onBlacklistEvaluated"),
            "the MMS host must implement the shared recorder slot",
        )
    }

    private fun resolveProjectFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.isFile) return direct
        val parent = File("../$relativePath")
        require(parent.isFile) { "Cannot resolve file: $relativePath" }
        return parent
    }
}

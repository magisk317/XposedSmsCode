package io.github.magisk317.smscode.xp.hook.code

import android.content.ContentValues
import android.content.Context
import io.github.magisk317.smscode.data.db.entity.SmsMsg
import io.github.magisk317.smscode.runtime.bridge.HookRuntimeBridge
import io.github.magisk317.smscode.verification.BlacklistMatchResult
import io.github.magisk317.xposed.logging.XLog

/**
 * Reports one blacklist enforcement hit from a hook process to the module app.
 *
 * The row lands in the module's Room database through the module ContentProvider
 * (cross-uid access to the private DB file is unreliable), the same route
 * auto-input attempts take. Fire-and-forget: a failed insert is logged and never
 * allowed to disturb the hooked SMS path. The enable gate and the retention
 * limit live in [io.github.magisk317.smscode.data.db.DBProvider], so hook code
 * reports every match it sees.
 */
internal object SmsBlacklistHitRecorder {

    fun record(
        pluginContext: Context,
        smsMsg: SmsMsg?,
        blacklistResult: BlacklistMatchResult,
        blockReason: String?,
        eventId: String,
        source: String,
    ) {
        record(
            pluginContext = pluginContext,
            sender = smsMsg?.sender,
            body = smsMsg?.body,
            smsDate = smsMsg?.date ?: 0L,
            blacklistResult = blacklistResult,
            blockReason = blockReason,
            eventId = eventId,
            source = source,
        )
    }

    fun record(
        pluginContext: Context,
        sender: String?,
        body: String?,
        smsDate: Long,
        blacklistResult: BlacklistMatchResult,
        blockReason: String?,
        eventId: String,
        source: String,
    ) {
        if (!blacklistResult.matched) return
        runCatching {
            val uri = HookRuntimeBridge.contentProviderAccess
                .blacklistHitContentUri(pluginContext)
                .withProviderIpcToken(pluginContext)
            val values = ContentValues().apply {
                put("event_id", eventId)
                put("source", source)
                put("sender", sender)
                put("body", body)
                put("sms_date", smsDate)
                put("match_type", blacklistResult.matchType)
                put("pattern", blacklistResult.pattern)
                put("action_delete", blacklistResult.actionDelete)
                put("action_block", blacklistResult.actionBlock)
                put("block_reason", blockReason)
                put("created_at", System.currentTimeMillis())
            }
            pluginContext.contentResolver.insert(uri, values)
        }.onFailure {
            XLog.w(
                message = "Diag sms blacklist hit record failed: event_id=%s error=%s",
                eventId,
                it.message ?: "unknown",
            )
        }
    }
}

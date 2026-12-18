package io.github.magisk317.smscode.xp.hook.telephony

import android.content.Context
import io.github.magisk317.smscode.common.utils.SmsBlacklistUtils
import io.github.magisk317.smscode.hook.BuildConfig
import io.github.magisk317.smscode.runtime.bridge.HookRuntimeBridge
import io.github.magisk317.smscode.xp.hook.helper.XscHookHostCapabilities
import io.github.magisk317.smscode.xp.helper.ModuleConflictArbiter
import io.github.magisk317.smscode.xposed.hook.telephony.BaseSmsProviderHook
import io.github.magisk317.smscode.xposed.hook.telephony.SmsHookCapabilities
import io.github.magisk317.smscode.xposed.hook.telephony.SmsProviderBlacklistEngine
import io.github.magisk317.smscode.xposed.hook.telephony.SmsProviderDraft
import io.github.magisk317.smscode.xposed.hook.telephony.SmsProviderHookHost
import io.github.magisk317.smscode.xposed.hook.telephony.SmsProviderHookInstaller
import io.github.magisk317.smscode.xposed.hook.telephony.SmsProviderWriteDecision
import io.github.magisk317.smscode.verification.BlacklistMatchResult
import io.github.magisk317.smscode.xp.hook.code.SmsBlacklistHitRecorder
import java.security.MessageDigest

private object XscSmsProviderHookHost : SmsProviderHookHost {
    override val applicationId: String = BuildConfig.APPLICATION_ID

    override val capabilities: SmsHookCapabilities = XscHookHostCapabilities
    override val runtimeSession = XscHookHostCapabilities.smsHookRuntimeSession

    override fun onInboundSmsProviderWrite(
        pluginContext: Context,
        phoneContext: Context,
        drafts: List<SmsProviderDraft>,
        call: SmsProviderHookInstaller.WriteCall,
    ): SmsProviderWriteDecision {
        val enabled = runCatching { HookRuntimeBridge.prefsAccess.isEnabled(pluginContext) }.getOrDefault(false)
        val conflictSuppressed = runCatching {
            ModuleConflictArbiter.shouldSuppressByRelay(phoneContext, "XscSmsProviderHookHost")
        }.getOrDefault(false)
        // The match list stays host-side (not engine .evaluate) because the hit
        // record needs the draft that produced the match, not just the match.
        val matches = if (!enabled || conflictSuppressed) {
            emptyList()
        } else {
            drafts.map { draft ->
                runCatching { SmsBlacklistUtils.match(pluginContext, draft.address, draft.body) }
                    .getOrDefault(BlacklistMatchResult(matched = false))
            }
        }
        val decision = SmsProviderBlacklistEngine.decide(
            enabled = enabled,
            entitlementAllowed = true,
            conflictSuppressed = conflictSuppressed,
            matches = matches,
        )
        val matched = decision.matched
        val hitIndex = matches.indexOfFirst { it === matched }
        if (matched != null && hitIndex >= 0) {
            val draft = drafts[hitIndex]
            SmsBlacklistHitRecorder.record(
                pluginContext = pluginContext,
                sender = draft.address,
                body = draft.body,
                smsDate = draft.date ?: 0L,
                blacklistResult = matched,
                blockReason = SmsProviderBlacklistEngine.BLOCK_REASON,
                eventId = providerEventId(draft),
                source = SmsProviderBlacklistEngine.SOURCE,
            )
        }
        return decision.write
    }

    /**
     * Provider writes carry no intent, so there is no dispatch event id to
     * reuse. Hashing the insert content gives the unique (event_id, source)
     * index something stable: a re-issued identical write refreshes its row
     * instead of appending a duplicate hit.
     */
    private fun providerEventId(draft: SmsProviderDraft): String =
        MessageDigest.getInstance("SHA-256")
            .digest(((draft.address ?: "") + (draft.body ?: "")).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}

class SmsProviderHook : BaseSmsProviderHook(XscSmsProviderHookHost)

package io.github.magisk317.smscode.xp.hook.mms

import android.content.Context
import android.content.Intent
import io.github.magisk317.smscode.hook.BuildConfig
import io.github.magisk317.smscode.xp.helper.ModuleConflictArbiter
import io.github.magisk317.smscode.xp.helper.SmsCodeConflictNoticeHelper
import io.github.magisk317.smscode.xp.hook.code.CodeWorker
import io.github.magisk317.smscode.xp.hook.code.SmsBlockEvaluator
import io.github.magisk317.smscode.xp.hook.code.SmsBlacklistHitRecorder
import io.github.magisk317.smscode.data.db.entity.SmsMsg
import io.github.magisk317.smscode.verification.BlacklistMatchResult
import io.github.magisk317.smscode.xp.hook.helper.XscHookHostCapabilities
import io.github.magisk317.smscode.xposed.hook.telephony.SmsHookCapabilities
import io.github.magisk317.smscode.xposed.hook.telephony.BlockEvaluation
import io.github.magisk317.smscode.xposed.hook.telephony.MmsEntryPointHook
import io.github.magisk317.smscode.xposed.hook.telephony.MmsEntryPointHookHost

/**
 * XSC wiring for the shared MMS entry-point hook.
 *
 * XSC has no outbound forward pipeline: it shows the conflict notice when
 * another module already owns the SMS and records blacklist hits into the
 * module's hit log, while inbox deletion stays xinyi-only. Prefs, escaping,
 * parsing and process init come from the unified [HookHostCapabilities] adapter.
 */
private object XscMmsEntryPointHost : MmsEntryPointHookHost {
    override val applicationId: String = BuildConfig.APPLICATION_ID

    override val capabilities: SmsHookCapabilities = XscHookHostCapabilities

    override fun shouldSuppressByRelay(context: Context, tag: String): Boolean =
        ModuleConflictArbiter.shouldSuppressByRelay(context, tag)

    override fun onConflictNotice(pluginContext: Context, hostContext: Context, eventId: String) {
        SmsCodeConflictNoticeHelper.notifyConflictOnSms(pluginContext, hostContext, eventId)
    }

    override fun evaluateBlock(
        pluginContext: Context,
        intent: Intent,
        eventId: String,
        source: String,
    ): BlockEvaluation? {
        val result = SmsBlockEvaluator.evaluate(
            pluginContext = pluginContext,
            intent = intent,
            eventId = eventId,
            source = source,
        ) ?: return null
        return BlockEvaluation(
            smsMsg = result.smsMsg,
            blockReason = result.blockReason,
            blacklistDeleteOnly = result.blacklistDeleteOnly,
            blacklistResult = result.blacklistResult,
        )
    }

    override fun onBlacklistEvaluated(
        pluginContext: Context,
        evaluation: BlockEvaluation,
        eventId: String,
        source: String,
    ) {
        val blacklistResult = evaluation.blacklistResult as? BlacklistMatchResult ?: return
        val smsMsg = evaluation.smsMsg as? SmsMsg
        SmsBlacklistHitRecorder.record(
            pluginContext = pluginContext,
            sender = smsMsg?.sender,
            body = smsMsg?.body,
            smsDate = smsMsg?.date ?: 0L,
            blacklistResult = blacklistResult,
            blockReason = evaluation.blockReason,
            eventId = eventId,
            source = source,
        )
    }

    override fun runParseWorker(
        pluginContext: Context,
        phoneContext: Context,
        intent: Intent,
        eventId: String,
    ) {
        CodeWorker(pluginContext, phoneContext, intent, eventId).parse()
    }
}

/**
 * XSC MMS entry point.
 *
 * Delegates to the shared [MmsEntryPointHook]; this wrapper only exists because the
 * hook list needs a no-arg [io.github.magisk317.xposed.BaseHook] instance.
 */
class MmsMessagesHook : io.github.magisk317.xposed.BaseHook() {
    private val delegate = MmsEntryPointHook(XscMmsEntryPointHost)

    override fun hookOnLoadPackage(): Boolean = delegate.hookOnLoadPackage()

    override fun onLoadPackage(param: io.github.magisk317.xposed.LoadParam) {
        delegate.onLoadPackage(param)
    }

    override fun onHotReloading() {
        delegate.onHotReloading()
    }
}

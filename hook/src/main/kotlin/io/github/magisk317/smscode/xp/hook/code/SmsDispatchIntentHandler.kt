package io.github.magisk317.smscode.xp.hook.code

import android.content.Context
import android.content.Intent
import io.github.magisk317.smscode.xposed.hook.telephony.SmsHookRuntimeContext
import io.github.magisk317.smscode.common.utils.HookPrefsReader
import io.github.magisk317.smscode.data.db.entity.SmsMsg
import io.github.magisk317.smscode.xp.helper.ModuleConflictArbiter
import io.github.magisk317.smscode.xp.helper.SmsCodeConflictNoticeHelper
import io.github.magisk317.smscode.verification.DispatchGateDecision
import io.github.magisk317.smscode.runtime.verification.SmsHandlerDispatchDecision
import io.github.magisk317.smscode.verification.BlacklistMatchResult
import io.github.magisk317.smscode.runtime.verification.SmsDispatchIntentProcessor as SharedSmsDispatchIntentProcessor
import io.github.magisk317.smscode.runtime.verification.SmsDispatchIntentHandler as SharedSmsDispatchIntentHandler
import io.github.magisk317.smscode.runtime.verification.defaultGateDecision

/**
 * Host adapter over the shared [SharedSmsDispatchIntentHandler]; stop reasons and
 * outcomes reuse the shared types directly.
 */
internal class SmsDispatchIntentHandler(
    private val runtimeResolver: (String) -> SmsHookRuntimeContext?,
    private val moduleEnabledReader: (Context) -> Boolean = HookPrefsReader::isEnabled,
    private val conflictSuppressor: (Context, String) -> Boolean = { context, source ->
        ModuleConflictArbiter.shouldSuppressByRelay(context, source)
    },
    private val dispatchProcessor: (Context, Context, Intent, String) -> SmsDispatchIntentProcessor.Outcome =
        { pluginContext, phoneContext, intent, eventId ->
            SmsDispatchIntentProcessor(
                pluginContext = pluginContext,
                phoneContext = phoneContext,
            ).handle(intent, eventId)
        },
    private val conflictNotifier: (Context, Context, String, String) -> Unit =
        { pluginContext, phoneContext, eventId, _ ->
            SmsCodeConflictNoticeHelper.notifyConflictOnSms(pluginContext, phoneContext, eventId)
        },
    private val suppressionLogger: (String) -> Unit = {},
    private val blacklistDeleteScheduler: (Context, Context, SmsMsg) -> Unit = { _, _, _ -> },
    private val blacklistHitRecorder: (Context, Context, VerificationSmsMsg?, BlacklistMatchResult, SmsHandlerDispatchDecision.Decision, String) -> Unit =
        { pluginContext, _, smsMsg, blacklistResult, decision, eventId ->
            SmsBlacklistHitRecorder.record(
                pluginContext = pluginContext,
                sender = smsMsg?.raw?.sender,
                body = smsMsg?.raw?.body,
                smsDate = smsMsg?.raw?.date ?: 0L,
                blacklistResult = blacklistResult,
                blockReason = decision.blockReason?.wireValue,
                eventId = eventId,
                source = "dispatch_intent",
            )
        },
    private val inboundBlocker: (Any, Any, String, String) -> Unit = { _, _, _, _ -> },
    private val gateEvaluator: (Boolean, Boolean) -> DispatchGateDecision = ::defaultGateDecision,
) {
    private val delegate = SharedSmsDispatchIntentHandler<VerificationSmsMsg>(
        runtimeResolver = runtimeResolver,
        moduleEnabledReader = moduleEnabledReader,
        conflictSuppressor = conflictSuppressor,
        dispatchProcessor = { pluginContext, phoneContext, intent, eventId ->
            val outcome = dispatchProcessor(pluginContext, phoneContext, intent, eventId)
            SharedSmsDispatchIntentProcessor.Outcome<VerificationSmsMsg>(
                smsMsg = outcome.smsMsg?.toVerificationMessage(),
                blacklistResult = outcome.blacklistResult,
                parseResult = outcome.parseResult,
                decision = outcome.decision,
            )
        },
        conflictNotifier = conflictNotifier,
        suppressionLogger = suppressionLogger,
        blacklistDeleteScheduler = { pluginContext, phoneContext, smsMsg ->
            blacklistDeleteScheduler(pluginContext, phoneContext, smsMsg.raw)
        },
        blacklistHitRecorder = blacklistHitRecorder,
        inboundBlocker = inboundBlocker,
        gateEvaluator = gateEvaluator,
    )

    fun handle(
        intent: Intent,
        eventId: String,
        inboundSmsHandler: Any?,
        receiver: Any?,
    ): SharedSmsDispatchIntentHandler.Outcome {
        return delegate.handle(
            intent = intent,
            eventId = eventId,
            inboundSmsHandler = inboundSmsHandler,
            receiver = receiver,
        )
    }
}

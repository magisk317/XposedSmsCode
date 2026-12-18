package io.github.magisk317.smscode.ui.record

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.magisk317.smscode.runtime.contract.record.SmsBlacklistHitRecord
import io.github.magisk317.smscode.presentation.R
import io.github.magisk317.uikit.surface.AppIcon
import io.github.magisk317.uikit.surface.WorkspaceListItem
import io.github.magisk317.uikit.surface.WorkspaceListItemDefaults
import io.github.magisk317.uikit.text.AppText
import io.github.magisk317.uikit.text.AppTextRole
import io.github.magisk317.uikit.theme.AppColorRole
import io.github.magisk317.uikit.theme.appColor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Wire values shared with the hook side: the provider engine's block reason
 * and the dispatch decision's BlockReason wire enums. The label helpers below
 * map them (and the recorder sources) to human text.
 */
internal const val SMS_BLOCK_REASON_BLACKLIST = "blacklist_block"
internal const val SMS_BLOCK_REASON_PREF = "pref_block_sms"

@Composable
internal fun rememberBlacklistHitDateFormat(): SimpleDateFormat =
    remember { SimpleDateFormat("yyyy.MM.dd HH:mm:ss", Locale.getDefault()) }

@Composable
internal fun SmsBlacklistHitListItem(
    hit: SmsBlacklistHitRecord,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dateFormat: SimpleDateFormat = rememberBlacklistHitDateFormat(),
) {
    val sourceText = blacklistHitSourceText(hit.source)
    val notSetText = stringResource(R.string.blacklist_not_set)
    val senderTitle = compactBlacklistHitSenderTitle(hit.sender, notSetText)
    val matchText = stringResource(
        R.string.sms_blacklist_hit_match,
        blacklistHitMatchTypeText(hit.matchType),
        hit.pattern.orEmpty().ifBlank { notSetText },
    )
    val actionText = blacklistHitActionText(hit.actionDelete, hit.actionBlock)
    val blockText = hit.blockReason?.let { reason ->
        stringResource(R.string.sms_blacklist_hit_block_reason, blacklistHitBlockReasonText(reason))
    }.orEmpty()
    val actionLine = stringResource(R.string.sms_blacklist_hit_actions, actionText)
    val body = hit.body.orEmpty()
    val status = buildString {
        append(matchText)
        append(" · ")
        append(actionLine)
        if (blockText.isNotBlank()) {
            append(" · ")
            append(blockText)
        }
        append(" · ")
        append(sourceText)
    }
    WorkspaceListItem(
        modifier = modifier,
        onClick = onClick,
        leadingWidth = WorkspaceListItemDefaults.iconColumnWidth,
        leadingContent = {
            AppIcon(
                imageVector = Icons.Default.Email,
                contentDescription = stringResource(R.string.sms_icon_description),
            )
        },
        supportingContent = {
            AppText(
                text = status,
                role = AppTextRole.Footnote,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppText(
                text = senderTitle,
                role = AppTextRole.Title,
                color = appColor(AppColorRole.Primary),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
            )
            AppText(
                text = dateFormat.format(Date(hit.createdAt)),
                role = AppTextRole.BodySmall,
                color = appColor(AppColorRole.OnSurfaceVariant),
                maxLines = 1,
                textAlign = TextAlign.End,
            )
        }
        if (body.isNotBlank()) {
            AppText(
                text = body,
                role = AppTextRole.Body,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun compactBlacklistHitSenderTitle(sender: String?, fallback: String): String {
    val raw = sender?.takeIf { it.isNotBlank() } ?: fallback
    return raw.trim().take(8)
}

@Composable
internal fun blacklistHitSourceText(source: String): String {
    return when (source) {
        "dispatch_intent" -> stringResource(R.string.sms_blacklist_hit_source_dispatch_intent)
        "dispatch_chain" -> stringResource(R.string.sms_blacklist_hit_source_dispatch_chain)
        "mms" -> stringResource(R.string.sms_blacklist_hit_source_mms)
        "sms_provider" -> stringResource(R.string.sms_blacklist_hit_source_sms_provider)
        else -> source
    }
}

@Composable
internal fun blacklistHitMatchTypeText(matchType: String?): String {
    return when (matchType) {
        "number" -> stringResource(R.string.sms_blacklist_hit_match_number)
        "prefix" -> stringResource(R.string.sms_blacklist_hit_match_prefix)
        "regex" -> stringResource(R.string.sms_blacklist_hit_match_regex)
        "content" -> stringResource(R.string.sms_blacklist_hit_match_content)
        else -> matchType.orEmpty().ifBlank { stringResource(R.string.blacklist_not_set) }
    }
}

@Composable
internal fun blacklistHitActionText(actionDelete: Boolean, actionBlock: Boolean): String {
    return when {
        actionDelete && actionBlock -> stringResource(R.string.sms_blacklist_hit_action_delete_and_block)
        actionDelete -> stringResource(R.string.sms_blacklist_hit_action_delete)
        actionBlock -> stringResource(R.string.sms_blacklist_hit_action_block)
        else -> stringResource(R.string.sms_blacklist_hit_action_none)
    }
}

@Composable
internal fun blacklistHitBlockReasonText(reason: String): String {
    return when (reason) {
        SMS_BLOCK_REASON_BLACKLIST -> stringResource(R.string.sms_blacklist_hit_block_reason_blacklist)
        SMS_BLOCK_REASON_PREF -> stringResource(R.string.sms_blacklist_hit_block_reason_pref)
        else -> reason
    }
}

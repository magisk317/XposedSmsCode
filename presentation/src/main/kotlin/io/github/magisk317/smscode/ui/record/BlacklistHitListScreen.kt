@file:Suppress("LocalContextGetResourceValueCall")

package io.github.magisk317.smscode.ui.record

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.magisk317.smscode.common.constant.PrefConst
import io.github.magisk317.smscode.common.utils.HookPreferenceMirror
import io.github.magisk317.smscode.runtime.contract.record.SmsBlacklistHitRecord
import io.github.magisk317.smscode.presentation.R
import io.github.magisk317.smscode.runtime.bridge.UiCodeRecordAccess
import io.github.magisk317.smscode.runtime.common.prefs.AppPreferencesDataStore
import io.github.magisk317.smscode.ui.home.RetentionDialog
import io.github.magisk317.smscode.ui.home.SwitchItem
import io.github.magisk317.smscode.ui.home.rememberPrefBoolean
import io.github.magisk317.uikit.R as UiKitR
import io.github.magisk317.uikit.common.AppSnackbarDuration
import io.github.magisk317.uikit.common.AppSnackbarHost
import io.github.magisk317.uikit.common.AppSnackbarHostState
import io.github.magisk317.uikit.common.AppSnackbarResult
import io.github.magisk317.uikit.common.showLatestSnackbar
import io.github.magisk317.uikit.preference.AppArrowItem
import io.github.magisk317.uikit.preference.TextInputDialog
import io.github.magisk317.uikit.surface.AppAlertDialog
import io.github.magisk317.uikit.surface.AppBottomSheet
import io.github.magisk317.uikit.surface.AppIcon
import io.github.magisk317.uikit.surface.AppIconButton
import io.github.magisk317.uikit.surface.AppPrimaryButton
import io.github.magisk317.uikit.surface.AppSecondaryButton
import io.github.magisk317.uikit.surface.AppSwipeToDismissBox
import io.github.magisk317.uikit.surface.AppSwipeToDismissValue
import io.github.magisk317.uikit.surface.AppTextButton
import io.github.magisk317.uikit.surface.rememberAppSwipeToDismissState
import io.github.magisk317.uikit.surface.swipeRevealSurface
import io.github.magisk317.uikit.surface.GlassAnchorMenuButton
import io.github.magisk317.uikit.theme.LocalUiKitSurfaceBlur
import io.github.magisk317.uikit.surface.rememberUiKitGlassTopBar
import io.github.magisk317.uikit.surface.GlassAnchorMenuPopup
import io.github.magisk317.uikit.surface.WorkspaceEmptyState
import io.github.magisk317.uikit.surface.WorkspaceListDivider
import io.github.magisk317.uikit.surface.rememberGlassAnchorMenuState
import io.github.magisk317.uikit.theme.AppColorRole
import io.github.magisk317.uikit.theme.UiKitStyle
import io.github.magisk317.uikit.theme.appColor
import io.github.magisk317.uikit.theme.currentUiKitStyle
import io.github.magisk317.uikit.text.AppText
import io.github.magisk317.uikit.text.AppTextRole
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import java.text.SimpleDateFormat
import java.util.Date
import top.yukonga.miuix.kmp.glass.GlassPopupItem

/**
 * The blacklist hit log: what the module's blacklist actually swallowed,
 * recorded by the hook processes through the module ContentProvider. Rows
 * carry the matched rule and the enforced actions; swiping or the detail
 * sheet's delete removes a row with an undo snackbar, and the sheet exposes
 * the same reserve toggle + history limit as the code-record screen.
 */
@Composable
fun BlacklistHitListScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val recordAccess = koinInject<UiCodeRecordAccess>()
    val listState = rememberLazyListState()
    val dateFormat = rememberBlacklistHitDateFormat()
    val snackbarHostState = remember { AppSnackbarHostState() }
    val scope = rememberCoroutineScope()
    val hitListTitle = stringResource(R.string.sms_blacklist_hit_list_title)
    var historyLimit by remember { mutableStateOf(PrefConst.SMS_BLACKLIST_HIT_HISTORY_LIMIT_DEFAULT) }
    val effectiveLimit = remember(historyLimit) {
        historyLimit.toIntOrNull()
            ?.takeIf { it > 0 }
            ?: Int.MAX_VALUE
    }
    val hits by remember(recordAccess, effectiveLimit) {
        recordAccess.blacklistHitsFlow(context, effectiveLimit)
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val savedSnackbarText = remember(context) { context.getString(R.string.pref_sync_toast) }
    var detailHit by remember { mutableStateOf<SmsBlacklistHitRecord?>(null) }
    var showClearDialog by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showHistoryLimitDialog by remember { mutableStateOf(false) }
    var showHistoryLimitInput by remember { mutableStateOf(false) }
    val historyLimitSummary = run {
        val entries = stringArrayResource(R.array.history_limit_entry_list)
        val values = stringArrayResource(R.array.history_limit_value_list)
        val index = values.indexOf(historyLimit)
        if (index >= 0) {
            entries[index]
        } else {
            "$historyLimit $hitListTitle"
        }
    }

    LaunchedEffect(context) {
        historyLimit = AppPreferencesDataStore.getString(
            context,
            PrefConst.KEY_HISTORY_LIMIT_SMS_BLACKLIST_HIT,
            PrefConst.SMS_BLACKLIST_HIT_HISTORY_LIMIT_DEFAULT,
        )
    }

    fun saveHistoryLimit(value: String) {
        historyLimit = value
        scope.launch {
            AppPreferencesDataStore.setString(
                context,
                PrefConst.KEY_HISTORY_LIMIT_SMS_BLACKLIST_HIT,
                value,
            )
            HookPreferenceMirror.publish(context)
            snackbarHostState.showLatestSnackbar(savedSnackbarText)
        }
    }

    val deleteAndUndo: (SmsBlacklistHitRecord) -> Unit = { hit ->
        scope.launch {
            recordAccess.removeBlacklistHits(context, listOf(hit.id))
            val result = snackbarHostState.showLatestSnackbar(
                message = context.resources.getQuantityString(R.plurals.some_items_removed, 1, 1),
                actionLabel = context.getString(R.string.revoke),
                duration = AppSnackbarDuration.Long,
            )
            if (result == AppSnackbarResult.ActionPerformed) {
                recordAccess.restoreBlacklistHits(context, listOf(hit))
            }
        }
    }

    if (showClearDialog) {
        AppAlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { AppText(stringResource(R.string.sms_blacklist_hit_clear_dialog_title)) },
            text = { AppText(stringResource(R.string.sms_blacklist_hit_clear_dialog_message)) },
            confirmButton = {
                AppTextButton(text = stringResource(R.string.action_clear_records), onClick = {
                        showClearDialog = false
                        scope.launch {
                            val deleted = recordAccess.listBlacklistHits(context, Int.MAX_VALUE)
                            if (deleted.isNotEmpty()) {
                                recordAccess.clearBlacklistHits(context)
                                val result = snackbarHostState.showLatestSnackbar(
                                    message = context.resources.getQuantityString(
                                        R.plurals.some_items_removed,
                                        deleted.size,
                                        deleted.size,
                                    ),
                                    actionLabel = context.getString(R.string.revoke),
                                    duration = AppSnackbarDuration.Long,
                                )
                                if (result == AppSnackbarResult.ActionPerformed) {
                                    recordAccess.restoreBlacklistHits(context, deleted)
                                }
                            }
                        }
                    })
            },
            dismissButton = {
                AppTextButton(text = stringResource(R.string.cancel), onClick = { showClearDialog = false })
            },
        )
    }

    AppBottomSheet(
        show = showSettingsSheet,
        onDismissRequest = { showSettingsSheet = false },
        title = stringResource(R.string.record_settings_title_with_target, hitListTitle),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SwitchItem(
                title = stringResource(R.string.pref_enable_sms_blacklist_hit_records_title),
                summary = "",
                key = PrefConst.KEY_ENABLE_SMS_BLACKLIST_HIT_RECORDS,
                defaultValue = true,
            )
            AppArrowItem(
                title = stringResource(
                    UiKitR.string.pref_history_limit_title_with_target,
                    hitListTitle,
                ),
                summary = historyLimitSummary,
            ) {
                showHistoryLimitDialog = true
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    if (showHistoryLimitDialog) {
        RetentionDialog(
            selectedValue = historyLimit,
            onDismiss = { showHistoryLimitDialog = false },
            titleId = UiKitR.string.pref_history_limit_title,
            entriesId = R.array.history_limit_entry_list,
            valuesId = R.array.history_limit_value_list,
        ) { value ->
            if (value == "-1") {
                showHistoryLimitInput = true
            } else {
                saveHistoryLimit(value)
            }
            showHistoryLimitDialog = false
        }
    }

    if (showHistoryLimitInput) {
        TextInputDialog(
            title = stringResource(R.string.history_limit_custom_entry),
            initialValue = if (historyLimit == "0" || historyLimit == "-1") "" else historyLimit,
            selectAllOnOpen = true,
            showClearButton = true,
            onDismiss = { showHistoryLimitInput = false },
        ) { value ->
            if (value.all { it.isDigit() } && value.isNotEmpty()) {
                saveHistoryLimit(value)
            }
            showHistoryLimitInput = false
        }
    }

    val hitListBody: @Composable (PaddingValues, Modifier) -> Unit = { listPadding, scrollModifier ->
        Box(modifier = Modifier.fillMaxSize()) {
            if (hits.isEmpty()) {
                WorkspaceEmptyState(
                    title = hitListTitle,
                    summary = stringResource(R.string.sms_blacklist_hit_recent_empty),
                    modifier = Modifier.fillMaxSize(),
                    icon = {
                        AppIcon(
                            imageVector = Icons.Default.Block,
                            contentDescription = null,
                            modifier = Modifier
                                .padding(bottom = 8.dp)
                                .size(64.dp),
                            tint = appColor(AppColorRole.OnSurfaceVariant),
                        )
                    },
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(scrollModifier)
                        .padding(horizontal = 12.dp),
                    contentPadding = PaddingValues(
                        top = listPadding.calculateTopPadding(),
                        bottom = 24.dp,
                    ),
                ) {
                    items(
                        items = hits,
                        key = { it.id },
                    ) { hit ->
                        BlacklistHitSwipeItem(
                            hit = hit,
                            dateFormat = dateFormat,
                            onDelete = deleteAndUndo,
                            onClick = { detailHit = hit },
                        )
                        WorkspaceListDivider()
                    }
                }
            }

            AppSnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding(),
            )
        }
    }

    val pageGlass = rememberUiKitGlassTopBar()
    val menuState = rememberGlassAnchorMenuState()
    val menuIcon: @Composable () -> Unit = {
        AppIcon(
            imageVector = Icons.Default.Settings,
            contentDescription = stringResource(R.string.tab_settings),
        )
    }

    val actions: @Composable RowScope.() -> Unit = {
        AppIconButton(
            onClick = { showClearDialog = true },
            enabled = hits.isNotEmpty(),
        ) {
            AppIcon(
                imageVector = Icons.Default.Delete,
                contentDescription = stringResource(R.string.action_clear_records_content_description),
            )
        }
        if (currentUiKitStyle() == UiKitStyle.Miuix) {
            GlassAnchorMenuButton(state = menuState, icon = menuIcon)
        } else {
            AppIconButton(onClick = { showSettingsSheet = true }) {
                AppIcon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = stringResource(R.string.tab_settings),
                )
            }
        }
    }

    // miuix contract: the anchored panel composes in the page's root Box —
    // inside BlacklistHitListScreenMiuix, not next to the top-bar trigger —
    // so the popup is handed down as a lambda instead of a sibling of the
    // button. BoxScope-typed because GlassAnchorMenuPopup is a BoxScope
    // extension (miuix's GlassTransformPopup is one too).
    val menuPopup: (@Composable BoxScope.() -> Unit)? = if (currentUiKitStyle() == UiKitStyle.Miuix) {
        {
            GlassAnchorMenuPopup(
                state = menuState,
                icon = menuIcon,
                backdrop = pageGlass.backdrop.takeIf { LocalUiKitSurfaceBlur.current.usesBackdrop },
                menu = { dismiss ->
                    val enableRecordsState = rememberPrefBoolean(
                        PrefConst.KEY_ENABLE_SMS_BLACKLIST_HIT_RECORDS,
                        true,
                    )
                    GlassPopupItem(
                        text = stringResource(R.string.pref_enable_sms_blacklist_hit_records_title),
                        selected = enableRecordsState.value,
                        onClick = {
                            enableRecordsState.value = !enableRecordsState.value
                            scope.launch {
                                AppPreferencesDataStore.setBoolean(
                                    context,
                                    PrefConst.KEY_ENABLE_SMS_BLACKLIST_HIT_RECORDS,
                                    enableRecordsState.value,
                                )
                                HookPreferenceMirror.publish(context)
                            }
                            dismiss()
                        },
                    )
                    GlassPopupItem(
                        text = stringResource(
                            UiKitR.string.pref_history_limit_title_with_target,
                            hitListTitle,
                        ),
                        summary = historyLimitSummary,
                        onClick = {
                            showHistoryLimitDialog = true
                            dismiss()
                        },
                    )
                },
            )
        }
    } else {
        null
    }

    when (currentUiKitStyle()) {
        UiKitStyle.Miuix -> BlacklistHitListScreenMiuix(
            onBack = onBack,
            actions = actions,
            pageGlass = pageGlass,
            anchorMenuPopup = menuPopup,
            listState = listState,
            body = hitListBody,
        )

        UiKitStyle.Expressive -> BlacklistHitListScreenMaterial(
            onBack = onBack,
            actions = actions,
            listState = listState,
            body = hitListBody,
        )
    }

    detailHit?.let { hit ->
        BlacklistHitDetailDialog(
            hit = hit,
            dateFormat = dateFormat,
            onDismiss = { detailHit = null },
            onDelete = {
                deleteAndUndo(hit)
                detailHit = null
            },
        )
    }
}

@Composable
private fun BlacklistHitSwipeItem(
    hit: SmsBlacklistHitRecord,
    dateFormat: SimpleDateFormat,
    onDelete: (SmsBlacklistHitRecord) -> Unit,
    onClick: () -> Unit,
) {
    val dismissState = rememberAppSwipeToDismissState()
    LaunchedEffect(dismissState.currentValue) {
        if (dismissState.currentValue == AppSwipeToDismissValue.Settled) return@LaunchedEffect
        onDelete(hit)
        dismissState.snapTo(AppSwipeToDismissValue.Settled)
    }

    AppSwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = true,
        backgroundContent = { direction ->
            val fromStart = direction == AppSwipeToDismissValue.StartToEnd
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(swipeRevealSurface(color = appColor(AppColorRole.ErrorContainer)))
                    .padding(horizontal = 24.dp),
                contentAlignment = if (fromStart) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                AppIcon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = stringResource(R.string.remove),
                    tint = appColor(AppColorRole.OnErrorContainer),
                )
            }
        },
    ) {
        SmsBlacklistHitListItem(
            hit = hit,
            onClick = onClick,
            dateFormat = dateFormat,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun BlacklistHitDetailDialog(
    hit: SmsBlacklistHitRecord,
    dateFormat: SimpleDateFormat,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
) {
    val notSet = stringResource(R.string.blacklist_not_set)
    val sender = hit.sender.orEmpty().ifBlank { notSet }
    val body = hit.body.orEmpty().ifBlank { notSet }
    val smsTime = formatBlacklistHitTime(dateFormat, hit.smsDate)
    val createdTime = formatBlacklistHitTime(dateFormat, hit.createdAt)
    val source = blacklistHitSourceText(hit.source)
    val match = stringResource(
        R.string.sms_blacklist_hit_match,
        blacklistHitMatchTypeText(hit.matchType),
        hit.pattern.orEmpty().ifBlank { notSet },
    )
    val actions = blacklistHitActionText(hit.actionDelete, hit.actionBlock)
    val blockReason = hit.blockReason
        ?.let { blacklistHitBlockReasonText(it) }
        .orEmpty()

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { AppText(stringResource(R.string.sms_blacklist_hit_detail_title)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BlacklistHitDetailField(stringResource(R.string.detail_sender), sender)
                BlacklistHitDetailField(stringResource(R.string.detail_content), body)
                BlacklistHitDetailField(stringResource(R.string.detail_original_time), smsTime)
                BlacklistHitDetailField(stringResource(R.string.sms_blacklist_hit_created_at), createdTime)
                BlacklistHitDetailField(stringResource(R.string.sms_blacklist_hit_source), source)
                BlacklistHitDetailField(stringResource(R.string.sms_blacklist_hit_match_label), match)
                BlacklistHitDetailField(stringResource(R.string.sms_blacklist_hit_actions_label), actions)
                if (blockReason.isNotBlank()) {
                    BlacklistHitDetailField(stringResource(R.string.sms_blacklist_hit_block_reason_label), blockReason)
                }
                BlacklistHitDetailField(stringResource(R.string.sms_blacklist_hit_event_id), hit.eventId)
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AppSecondaryButton(
                    modifier = Modifier.weight(1f),
                    text = stringResource(R.string.action_close),
                    onClick = onDismiss,
                )
                AppPrimaryButton(
                    modifier = Modifier.weight(1f),
                    text = stringResource(R.string.action_delete),
                    onClick = {
                        onDelete()
                        onDismiss()
                    },
                )
            }
        },
    )
}

@Composable
private fun BlacklistHitDetailField(
    label: String,
    value: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        AppText(
            text = label,
            role = AppTextRole.Footnote,
            color = appColor(AppColorRole.Primary),
            fontWeight = FontWeight.Bold,
        )
        AppText(
            text = value,
            role = AppTextRole.Body,
            color = appColor(AppColorRole.OnSurface),
        )
    }
}

private fun formatBlacklistHitTime(
    dateFormat: SimpleDateFormat,
    value: Long,
): String {
    return if (value > 0L) dateFormat.format(Date(value)) else "-"
}

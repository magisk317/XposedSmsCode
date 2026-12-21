@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@file:Suppress("LocalContextGetResourceValueCall")

package io.github.magisk317.smscode.ui.home

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.magisk317.smscode.common.constant.Const
import io.github.magisk317.smscode.common.constant.PrefConst
import io.github.magisk317.smscode.common.utils.HookPreferenceMirror
import io.github.magisk317.smscode.presentation.BuildConfig
import io.github.magisk317.smscode.presentation.R
import io.github.magisk317.smscode.runtime.common.prefs.AppPreferencesDataStore
import io.github.magisk317.smscode.runtime.common.utils.BrowserUtils
import io.github.magisk317.uikit.R as UiKitR
import io.github.magisk317.uikit.preference.AppArrowItem
import io.github.magisk317.uikit.preference.RuntimeLogDiagnosticsCallbacks
import io.github.magisk317.uikit.preference.RuntimeLogDiagnosticsItem
import io.github.magisk317.uikit.preference.RuntimeLogDiagnosticsItems
import io.github.magisk317.uikit.preference.RuntimeLogDiagnosticsLabels
import io.github.magisk317.uikit.preference.RuntimeLogDiagnosticsLayout
import io.github.magisk317.uikit.preference.RuntimeLogDiagnosticsState
import io.github.magisk317.uikit.preference.RuntimeLogShareEntryMode
import io.github.magisk317.uikit.preference.SectionCard
import io.github.magisk317.xposed.logging.MagiskOtel
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.magisk317.uikit.backup.BackupChoiceDialog
import io.github.magisk317.uikit.backup.BackupChoiceOption
import io.github.magisk317.uikit.backup.R as BackupUiKitR

/**
 * SMS recognition page: the hook-wide module switch first (the settings home is entries only,
 * and this is the page whose behaviour the switch gates), then parsing, rules, SIM notes and
 * the notification behaviour the recognized code produces.
 */
@Composable
internal fun SettingsRecognitionDetailSection(state: SettingsBodyState) {
    val moduleEnabled = state.moduleEnabled
    val markPrefsSaved = state.markPrefsSaved
    val settingsViewModel = state.settingsViewModel
    var simSlot1Remark by state.simSlot1Remark
    var simSlot2Remark by state.simSlot2Remark
    var showKeywordsDialog by state.showKeywordsDialog
    var showSmsTestDialog by state.showSmsTestDialog
    var showSimSlotRemarkDialog by state.showSimSlotRemarkDialog
    val showCodeNotificationEnabled = state.showCodeNotificationEnabled
    val handleCodeNotificationToggle = state.handleCodeNotificationToggle
    val autoCancelNotificationEnabled = state.autoCancelNotificationEnabled
    var retentionTime by state.retentionTime
    var showRetentionDialog by state.showRetentionDialog
    SectionCard {
        SwitchItem(
            title = stringResource(id = UiKitR.string.pref_enable_title),
            summary = stringResource(id = UiKitR.string.pref_enable_summary),
            key = PrefConst.KEY_ENABLE,
            defaultValue = true,
            stateOverride = moduleEnabled,
            onSaved = markPrefsSaved,
        )
        SwitchItem(
            title = stringResource(id = UiKitR.string.pref_copy_to_clipboard_title),
            summary = stringResource(id = UiKitR.string.pref_copy_to_clipboard_summary),
            key = PrefConst.KEY_COPY_TO_CLIPBOARD,
            defaultValue = false,
            onSaved = markPrefsSaved,
        )
        AppArrowItem(
            title = stringResource(id = R.string.pref_smscode_keywords_title),
            summary = stringResource(id = R.string.pref_smscode_keywords_summary),
        ) { showKeywordsDialog = true }
        AppArrowItem(
            title = stringResource(id = R.string.pref_smscode_test_title),
            summary = stringResource(id = R.string.pref_smscode_test_summary),
        ) { showSmsTestDialog = true }
        AppArrowItem(
            title = stringResource(id = UiKitR.string.pref_sim_slot1_remark_title),
            summary = simSlotRemarkSummary(simSlot1Remark),
        ) { showSimSlotRemarkDialog = 0 }
        AppArrowItem(
            title = stringResource(id = UiKitR.string.pref_sim_slot2_remark_title),
            summary = simSlotRemarkSummary(simSlot2Remark),
        ) { showSimSlotRemarkDialog = 1 }
        AppArrowItem(
            title = stringResource(id = UiKitR.string.pref_code_rules_title),
            summary = stringResource(id = UiKitR.string.pref_code_rules_summary),
        ) {
            settingsViewModel.openSmsCodeRules()
        }
        SwitchItem(
            title = stringResource(id = UiKitR.string.pref_show_toast_title),
            summary = stringResource(id = UiKitR.string.pref_show_toast_summary),
            key = PrefConst.KEY_SHOW_TOAST,
            defaultValue = true,
            onSaved = markPrefsSaved,
        )
        io.github.magisk317.uikit.preference.ActionSwitchItem(
            title = stringResource(id = UiKitR.string.pref_show_code_notification_title),
            summary = stringResource(id = UiKitR.string.pref_show_code_notification_summary),
            checked = showCodeNotificationEnabled.value,
            onClick = {
                handleCodeNotificationToggle(!showCodeNotificationEnabled.value)
            },
            onCheckedChange = handleCodeNotificationToggle,
        )
        if (showCodeNotificationEnabled.value) {
            SwitchItem(
                title = stringResource(id = UiKitR.string.pref_auto_cancel_notification_title),
                summary = stringResource(id = UiKitR.string.pref_auto_cancel_notification_summary),
                key = PrefConst.KEY_AUTO_CANCEL_CODE_NOTIFICATION,
                defaultValue = PrefConst.AUTO_CANCEL_CODE_NOTIFICATION_DEFAULT,
                stateOverride = autoCancelNotificationEnabled,
                onToggle = { autoCancelNotificationEnabled.value = it },
                onSaved = markPrefsSaved,
            )
            if (autoCancelNotificationEnabled.value) {
                AppArrowItem(
                    title = stringResource(id = UiKitR.string.pref_notification_retention_time_title),
                    summary = notificationRetentionEntryLabel(retentionTime),
                ) { showRetentionDialog = true }
            }
        }
    }
}

/** Auto-input page: accessibility service entry plus fill and timing behaviour. */
@Composable
internal fun SettingsAutoInputDetailSection(state: SettingsBodyState) {
    val supportsAccessibilityAutoInput = state.supportsAccessibilityAutoInput
    var autoInputAccessibilityEnabled by state.autoInputAccessibilityEnabled
    val scope = state.scope
    val context = state.context
    val autoInputEnabled = state.autoInputEnabled
    var autoInputDelay by state.autoInputDelay
    var autoInputInterval by state.autoInputInterval
    var showAutoInputDialog by state.showAutoInputDialog
    var showAutoInputIntervalDialog by state.showAutoInputIntervalDialog
    val markPrefsSaved = state.markPrefsSaved
    val openAccessibilitySettings = state.openAccessibilitySettings
    SectionCard {
        if (supportsAccessibilityAutoInput) {
            io.github.magisk317.uikit.preference.ActionSwitchItem(
                title = stringResource(id = UiKitR.string.pref_auto_input_accessibility_service_title),
                summary = stringResource(id = UiKitR.string.pref_auto_input_accessibility_service_summary),
                checked = autoInputAccessibilityEnabled,
                onClick = {
                    scope.launch {
                        val success = toggleAccessibilityServiceViaRoot(context, !autoInputAccessibilityEnabled)
                        if (success) {
                            autoInputAccessibilityEnabled = !autoInputAccessibilityEnabled
                        } else {
                            openAccessibilitySettings()
                        }
                    }
                },
                onCheckedChange = { isChecked ->
                    scope.launch {
                        val success = toggleAccessibilityServiceViaRoot(context, isChecked)
                        if (success) {
                            autoInputAccessibilityEnabled = isChecked
                        } else {
                            openAccessibilitySettings()
                        }
                    }
                },
            )
        }
        SwitchItem(
            title = stringResource(id = UiKitR.string.pref_enable_auto_input_code_title),
            summary = stringResource(id = UiKitR.string.pref_enable_auto_input_code_summary),
            key = PrefConst.KEY_ENABLE_AUTO_INPUT_CODE,
            defaultValue = true,
            stateOverride = autoInputEnabled,
            onSaved = markPrefsSaved,
        )
        SwitchItem(
            title = stringResource(id = UiKitR.string.pref_enable_auto_enter_code_title),
            summary = stringResource(id = UiKitR.string.pref_enable_auto_enter_code_summary),
            key = PrefConst.KEY_ENABLE_AUTO_ENTER_CODE,
            defaultValue = false,
            onSaved = markPrefsSaved,
        )
        AppArrowItem(
            title = stringResource(id = UiKitR.string.pref_auto_input_code_delay_title),
            summary = stringResource(id = UiKitR.string.pref_auto_input_code_delay_summary, autoInputDelay),
        ) { showAutoInputDialog = true }
        AppArrowItem(
            title = stringResource(id = UiKitR.string.pref_auto_input_code_interval_title),
            summary = stringResource(
                id = UiKitR.string.pref_auto_input_code_interval_summary,
                autoInputInterval,
            ),
        ) { showAutoInputIntervalDialog = true }
    }
}

/**
 * Experimental page: risky switches only. The old notification-listener settings entry is
 * gone - the mark-as-read switch already deep-links there when the permission is missing.
 */
@Composable
internal fun SettingsExperimentalDetailSection(state: SettingsBodyState) {
    val markPrefsSaved = state.markPrefsSaved
    val context = state.context
    SectionCard {
        SwitchItem(
            title = stringResource(id = UiKitR.string.pref_block_sms_title),
            summary = stringResource(id = UiKitR.string.pref_block_sms_summary),
            key = PrefConst.KEY_BLOCK_SMS,
            defaultValue = false,
            onSaved = markPrefsSaved,
        )
        SwitchItem(
            title = stringResource(id = R.string.pref_mark_as_read_title),
            summary = stringResource(id = R.string.pref_mark_as_read_summary),
            key = PrefConst.KEY_MARK_AS_READ,
            defaultValue = false,
            onSaved = markPrefsSaved,
            onToggle = { enabled ->
                if (enabled && !isCodeMarkReadListenerEnabled(context)) {
                    context.startActivity(
                        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            },
        )
        SwitchItem(
            title = stringResource(id = R.string.pref_delete_sms_title),
            summary = stringResource(id = R.string.pref_delete_sms_summary),
            key = PrefConst.KEY_DELETE_SMS,
            defaultValue = false,
            onSaved = markPrefsSaved,
        )
        SwitchItem(
            title = stringResource(id = R.string.pref_kill_me_title),
            summary = stringResource(id = R.string.pref_kill_me_summary),
            key = PrefConst.KEY_KILL_ME,
            defaultValue = false,
            onSaved = markPrefsSaved,
        )
    }
}

/** About & updates page: update channel rows, the runtime-log tooling and the privacy policy. */
@Composable
internal fun SettingsAboutUpdatesDetailSection(state: SettingsBodyState) {
    val scope = state.scope
    val context = state.context
    val markPrefsSaved = state.markPrefsSaved
    var runtimeLogRetentionDays by state.runtimeLogRetentionDays
    val analyticsEnabled = state.analyticsEnabled
    val allowsLogExport = state.allowsLogExport
    val saveRuntimeLogBundle = state.saveRuntimeLogBundle
    var showRuntimeLogRetentionDialog by state.showRuntimeLogRetentionDialog
    var showClearLogConfirmDialog by state.showClearLogConfirmDialog
    SectionCard {
        UpdateSettingsSection()
        RuntimeLogDiagnosticsItems(
            labels = RuntimeLogDiagnosticsLabels(
                shareLogTitle = stringResource(id = UiKitR.string.pref_share_log_title),
                shareLogSummary = stringResource(id = UiKitR.string.pref_share_log_summary),
                retentionTitle = stringResource(id = UiKitR.string.pref_runtime_log_retention_days_title),
                retentionSummary = pluralStringResource(
                    id = R.plurals.pref_runtime_log_retention_days_summary,
                    count = runtimeLogRetentionDays,
                    runtimeLogRetentionDays,
                ),
                clearLogTitle = stringResource(id = R.string.runtime_log_clear_confirm_title),
                clearLogSummary = stringResource(id = R.string.runtime_log_clear_summary),
            ),
            state = RuntimeLogDiagnosticsState(
                analyticsEnabled = analyticsEnabled.value,
            ),
            callbacks = RuntimeLogDiagnosticsCallbacks(
                onShareLog = if (allowsLogExport) {
                    { saveRuntimeLogBundle() }
                } else {
                    {}
                },
                onRetentionClick = if (allowsLogExport) {
                    { showRuntimeLogRetentionDialog = true }
                } else {
                    {}
                },
                onClearLogClick = if (allowsLogExport) {
                    { showClearLogConfirmDialog = true }
                } else {
                    {}
                },
                onAnalyticsEnabledChange = if (!BuildConfig.DEBUG && !BuildConfig.IS_CI_BUILD) {
                    { enabled ->
                        scope.launch {
                            AppPreferencesDataStore.setBoolean(
                                context,
                                PrefConst.KEY_ENABLE_ANALYTICS,
                                enabled,
                            )
                            HookPreferenceMirror.publish(context)
                            markPrefsSaved()
                        }
                        MagiskOtel.configure(
                            MagiskOtel.Config(
                                enabled = BuildConfig.DEBUG || BuildConfig.IS_CI_BUILD || enabled,
                                serviceName = "xposedsmscode",
                                serviceVersion = BuildConfig.VERSION_NAME,
                                serviceCommit = BuildConfig.COMMIT_HASH,
                                projectId = "83955172",
                                projectName = "XposedSmsCode",
                                environment = if (BuildConfig.DEBUG) "debug" else if (BuildConfig.IS_CI_BUILD) "ci" else "release",
                                deviceAttributes =
                                    mapOf(
                                        "device.manufacturer" to Build.MANUFACTURER,
                                        "device.model" to Build.MODEL,
                                        "os.name" to "android",
                                        "os.version" to Build.VERSION.RELEASE,
                                        "os.api_level" to Build.VERSION.SDK_INT.toString(),
                                    ),
                            ),
                        )
                    }
                } else null,
            ),
            layout = RuntimeLogDiagnosticsLayout(
                shareEntryMode = RuntimeLogShareEntryMode.SEPARATE_ITEM,
                itemOrder = if (allowsLogExport) {
                    listOf(
                        RuntimeLogDiagnosticsItem.SHARE_LOG,
                        RuntimeLogDiagnosticsItem.RETENTION,
                        RuntimeLogDiagnosticsItem.CLEAR_LOG,
                        RuntimeLogDiagnosticsItem.ANALYTICS,
                    )
                } else {
                    listOf(RuntimeLogDiagnosticsItem.ANALYTICS)
                },
            ),
            enabled = allowsLogExport,
            showDetailIcons = false,
        )
        AppArrowItem(
            title = stringResource(id = UiKitR.string.pref_privacy_policy_title),
            summary = "",
        ) {
            BrowserUtils.openWebPage(
                context,
                Const.PRIVACY_POLICY_URL,
                R.string.browser_install_or_enable_prompt,
            )
        }
    }
}

/**
 * Backup & restore page. Six-directives shape: only the backup/restore card - each row opens a
 * source chooser (local file vs WebDAV cloud), the cloud restore list became a picker dialog and
 * a not-yet-configured cloud option opens the WebDAV configuration dialog. The cloud dialogs are
 * hosted by [CloudBackupDialogHost]. Detail-page rows carry no icons; only the home row does.
 */
@Composable
internal fun SettingsBackupRestoreDetailSection(state: SettingsBodyState) {
    var showBackupDialog by state.showBackupDialog
    val backupAccess = state.backupAccess
    val restoreLauncher = state.restoreLauncher
    val context = state.context
    val cloudBackupViewModel: CloudBackupShellViewModel = koinViewModel()
    val cloudState by cloudBackupViewModel.uiState.collectAsStateWithLifecycle()
    var backupChoiceOpen by remember { mutableStateOf(false) }
    var restoreChoiceOpen by remember { mutableStateOf(false) }
    var webDavDialogOpen by remember { mutableStateOf(false) }
    var restorePickerOpen by remember { mutableStateOf(false) }
    SectionCard {
        AppArrowItem(
            title = stringResource(id = UiKitR.string.pref_backup_title),
            summary = stringResource(id = R.string.local_backup_summary),
        ) { backupChoiceOpen = true }
        AppArrowItem(
            title = stringResource(id = UiKitR.string.pref_restore_title),
            summary = stringResource(id = R.string.local_restore_summary),
        ) { restoreChoiceOpen = true }
    }
    if (backupChoiceOpen) {
        BackupChoiceDialog(
            title = stringResource(id = BackupUiKitR.string.uikit_backup_choice_backup_title),
            options = listOf(
                BackupChoiceOption(
                    label = stringResource(id = BackupUiKitR.string.uikit_backup_choice_local_backup),
                ) {
                    backupChoiceOpen = false
                    showBackupDialog = true
                },
                BackupChoiceOption(
                    label = stringResource(id = BackupUiKitR.string.uikit_backup_choice_cloud_backup),
                ) {
                    backupChoiceOpen = false
                    if (cloudState.selectedProviderReady) {
                        cloudBackupViewModel.actions.onUploadNow()
                    } else {
                        webDavDialogOpen = true
                    }
                },
            ),
            onDismiss = { backupChoiceOpen = false },
        )
    }
    if (restoreChoiceOpen) {
        BackupChoiceDialog(
            title = stringResource(id = BackupUiKitR.string.uikit_backup_choice_restore_title),
            options = listOf(
                BackupChoiceOption(
                    label = stringResource(id = BackupUiKitR.string.uikit_backup_choice_local_restore),
                ) {
                    restoreChoiceOpen = false
                    restoreLauncher.launch(backupAccess.getImportRuleListSAFIntent(context))
                },
                BackupChoiceOption(
                    label = stringResource(id = BackupUiKitR.string.uikit_backup_choice_cloud_restore),
                ) {
                    restoreChoiceOpen = false
                    if (cloudState.selectedProviderReady) {
                        cloudBackupViewModel.actions.onRefreshBackups()
                        restorePickerOpen = true
                    } else {
                        webDavDialogOpen = true
                    }
                },
            ),
            onDismiss = { restoreChoiceOpen = false },
        )
    }
    CloudBackupDialogHost(
        viewModel = cloudBackupViewModel,
        webDavDialogOpen = webDavDialogOpen,
        onWebDavDialogOpenChange = { webDavDialogOpen = it },
        restorePickerOpen = restorePickerOpen,
        onRestorePickerOpenChange = { restorePickerOpen = it },
    )
}

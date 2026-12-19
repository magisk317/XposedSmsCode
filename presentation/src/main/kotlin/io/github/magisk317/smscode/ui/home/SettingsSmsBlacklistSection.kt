package io.github.magisk317.smscode.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.magisk317.smscode.common.constant.PrefConst
import io.github.magisk317.smscode.common.utils.HookPreferenceMirror
import io.github.magisk317.smscode.presentation.R
import io.github.magisk317.smscode.runtime.common.prefs.AppPreferencesDataStore
import io.github.magisk317.uikit.foundation.LocalSnackbarHostState
import io.github.magisk317.uikit.preference.AppArrowItem
import io.github.magisk317.uikit.preference.TextInputDialog
import kotlinx.coroutines.launch

/**
 * SMS blacklist settings: the enforcement toggle, the four pattern fields, the
 * per-hit actions and the entry into the intercept-record log. The pattern
 * prefs have no legacy XML screen - these items are their only writers, and
 * the hook side reads them straight from the DataStore mirror.
 */
@Composable
internal fun SettingsSmsBlacklistSection(state: SettingsBodyState) {
    var expandSmsBlacklist by state.expandSmsBlacklist
    val accordionMode = state.accordionMode
    val settingsViewModel = state.settingsViewModel
    val markPrefsSaved = state.markPrefsSaved
    val blacklistEnabled = rememberPrefBoolean(PrefConst.KEY_ENABLE_SMS_BLACKLIST, false)
    ExpandableSettingsSection(
        title = stringResource(id = R.string.pref_sms_blacklist_title),
        summary = stringResource(id = R.string.pref_enable_sms_blacklist_summary),
        expanded = expandSmsBlacklist,
        onExpandedChange = { expandSmsBlacklist = !expandSmsBlacklist },
        accordionMode = accordionMode.value,
    ) {
        SwitchItem(
            title = stringResource(id = R.string.pref_enable_sms_blacklist_title),
            summary = stringResource(id = R.string.pref_enable_sms_blacklist_summary),
            key = PrefConst.KEY_ENABLE_SMS_BLACKLIST,
            defaultValue = false,
            stateOverride = blacklistEnabled,
            onSaved = markPrefsSaved,
        )
        if (blacklistEnabled.value) {
            BlacklistTextPrefItem(
                title = stringResource(id = R.string.pref_sms_blacklist_numbers_title),
                key = PrefConst.KEY_SMS_BLACKLIST_NUMBERS,
                hint = stringResource(id = R.string.pref_sms_blacklist_numbers_summary),
            )
            BlacklistTextPrefItem(
                title = stringResource(id = R.string.pref_sms_blacklist_prefixes_title),
                key = PrefConst.KEY_SMS_BLACKLIST_PREFIXES,
                hint = stringResource(id = R.string.pref_sms_blacklist_prefixes_summary),
            )
            BlacklistTextPrefItem(
                title = stringResource(id = R.string.pref_sms_blacklist_regex_title),
                key = PrefConst.KEY_SMS_BLACKLIST_REGEX,
                hint = stringResource(id = R.string.pref_sms_blacklist_regex_hint),
            )
            BlacklistTextPrefItem(
                title = stringResource(id = R.string.pref_sms_blacklist_content_title),
                key = PrefConst.KEY_SMS_BLACKLIST_CONTENT,
                hint = stringResource(id = R.string.pref_sms_blacklist_content_summary),
            )
            SwitchItem(
                title = stringResource(id = R.string.pref_sms_blacklist_action_delete_title),
                summary = stringResource(id = R.string.pref_sms_blacklist_action_delete_summary),
                key = PrefConst.KEY_SMS_BLACKLIST_ACTION_DELETE,
                defaultValue = false,
                onSaved = markPrefsSaved,
            )
            SwitchItem(
                title = stringResource(id = R.string.pref_sms_blacklist_action_block_title),
                summary = stringResource(id = R.string.pref_sms_blacklist_action_block_summary),
                key = PrefConst.KEY_SMS_BLACKLIST_ACTION_BLOCK,
                defaultValue = false,
                onSaved = markPrefsSaved,
            )
            AppArrowItem(
                title = stringResource(id = R.string.sms_blacklist_hit_list_title),
                summary = stringResource(id = R.string.sms_blacklist_hit_entry_summary),
            ) {
                settingsViewModel.openBlacklistHits()
            }
        }
    }
}

@Composable
private fun BlacklistTextPrefItem(
    title: String,
    key: String,
    hint: String,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = LocalSnackbarHostState.current
    var value by remember { mutableStateOf("") }
    var showDialog by remember { mutableStateOf(false) }
    LaunchedEffect(context, key) {
        value = AppPreferencesDataStore.getString(context, key, "")
    }
    AppArrowItem(
        title = title,
        summary = value.ifBlank { hint },
    ) { showDialog = true }
    if (showDialog) {
        TextInputDialog(
            title = title,
            initialValue = value,
            selectAllOnOpen = true,
            onDismiss = { showDialog = false },
        ) { entered ->
            value = entered
            scope.launch {
                AppPreferencesDataStore.setString(context, key, entered)
                HookPreferenceMirror.publish(context)
                snackbarHostState.showSnackbar(context.getString(R.string.pref_sync_toast))
            }
            showDialog = false
        }
    }
}

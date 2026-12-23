@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@file:Suppress("LocalContextGetResourceValueCall")

package io.github.magisk317.smscode.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.magisk317.smscode.common.constant.PrefConst
import io.github.magisk317.smscode.common.utils.HookPreferenceMirror
import io.github.magisk317.smscode.presentation.R
import io.github.magisk317.smscode.runtime.common.prefs.AppPreferencesDataStore
import io.github.magisk317.uikit.R as UiKitR
import io.github.magisk317.uikit.preference.AppArrowItem
import io.github.magisk317.uikit.preference.SectionCard
import io.github.magisk317.smscode.ui.nav.AppDestinations
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.BackupData
import top.yukonga.miuix.kmp.icon.symbol.Desktop
import top.yukonga.miuix.kmp.icon.symbol.Filter
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Keyboard
import top.yukonga.miuix.kmp.icon.symbol.MagicClone
import top.yukonga.miuix.kmp.icon.symbol.Messages
import top.yukonga.miuix.kmp.icon.symbol.Theme

/**
 * Settings home: three static grouped cards, entries first. Every switch-heavy card moved to
 * its own detail page (recognition, intercept, auto-input, experimental, about & updates);
 * the module master switch lives on the recognition page, the page whose behaviour it gates.
 * Backup, restore and the cloud entry live behind one row on their own detail page.
 */
@Composable
internal fun SettingsGeneralSection(state: SettingsBodyState) {
    val launcherIconVisible = state.launcherIconVisible
    val settingsViewModel = state.settingsViewModel
    val snackbarHostState = state.snackbarHostState
    val markPrefsSaved = state.markPrefsSaved
    val scope = state.scope
    val context = state.context
    SectionCard {
        val navigateToThemeSettings = LocalThemeSettingsNavigation.current
        AppArrowItem(
            title = stringResource(id = R.string.pref_theme_details_title),
            summary = stringResource(id = R.string.pref_theme_details_summary),
            miuixIcon = MiuixIcons.Symbol.Theme,
            onClick = { navigateToThemeSettings?.invoke() },
        )
        SwitchItem(
            title = stringResource(id = UiKitR.string.pref_show_launcher_icon_title),
            summary = stringResource(id = UiKitR.string.pref_show_launcher_icon_summary),
            key = PrefConst.KEY_SHOW_LAUNCHER_ICON,
            defaultValue = true,
            miuixIcon = MiuixIcons.Symbol.Desktop,
            stateOverride = launcherIconVisible,
            onToggle = { visible ->
                val success = settingsViewModel.setLauncherIconVisible(visible)
                if (!success) {
                    launcherIconVisible.value = !visible
                    scope.launch {
                        AppPreferencesDataStore.setBoolean(
                            context,
                            PrefConst.KEY_SHOW_LAUNCHER_ICON,
                            !visible,
                        )
                        HookPreferenceMirror.publish(context)
                    }
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            context.getString(UiKitR.string.pref_show_launcher_icon_failed),
                        )
                    }
                }
            },
            onSaved = markPrefsSaved,
        )
    }
}

@Composable
internal fun SettingsFeaturesSection(state: SettingsBodyState) {
    val navigateDetail = LocalSettingsDetailNavigation.current
    SectionCard {
        AppArrowItem(
            title = stringResource(id = R.string.page_settings_sms_recognition_title),
            summary = stringResource(id = R.string.page_settings_sms_recognition_summary),
            miuixIcon = MiuixIcons.Symbol.Messages,
        ) { navigateDetail?.invoke(AppDestinations.SMS_RECOGNITION) }
        AppArrowItem(
            title = stringResource(id = R.string.page_settings_sms_intercept_title),
            summary = stringResource(id = R.string.page_settings_sms_intercept_summary),
            miuixIcon = MiuixIcons.Symbol.Filter,
        ) { navigateDetail?.invoke(AppDestinations.SMS_INTERCEPT) }
        AppArrowItem(
            title = stringResource(id = R.string.page_settings_auto_input_title),
            summary = stringResource(id = R.string.page_settings_auto_input_summary),
            miuixIcon = MiuixIcons.Symbol.Keyboard,
        ) { navigateDetail?.invoke(AppDestinations.AUTO_INPUT) }
        AppArrowItem(
            title = stringResource(id = R.string.page_settings_experimental_title),
            summary = stringResource(id = R.string.page_settings_experimental_summary),
            miuixIcon = MiuixIcons.Symbol.MagicClone,
        ) { navigateDetail?.invoke(AppDestinations.EXPERIMENTAL) }
    }
}

@Composable
internal fun SettingsAboutUpdatesSection(state: SettingsBodyState) {
    val navigateDetail = LocalSettingsDetailNavigation.current
    SectionCard {
        AppArrowItem(
            title = stringResource(id = R.string.page_settings_backup_restore_title),
            summary = stringResource(id = R.string.page_settings_backup_restore_summary),
            miuixIcon = MiuixIcons.Symbol.BackupData,
        ) { navigateDetail?.invoke(AppDestinations.BACKUP_RESTORE) }
        AppArrowItem(
            title = stringResource(id = R.string.page_settings_diagnostics_title),
            summary = stringResource(id = R.string.page_settings_about_updates_summary),
            miuixIcon = MiuixIcons.Symbol.Info,
        ) { navigateDetail?.invoke(AppDestinations.ABOUT_UPDATES) }
    }
}

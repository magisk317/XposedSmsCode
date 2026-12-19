package io.github.magisk317.smscode.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import io.github.magisk317.smscode.ui.home.AppConfigScreen
import io.github.magisk317.smscode.ui.home.AppConfigViewModel
import io.github.magisk317.smscode.ui.home.CloudBackupSettingsScreen
import io.github.magisk317.smscode.ui.home.CloudBackupShellViewModel
import io.github.magisk317.smscode.ui.home.SettingsViewModel
import io.github.magisk317.smscode.ui.record.BlacklistHitListScreen
import io.github.magisk317.smscode.ui.smscoderule.SmsCodeRuleEditorScreen
import io.github.magisk317.smscode.ui.smscoderule.SmsCodeRuleListScreen
import io.github.magisk317.smscode.ui.smscoderule.SmsCodeRuleSourceSettingsScreen
import io.github.magisk317.smscode.ui.theme.ThemeSettingsPage
import io.github.magisk317.uikit.scroll.ScrollChromeState
import io.github.magisk317.uikit.surface.navigation.AppDestination

/**
 * Host-owned detail routes. Top-level tab routes stay empty graph bridges owned by the pager,
 * so only detail destinations are listed here.
 */
internal val smsCodeDetailDestinations = listOf(
    AppDestination(AppDestinations.APP_CONFIG),
    AppDestination(AppDestinations.SMS_CODE_RULES),
    AppDestination(AppDestinations.BLACKLIST_HITS),
    AppDestination(
        AppDestinations.SMS_CODE_RULE_EDITOR_PATTERN,
        listOf(NavigationArguments.ruleIdArgument),
    ),
    AppDestination(AppDestinations.SMS_CODE_RULE_SOURCE),
    AppDestination(AppDestinations.THEME_SETTINGS),
    AppDestination(AppDestinations.CLOUD_BACKUP),
)

/** Dispatches one retained back-stack entry to its detail screen. */
@Composable
internal fun SmsCodeDetailPage(
    entry: NavBackStackEntry,
    navController: NavHostController,
    appConfigViewModel: AppConfigViewModel,
    appBlockRefreshTrigger: Int,
    scrollChromeState: ScrollChromeState?,
    themeViewModel: SettingsViewModel,
    cloudBackupViewModel: CloudBackupShellViewModel,
    onPageDataReady: (Boolean) -> Unit,
) {
    val currentEntry by navController.currentBackStackEntryAsState()
    val isActive = currentEntry === entry
    val onBack: () -> Unit = {
        // A detail can finish loading while its exit transition is still running; only pop
        // while this entry is still the top of the stack.
        if (navController.currentBackStackEntry === entry) navController.popBackStack()
    }

    when (entry.destination.route) {
        AppDestinations.APP_CONFIG -> AppConfigScreen(
            onBack = onBack,
            refreshTrigger = appBlockRefreshTrigger,
            viewModel = appConfigViewModel,
            scrollChromeState = scrollChromeState,
            isActive = isActive,
            onPageDataReady = onPageDataReady,
        )
        AppDestinations.SMS_CODE_RULES -> SmsCodeRuleListScreen(
            onBack = onBack,
            onAddClick = { navController.navigateDetail(AppDestinations.smsCodeRuleEditor(0L)) },
            onEditClick = { id -> navController.navigateDetail(AppDestinations.smsCodeRuleEditor(id)) },
            onSourceSettingsClick = { navController.navigateDetail(AppDestinations.SMS_CODE_RULE_SOURCE) },
        )
        AppDestinations.BLACKLIST_HITS -> BlacklistHitListScreen(onBack = onBack)
        AppDestinations.SMS_CODE_RULE_EDITOR_PATTERN -> SmsCodeRuleEditorScreen(
            ruleId = entry.arguments?.getLong(AppDestinations.SMS_CODE_RULE_EDITOR_ARG) ?: 0L,
            onBack = onBack,
        )
        AppDestinations.SMS_CODE_RULE_SOURCE -> SmsCodeRuleSourceSettingsScreen(onBack = onBack)
        AppDestinations.THEME_SETTINGS -> ThemeSettingsPage(viewModel = themeViewModel, onBack = onBack)
        AppDestinations.CLOUD_BACKUP ->
            CloudBackupSettingsScreen(viewModel = cloudBackupViewModel, onBack = onBack)
    }
}
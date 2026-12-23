package io.github.magisk317.smscode.ui.nav

import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.navArgument

/**
 * 统一路由定义与构造器。
 *
 * The kit AppNavHost builds its graph from string patterns, so every destination is exposed as a
 * route constant; parameterized destinations add a pattern plus a typed builder so call sites
 * never hand-assemble route strings.
 */
object AppDestinations {
    /** Top-level tab: overview home. */
    const val OVERVIEW = "overview"

    /** Top-level tab: app block management. */
    const val APP_BLOCK = "app_block"

    /** Top-level tab: SMS code records. */
    const val RECORDS = "records"

    /** Top-level tab: settings. */
    const val SETTINGS = "settings"

    /** Detail: standalone app configuration entry pushed from the overview page. */
    const val APP_CONFIG = "app_config"

    /** Detail: SMS code rule list. */
    const val SMS_CODE_RULES = "sms_code_rules"

    /** Detail: intercept log of blacklist enforcement hits. */
    const val BLACKLIST_HITS = "blacklist_hits"

    /** Detail: one SMS code rule editor; id 0 creates a new rule. */
    const val SMS_CODE_RULE_EDITOR_ARG = "id"
    const val SMS_CODE_RULE_EDITOR = "sms_code_rule_editor"
    const val SMS_CODE_RULE_EDITOR_PATTERN = "$SMS_CODE_RULE_EDITOR/{$SMS_CODE_RULE_EDITOR_ARG}"

    fun smsCodeRuleEditor(id: Long): String = "$SMS_CODE_RULE_EDITOR/$id"

    /** Detail: rule URL source settings. */
    const val SMS_CODE_RULE_SOURCE = "sms_code_rule_source"

    /** Detail: theme settings. */
    const val THEME_SETTINGS = "theme_settings"

    /** Detail: SMS recognition (code parsing, SIM notes, notification behaviour). */
    const val SMS_RECOGNITION = "sms_recognition"

    /** Detail: blacklist interception rules and the hit log entry. */
    const val SMS_INTERCEPT = "sms_intercept"

    /** Detail: accessibility auto-input behaviour. */
    const val AUTO_INPUT = "auto_input"

    /** Detail: experimental risk switches. */
    const val EXPERIMENTAL = "experimental"

    /** Detail: about & updates (update channel, runtime logs, privacy). */
    const val ABOUT_UPDATES = "about_updates"

    /** Detail: local backup, restore and the cloud-backup entry behind one home row. */
    const val BACKUP_RESTORE = "backup_restore"
}

/** Navigation argument definitions for the parameterized destinations above. */
object NavigationArguments {
    val ruleIdArgument = navArgument(AppDestinations.SMS_CODE_RULE_EDITOR_ARG) {
        type = NavType.LongType
    }
}

/**
 * Navigates between top-level destinations using one canonical policy: popping to the graph
 * start removes any deep-route branch before adding the target. Together with singleTop this
 * leaves at most one entry per tab while preserving saved state for revisited tabs.
 */
fun NavController.navigateTopLevel(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

/** Navigates to a detail destination without changing the top-level back-stack policy. */
fun NavController.navigateDetail(route: String) {
    navigate(route) {
        launchSingleTop = true
    }
}
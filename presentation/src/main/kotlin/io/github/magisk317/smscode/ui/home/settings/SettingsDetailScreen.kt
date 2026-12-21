package io.github.magisk317.smscode.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.magisk317.uikit.common.AppSnackbarHost
import io.github.magisk317.uikit.common.AppSnackbarHostState
import io.github.magisk317.uikit.foundation.LocalSnackbarHostState

/**
 * Which slice of the settings surface a [ComposeSettingsScreenBody] renders. The settings home
 * shows the three menu cards; every other mode is one detail page with its own section list.
 * Rows share the one body state (dialogs, launchers and persistence) no matter which page
 * renders them.
 */
enum class SettingsPageMode {
    Home,
    Recognition,
    Intercept,
    AutoInput,
    Experimental,
    AboutUpdates,
    BackupRestore,
}

internal data class SettingsDetailPageRuntime(
    val pageMode: SettingsPageMode = SettingsPageMode.Home,
)

internal val LocalSettingsDetailPageRuntime = staticCompositionLocalOf { SettingsDetailPageRuntime() }

/**
 * Menu-based settings detail page: a dual-track scaffold hosting one body slice. The page
 * chrome (title, back, glass) comes from the shared page scaffolds; only the section list
 * differs per [mode]. The page also owns the snackbar host the embedded cloud panel reports
 * its one-shot results through.
 */
@Composable
fun SettingsDetailScreen(
    mode: SettingsPageMode,
    title: String,
    viewModel: SettingsViewModel?,
    onBack: () -> Unit,
) {
    val snackbarHostState = remember { AppSnackbarHostState() }
    CompositionLocalProvider(
        LocalSettingsDetailPageRuntime provides SettingsDetailPageRuntime(pageMode = mode),
        LocalSnackbarHostState provides snackbarHostState,
    ) {
        when (io.github.magisk317.uikit.theme.currentUiKitStyle()) {
            io.github.magisk317.uikit.theme.UiKitStyle.Miuix ->
                SettingsDetailScreenMiuix(
                    title = title,
                    viewModel = viewModel,
                    onBack = onBack,
                    snackbarHostState = snackbarHostState,
                )

            io.github.magisk317.uikit.theme.UiKitStyle.Expressive ->
                SettingsDetailScreenMaterial(
                    title = title,
                    viewModel = viewModel,
                    onBack = onBack,
                    snackbarHostState = snackbarHostState,
                )
        }
    }
}

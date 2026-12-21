package io.github.magisk317.smscode.ui.home

import androidx.compose.runtime.Composable
import io.github.magisk317.uikit.common.AppSnackbarHost
import io.github.magisk317.uikit.common.AppSnackbarHostState
import io.github.magisk317.uikit.surface.PageScaffoldExpressive
import io.github.magisk317.uikit.surface.PageTitleMode

/** Expressive settings detail page using the shared secondary-page scaffold contract. */
@Composable
internal fun SettingsDetailScreenMaterial(
    title: String,
    viewModel: SettingsViewModel?,
    onBack: () -> Unit,
    snackbarHostState: AppSnackbarHostState,
) {
    val pageMode = LocalSettingsDetailPageRuntime.current.pageMode
    PageScaffoldExpressive(
        title = title,
        onBack = onBack,
        titleMode = PageTitleMode.Collapsing,
        snackbarHost = { AppSnackbarHost(hostState = snackbarHostState) },
    ) { listPadding, scrollModifier ->
        ComposeSettingsScreenBody(
            viewModel = viewModel,
            pageMode = pageMode,
            listPadding = listPadding,
            scrollModifier = scrollModifier,
        )
    }
}

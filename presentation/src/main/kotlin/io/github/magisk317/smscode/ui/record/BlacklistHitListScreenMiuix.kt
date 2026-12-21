package io.github.magisk317.smscode.ui.record

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.magisk317.smscode.presentation.R
import io.github.magisk317.uikit.surface.DoubleTapToTopOverlay
import io.github.magisk317.uikit.surface.PageScaffoldMiuix
import io.github.magisk317.uikit.surface.ScrollToTopFAB
import io.github.magisk317.uikit.surface.UiKitGlassTopBarScope
import kotlinx.coroutines.launch

/**
 * Miuix chrome for [BlacklistHitListScreen]: the kit miuix page scaffold with
 * the F7 quick return-to-top affordances, mirroring
 * [BlacklistHitListScreenMaterial] one-for-one.
 */
@Composable
internal fun BlacklistHitListScreenMiuix(
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    pageGlass: UiKitGlassTopBarScope? = null,
    anchorMenuPopup: (@Composable BoxScope.() -> Unit)? = null,
    snackbarHost: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    listState: LazyListState,
    body: @Composable (PaddingValues, Modifier) -> Unit,
) {
    val scrollScope = rememberCoroutineScope()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(modifier = Modifier.fillMaxSize()) {
        PageScaffoldMiuix(
            title = stringResource(id = R.string.sms_blacklist_hit_list_title),
            onBack = onBack,
            actions = actions,
            snackbarHost = snackbarHost,
            floatingActionButton = floatingActionButton,
            pageGlass = pageGlass,
            content = body,
        )
        DoubleTapToTopOverlay(
            onDoubleTap = {
                scrollScope.launch { listState.animateScrollToItem(0) }
            },
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 72.dp, top = statusBarTop, end = 112.dp)
                .fillMaxWidth()
                .height(64.dp),
        )
        ScrollToTopFAB(listState = listState)
        // miuix contract: the anchored menu panel composes in the page's root
        // Box, the same BoxScope that hosts the top-bar trigger button; the
        // popup lambda is built by the caller.
        if (anchorMenuPopup != null) {
            anchorMenuPopup()
        }
    }
}

package io.github.magisk317.smscode.ui.nav

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal enum class MainTopLevelPage(val index: Int, val route: String) {
    OVERVIEW(0, AppDestinations.OVERVIEW),
    APP_BLOCK(1, AppDestinations.APP_BLOCK),
    RECORDS(2, AppDestinations.RECORDS),
    SETTINGS(3, AppDestinations.SETTINGS),
    ;

    companion object {
        /** Resolves a top-level or deep route to the pager page that owns its navigation branch. */
        fun fromRoute(route: String?): MainTopLevelPage? = when {
            route == AppDestinations.OVERVIEW -> OVERVIEW
            route == AppDestinations.APP_BLOCK ||
                route == AppDestinations.APP_CONFIG -> APP_BLOCK
            route == AppDestinations.RECORDS -> RECORDS
            route == AppDestinations.SETTINGS ||
                route == AppDestinations.SMS_CODE_RULES ||
                route == AppDestinations.SMS_CODE_RULE_EDITOR_PATTERN ||
                route == AppDestinations.SMS_CODE_RULE_SOURCE ||
                route == AppDestinations.BLACKLIST_HITS ||
                route == AppDestinations.THEME_SETTINGS ||
                route == AppDestinations.SMS_RECOGNITION ||
                route == AppDestinations.SMS_INTERCEPT ||
                route == AppDestinations.AUTO_INPUT ||
                route == AppDestinations.EXPERIMENTAL ||
                route == AppDestinations.ABOUT_UPDATES ||
                route == AppDestinations.BACKUP_RESTORE -> SETTINGS
            else -> null
        }
    }
}

/**
 * Reconciles route state into pager state without allowing the reverse pager-to-route bridge to
 * pull an in-flight route restoration back to the pager's previous page. Ported from the MiPush
 * manager: only an effective top-level page change can produce a pager command, and a tab tap
 * registers its intent first so a route lookup still reading the page the user is leaving is
 * recognized as stale instead of being replayed as a backward bounce.
 */
internal class MainRoutePagerSynchronizer {
    private var lastEffectivePage: MainTopLevelPage? = null

    /**
     * Top-level page a tab tap asked for, until the route controller catches up with it. While
     * this is set, a route -> pager lookup that points at any other page is still reading the
     * route the user just left, so it is a stale lookup and not a real back navigation.
     */
    private var pendingUserIntent: MainTopLevelPage? = null

    /**
     * Returns the pager target for a new route, or null when no pager synchronization is needed.
     * The effective route is remembered only after it can be handled, so a route change that
     * arrives during an existing pager animation is retried when that animation settles.
     */
    fun targetPageFor(
        routePage: MainTopLevelPage?,
        currentPage: Int,
        isNavigating: Boolean,
    ): Int? {
        routePage ?: return null

        // Evaluated before the animation guard on purpose: with navigation issued on the tap the
        // route normally catches up while the animation is still running, and an intent that only
        // released on a settled lookup would stay armed until some unrelated change re-ran the
        // caller's effect. Releasing early is safe because the guard below still suppresses any
        // pager command for this pass.
        val pending = pendingUserIntent
        if (pending != null) {
            if (routePage != pending) return null
            pendingUserIntent = null
            lastEffectivePage = pending
            return null
        }

        if (isNavigating) return null
        if (routePage == lastEffectivePage) return null
        lastEffectivePage = routePage
        if (routePage.index == currentPage) return null
        return routePage.index
    }

    /**
     * Called by a tab tap, before the pager starts moving. Records the tapped page as a user
     * intent so a route -> pager lookup that still reads the previous route cannot produce the
     * backward bounce this class documents as its reason to exist.
     */
    fun notifyUserIntent(page: MainTopLevelPage) {
        pendingUserIntent = page
        lastEffectivePage = page
    }

    /** Keeps [lastEffectivePage] in sync with the position route-driven motion moves to. */
    fun notifyTargetPage(page: MainTopLevelPage) {
        lastEffectivePage = page
    }

    /** True only after restored route state and pager state have converged on the same page. */
    fun isReconciled(
        routePage: MainTopLevelPage?,
        currentPage: Int,
        isNavigating: Boolean,
    ): Boolean {
        if (isNavigating) return false
        return routePage?.index == currentPage
    }
}

/** Pager-derived lifecycle state for one retained top-level page. */
internal data class MainPagerPageState(
    val page: Int,
    val settledPage: Int,
    val hasActivated: Boolean = false,
) {
    /** User interaction and one-shot refresh work belong exclusively to the settled page. */
    val isActive: Boolean = page == settledPage

    /** Data subscriptions stay warm after the page has settled once. */
    val isDataActive: Boolean = isActive || hasActivated

    /**
     * Chrome ownership follows the settled page, not the animating page. During a tab
     * transition this stays stable at the old value until the animation completes, which
     * eliminates per-frame recomposition of all pages' scroll-chrome state.
     */
    val ownsSharedChrome: Boolean = page == settledPage
}

/** Latches page activation without making pager motion itself observable or stateful. */
internal class MainPagerActivationTracker(private val pageCount: Int) {
    private val activatedPages = BooleanArray(pageCount.coerceAtLeast(0))

    fun observe(page: Int, isActive: Boolean): Boolean {
        if (page !in activatedPages.indices) return false
        if (isActive) activatedPages[page] = true
        return activatedPages[page]
    }
}

/**
 * Arbitrates horizontal gestures started by the records page. The page reports gesture ownership
 * through [onRecordSwipeGestureActiveChanged]; while held, the parent pager stops accepting user
 * drags. Programmatic tab navigation remains available.
 */
@Stable
internal class RecordSwipeGestureArbitrator {
    var isRecordSwipeGestureActive by mutableStateOf(false)
        private set

    val pagerUserScrollEnabled: Boolean
        get() = !isRecordSwipeGestureActive

    fun onRecordSwipeGestureActiveChanged(active: Boolean) {
        isRecordSwipeGestureActive = active
    }

    fun release() {
        isRecordSwipeGestureActive = false
    }
}

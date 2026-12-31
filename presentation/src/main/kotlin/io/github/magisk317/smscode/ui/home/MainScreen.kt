package io.github.magisk317.smscode.ui.home

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Cottage
import androidx.compose.material.icons.rounded.Settings
import io.github.magisk317.uikit.surface.AppIcon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import io.github.magisk317.smscode.presentation.R
import io.github.magisk317.smscode.ui.nav.AppDestinations
import io.github.magisk317.smscode.ui.nav.MainPagerPageState
import io.github.magisk317.smscode.ui.nav.MainPagerActivationTracker
import io.github.magisk317.smscode.ui.nav.MainRoutePagerSynchronizer
import io.github.magisk317.smscode.ui.nav.MainTopLevelPage
import io.github.magisk317.smscode.ui.nav.RecordSwipeGestureArbitrator
import io.github.magisk317.smscode.ui.nav.SmsCodeDetailPage
import io.github.magisk317.smscode.ui.nav.navigateDetail
import io.github.magisk317.smscode.ui.nav.navigateTopLevel
import io.github.magisk317.smscode.ui.nav.smsCodeDetailDestinations
import io.github.magisk317.smscode.ui.record.CodeRecordScreen
import io.github.magisk317.uikit.pager.rememberMainPagerState
import io.github.magisk317.uikit.surface.MainTabSpec
import io.github.magisk317.uikit.surface.PagerTabScaffold
import io.github.magisk317.uikit.surface.navigation.AppNavHost
import io.github.magisk317.uikit.surface.rememberIsCompactWidth
import io.github.magisk317.uikit.surface.rememberMainChromeController
import io.github.magisk317.uikit.theme.UiKitStyle
import io.github.magisk317.uikit.theme.currentUiKitStyle
import org.koin.compose.viewmodel.koinViewModel
import timber.log.Timber

private const val MAIN_PAGE_COUNT = 4
private const val RECORDS_PAGE_INDEX = 2

/** Tag for tab/pager synchronization diagnostics (mirrors the MiPush manager). */
private const val NAV_DIAG_TAG = "NavDiag"

private fun shouldShowCompactBottomBar(route: String?, tabRoutes: List<String>): Boolean =
    route == null || route in tabRoutes

@Composable
@Suppress("CyclomaticComplexMethod", "LongMethod")
fun MainScreen(
    navController: NavHostController,
    initialTab: String? = null,
    onInitialTabConsumed: (() -> Unit)? = null,
    onBottomOverlayPaddingChanged: (Dp) -> Unit = {},
) {
    val appConfigViewModel: AppConfigViewModel = koinViewModel()
    val themeViewModel: SettingsViewModel = koinViewModel()
    val chromeThemeState by themeViewModel.themeState.collectAsStateWithLifecycle()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    // When a style change remounts the pager, the controller already has a destination before
    // currentBackStackEntryAsState emits its first value.
    val currentRouteKey = navBackStackEntry?.destination?.route ?: navController.currentDestination?.route

    val miuix = currentUiKitStyle() == UiKitStyle.Miuix
    val tabs = listOf(
        MainTabSpec(
            stringResource(R.string.tab_overview),
            if (miuix) Icons.Rounded.Cottage else Icons.Default.Home,
        ),
        MainTabSpec(
            stringResource(R.string.tab_blacklist),
            if (miuix) Icons.Rounded.Apps else Icons.Default.Widgets,
        ),
        MainTabSpec(
            stringResource(R.string.tab_records),
            if (miuix) Icons.AutoMirrored.Rounded.Article else Icons.Default.History,
        ),
        MainTabSpec(
            stringResource(R.string.tab_settings),
            if (miuix) Icons.Rounded.Settings else Icons.Default.Settings,
        ),
    )
    val tabRoutes = remember { MainTopLevelPage.entries.map { it.route } }

    val isCompact = rememberIsCompactWidth()
    var appBlockRefreshTrigger by remember { mutableIntStateOf(0) }
    var recordsRefreshTrigger by remember { mutableIntStateOf(0) }
    var settingsRefreshTrigger by remember { mutableIntStateOf(0) }

    fun triggerRefreshForIndex(index: Int) {
        when (index) {
            MainTopLevelPage.APP_BLOCK.index -> appBlockRefreshTrigger++
            MainTopLevelPage.RECORDS.index -> recordsRefreshTrigger++
            MainTopLevelPage.SETTINGS.index -> settingsRefreshTrigger++
        }
    }

    fun navigateToTab(index: Int) {
        val route = tabRoutes.getOrNull(index) ?: return
        navController.navigateTopLevel(route)
    }

    val initialPagerPage = MainTopLevelPage.fromRoute(initialTab)?.index
        ?: MainTopLevelPage.OVERVIEW.index
    val pagerState = rememberMainPagerState(
        pageCount = { MAIN_PAGE_COUNT },
        initialPage = initialPagerPage,
    )
    val routePagerSynchronizer = remember { MainRoutePagerSynchronizer() }
    val pageActivationTracker = remember { MainPagerActivationTracker(MAIN_PAGE_COUNT) }
    val recordSwipeGestureArbitrator = remember { RecordSwipeGestureArbitrator() }
    val onRecordSwipeGestureActiveChanged = remember(recordSwipeGestureArbitrator) {
        recordSwipeGestureArbitrator::onRecordSwipeGestureActiveChanged
    }
    var routePagerReconciled by remember { mutableStateOf(false) }
    var lastDispatchedRoute by remember { mutableStateOf<String?>(null) }
    // A detail route stacked over a tab branch (theme, backup, ...) must not let a settled-page
    // callback rewrite the route; returning from one is handled by the detail-return snap below.
    var wasDetailRoute by remember { mutableStateOf(false) }
    val navLog = remember { NavDiagnostics() }
    val isTopLevelRoute = currentRouteKey != null && currentRouteKey in tabRoutes
    val routePage = MainTopLevelPage.fromRoute(currentRouteKey)

    LaunchedEffect(initialTab) {
        when (initialTab) {
            AppDestinations.OVERVIEW -> navController.navigateTopLevel(AppDestinations.OVERVIEW)
            AppDestinations.APP_BLOCK -> navController.navigateTopLevel(AppDestinations.APP_BLOCK)
            AppDestinations.APP_CONFIG -> navController.navigateDetail(AppDestinations.APP_CONFIG)
            AppDestinations.RECORDS -> navController.navigateTopLevel(AppDestinations.RECORDS)
            AppDestinations.SETTINGS -> navController.navigateTopLevel(AppDestinations.SETTINGS)
            AppDestinations.SMS_CODE_RULES -> navController.navigateDetail(AppDestinations.SMS_CODE_RULES)
            AppDestinations.SMS_CODE_RULE_SOURCE -> navController.navigateDetail(AppDestinations.SMS_CODE_RULE_SOURCE)
            AppDestinations.BLACKLIST_HITS -> navController.navigateDetail(AppDestinations.BLACKLIST_HITS)
            else -> Unit
        }
        if (initialTab != null) {
            onInitialTabConsumed?.invoke()
        }
    }

    LaunchedEffect(pagerState.pagerState.currentPage) {
        pagerState.syncPage()
    }
    LaunchedEffect(currentRouteKey) {
        val landingPage = if (isTopLevelRoute) routePage else null
        val isDetailRoute = routePage != null && !isTopLevelRoute
        if (wasDetailRoute && !isDetailRoute && landingPage != null) {
            // Back from a detail page (theme, backup, ...): the popped route is authoritative
            // again, and the pager must be snapped there synchronously. An animated pager can
            // lag one settle behind the popped entry, and a route-only sync then leaves pager
            // and stack out of step - the tab shows one page while back exits from another.
            navLog.event(
                "detail-return snap page=${landingPage.name} current=${pagerState.pagerState.currentPage} " +
                    "settled=${pagerState.pagerState.settledPage}",
            )
            if (pagerState.pagerState.currentPage != landingPage.index) {
                pagerState.scrollToPage(landingPage.index)
            }
            routePagerSynchronizer.notifyTargetPage(landingPage)
            routePagerReconciled = true
        }
        wasDetailRoute = isDetailRoute
    }
    // The only reverse bridge from the pager to the navigation stack. Never navigate while the
    // pager is still moving: the settled page is what publishes, and only once route -> pager
    // reconciliation has observed the current route.
    LaunchedEffect(
        pagerState.pagerState.settledPage,
        isTopLevelRoute,
        routePagerReconciled,
    ) {
        if (!isTopLevelRoute) return@LaunchedEffect
        if (pagerState.isNavigating || !routePagerReconciled) return@LaunchedEffect
        if (pagerState.pagerState.isScrollInProgress) return@LaunchedEffect
        val settledPage = pagerState.pagerState.settledPage
        val current = routePage ?: return@LaunchedEffect
        if (current.index == settledPage) return@LaunchedEffect
        navLog.event(
            "settle-publish from=${current.name} to=${MainTopLevelPage.entries[settledPage].name} " +
                "current=${pagerState.pagerState.currentPage} settled=$settledPage",
        )
        routePagerReconciled = false
        navigateToTab(settledPage)
    }
    LaunchedEffect(currentRouteKey, pagerState.isNavigating) {
        if (currentRouteKey != null && currentRouteKey != lastDispatchedRoute) {
            lastDispatchedRoute = currentRouteKey
            navLog.event(
                "route current=${describeRoute(currentRouteKey)} page=${routePage?.name} " +
                    "pager=${pagerState.pagerState.settledPage} navigating=${pagerState.isNavigating}",
            )
        }
        val targetPage = routePagerSynchronizer.targetPageFor(
            routePage = routePage,
            currentPage = pagerState.pagerState.currentPage,
            isNavigating = pagerState.isNavigating,
        )
        if (targetPage != null) {
            routePagerReconciled = false
            val target = MainTopLevelPage.entries[targetPage]
            navLog.event("route-sync animateToPage target=${target.name}")
            routePagerSynchronizer.notifyTargetPage(target)
            pagerState.animateToPage(targetPage)
            navLog.event("route-sync settled actual=${pagerState.pagerState.settledPage}")
            return@LaunchedEffect
        }
        routePagerReconciled = routePagerSynchronizer.isReconciled(
            routePage = routePage,
            currentPage = pagerState.pagerState.currentPage,
            isNavigating = pagerState.isNavigating,
        )
    }
    LaunchedEffect(pagerState.pagerState.settledPage, isTopLevelRoute) {
        if (!isTopLevelRoute || pagerState.pagerState.settledPage != RECORDS_PAGE_INDEX) {
            recordSwipeGestureArbitrator.release()
        }
    }

    val compactBottomBarRouteAvailable = shouldShowCompactBottomBar(currentRouteKey, tabRoutes)
    val allowScrollChrome = when (currentRouteKey) {
        AppDestinations.APP_BLOCK,
        AppDestinations.APP_CONFIG,
        AppDestinations.RECORDS,
        -> true
        else -> false
    }
    val chromeController = rememberMainChromeController(
        isCompact = isCompact,
        compactChromeRouteAvailable = compactBottomBarRouteAvailable,
        keepVisible = !allowScrollChrome,
        allowScrollHide = allowScrollChrome,
        resetKey = if (isTopLevelRoute) "main-tabs" else currentRouteKey,
    )
    val pageScrollChromeState = chromeController.pageScrollChromeState
    val currentBottomPaddingCallback by rememberUpdatedState(onBottomOverlayPaddingChanged)
    val lastReportedBottomPadding = remember { arrayOfNulls<Dp>(1) }

    val pager: @Composable () -> Unit = {
        PagerTabScaffold(
            tabs = tabs,
            pagerState = pagerState,
            isCompact = isCompact,
            showSystemBarsScrim = false,
            chromeController = chromeController,
            floatingBottomBar = chromeThemeState.floatingBottomBar,
            bottomBarBlur = chromeThemeState.bottomBarBlur,
            bottomBarBackdrop = chromeThemeState.bottomBarBackdrop,
            onTabReselected = ::triggerRefreshForIndex,
            onTabSelected = { tapped ->
                val tappedPage = MainTopLevelPage.entries[tapped]
                navLog.event("tab-tap page=${pagerState.pagerState.currentPage}->$tapped")
                // Record the intent before anything moves, so a stale route lookup during the
                // animation cannot bounce the pager back to the page the user is leaving.
                routePagerSynchronizer.notifyUserIntent(tappedPage)
                routePagerReconciled = false
                if (currentRouteKey != tappedPage.route) {
                    navLog.event(
                        "tab-tap navigate current=${describeRoute(navController.currentDestination?.route)}" +
                            " target=${tappedPage.name}",
                    )
                    navController.navigateTopLevel(tappedPage.route)
                }
                if (pagerState.pagerState.currentPage != tapped) {
                    routePagerSynchronizer.notifyTargetPage(tappedPage)
                    pagerState.animateToPage(tapped)
                    navLog.event("tab-tap settled actual=${pagerState.pagerState.settledPage}")
                }
            },
            pagerVisible = miuix || isTopLevelRoute,
                // Only pre-compose one neighbor on each side. Pages further away wait
                // until the pager scroll brings them into range, which cuts the per-frame
                // measure/draw surface from 4 pages to 2 during tab transitions.
                beyondViewportPageCount = 1,
                userScrollEnabled = recordSwipeGestureArbitrator.pagerUserScrollEnabled,
                reserveCompactBottomBarSpace = true,
                retainPageContentAfterFirstFrame = true,
                railHeader = {
                    AppIcon(
                        imageVector = Icons.Default.Sms,
                        contentDescription = null,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                },
            ) { page, contentPadding ->
                val bottomPadding = contentPadding.calculateBottomPadding()
                LaunchedEffect(bottomPadding) {
                    if (lastReportedBottomPadding[0] != bottomPadding) {
                        lastReportedBottomPadding[0] = bottomPadding
                        currentBottomPaddingCallback(bottomPadding)
                    }
                }

                val pageState = MainPagerPageState(
                    page = page,
                    settledPage = pagerState.pagerState.settledPage,
                    hasActivated = pageActivationTracker.observe(
                        page = page,
                        isActive = page == pagerState.pagerState.settledPage,
                    ),
                )
                val activePageScrollChromeState = if (pageState.ownsSharedChrome) {
                    pageScrollChromeState
                } else {
                    null
                }
                when (page) {
                    MainTopLevelPage.OVERVIEW.index -> OverviewScreen(
                        isActive = pageState.isActive,
                        keepDataActive = pageState.isDataActive,
                    )
                    MainTopLevelPage.APP_BLOCK.index -> AppConfigScreen(
                        onBack = null,
                        refreshTrigger = appBlockRefreshTrigger,
                        viewModel = appConfigViewModel,
                        scrollChromeState = activePageScrollChromeState,
                        isActive = pageState.isActive,
                        keepDataActive = pageState.isDataActive,
                    )
                    MainTopLevelPage.RECORDS.index -> CodeRecordScreen(
                        onBack = null,
                        refreshTrigger = recordsRefreshTrigger,
                        scrollChromeState = activePageScrollChromeState,
                        bottomNavigationPadding = contentPadding.calculateBottomPadding(),
                        isActive = pageState.isActive,
                        keepDataActive = pageState.isDataActive,
                        onRecordSwipeGestureActiveChanged = onRecordSwipeGestureActiveChanged,
                    )
                    MainTopLevelPage.SETTINGS.index -> androidx.compose.runtime.CompositionLocalProvider(
                        LocalThemeSettingsNavigation provides {
                            navController.navigateDetail(AppDestinations.THEME_SETTINGS)
                        },
                        LocalSettingsDetailNavigation provides { route ->
                            navController.navigateDetail(route)
                        },
                    ) {
                        ComposeSettingsScreen(
                            onExit = { /* In tab, ignore exit */ },
                            refreshTrigger = settingsRefreshTrigger,
                            isActive = pageState.isActive,
                            keepDataActive = pageState.isDataActive,
                        )
                    }
                }
            }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        AppNavHost(
            navController = navController,
            startDestination = AppDestinations.OVERVIEW,
            tabRoutes = tabRoutes,
            destinations = smsCodeDetailDestinations,
            routeRank = { MainTopLevelPage.fromRoute(it)?.index ?: MainTopLevelPage.OVERVIEW.index },
            pager = pager,
        ) { entry ->
            SmsCodeDetailPage(
                entry = entry,
                navController = navController,
                appConfigViewModel = appConfigViewModel,
                appBlockRefreshTrigger = appBlockRefreshTrigger,
                scrollChromeState = pageScrollChromeState,
                themeViewModel = themeViewModel,
            )
        }
    }
}

/** Monotonic, tagged diagnostics for the tab/pager synchronization (mirrors the MiPush manager). */
private class NavDiagnostics {
    private var sequence = 0

    fun event(message: String) {
        Timber.tag(NAV_DIAG_TAG).d("#%d %s", sequence++, message)
    }
}

/** Renders a route for diagnostics, keeping parameterized arguments out of the log line. */
private fun describeRoute(route: String?): String = when {
    route == null -> "null"
    '/' in route -> route.substringBefore('/')
    else -> route
}

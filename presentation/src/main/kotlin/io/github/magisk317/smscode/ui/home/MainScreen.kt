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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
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
import io.github.magisk317.smscode.ui.performance.NavigationInput
import io.github.magisk317.smscode.ui.performance.NavigationTransitionStatus
import io.github.magisk317.smscode.ui.performance.NavigationTransitionToken
import io.github.magisk317.smscode.ui.performance.TopLevelNavigationPerformanceRecorder
import io.github.magisk317.smscode.ui.performance.isPageReadyForTransition
import io.github.magisk317.smscode.ui.performance.resolveNavigationInput
import io.github.magisk317.smscode.ui.performance.shouldEmitTerminalTransition
import io.github.magisk317.smscode.ui.performance.shouldStartUserSwipeTransition
import io.github.magisk317.smscode.ui.record.CodeRecordScreen
import io.github.magisk317.uikit.pager.rememberMainPagerState
import io.github.magisk317.uikit.surface.MainTabSpec
import io.github.magisk317.uikit.surface.PagerTabScaffold
import io.github.magisk317.uikit.surface.navigation.AppNavHost
import io.github.magisk317.uikit.surface.rememberIsCompactWidth
import io.github.magisk317.uikit.surface.rememberMainChromeController
import io.github.magisk317.uikit.theme.UiKitStyle
import io.github.magisk317.uikit.theme.currentUiKitStyle
import io.github.magisk317.xposed.logging.MagiskOtel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import timber.log.Timber

private const val MAIN_PAGE_COUNT = 4
private const val RECORDS_PAGE_INDEX = 2
private const val NAVIGATION_EVENT_NAME = "ui.navigation"
private const val NAVIGATION_LOG_TAG = "NavigationPerf"

/** Tag for tab/pager synchronization diagnostics (mirrors the MiPush manager). */
private const val NAV_DIAG_TAG = "NavDiag"
private const val NAVIGATION_REPORT_INTERVAL = 8
private const val MAX_EMITTED_PERFORMANCE_TOKENS = 256

private fun performanceRouteId(page: Int): String? = when (page) {
    MainTopLevelPage.OVERVIEW.index -> "overview"
    MainTopLevelPage.APP_BLOCK.index -> "app-block"
    MainTopLevelPage.RECORDS.index -> "records"
    MainTopLevelPage.SETTINGS.index -> "settings"
    else -> null
}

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
    val performanceRecorder = remember { TopLevelNavigationPerformanceRecorder() }
    val emittedPerformanceTokens = remember { LinkedHashSet<String>() }
    val emittedPerformanceCount = remember { intArrayOf(0) }
    val performanceReportScope = rememberCoroutineScope()
    var activePerformanceToken by remember { mutableStateOf<NavigationTransitionToken?>(null) }
    var pendingPerformanceInput by remember { mutableStateOf<NavigationInput?>(null) }
    var pendingPerformanceTargetPage by remember { mutableStateOf<Int?>(null) }
    var routePagerReconciled by remember { mutableStateOf(false) }
    var lastDispatchedRoute by remember { mutableStateOf<String?>(null) }
    // A detail route stacked over a tab branch (theme, backup, ...) must not let a settled-page
    // callback rewrite the route; returning from one is handled by the detail-return snap below.
    var wasDetailRoute by remember { mutableStateOf(false) }
    val navLog = remember { NavDiagnostics() }
    val isTopLevelRoute = currentRouteKey != null && currentRouteKey in tabRoutes
    val routePage = MainTopLevelPage.fromRoute(currentRouteKey)

    fun emitTerminalPerformance(
        token: NavigationTransitionToken,
        allowMissingFirstFrame: Boolean = false,
    ) {
        val result = performanceRecorder.result(token) ?: return
        if (!shouldEmitTerminalTransition(result, allowMissingFirstFrame)) return
        if (emittedPerformanceTokens.size >= MAX_EMITTED_PERFORMANCE_TOKENS) {
            val iterator = emittedPerformanceTokens.iterator()
            if (iterator.hasNext()) {
                // Insertion order is eviction order; the entry is bound because advancing the
                // iterator is the point, not the value it hands back.
                val eldest = iterator.next()
                iterator.remove()
            }
        }
        if (!emittedPerformanceTokens.add(token.id)) return
        // Dispatch telemetry off the main thread to avoid adding to per-frame cost.
        performanceReportScope.launch(Dispatchers.Default) {
            Timber.tag(NAVIGATION_LOG_TAG).i(result.toLogLine())
            MagiskOtel.event(
                name = NAVIGATION_EVENT_NAME,
                attributes = result.toTelemetryAttributes(),
                statusOk = result.status == NavigationTransitionStatus.COMPLETED,
            )
        }
        emittedPerformanceCount[0]++
        if (emittedPerformanceCount[0] % NAVIGATION_REPORT_INTERVAL == 0) {
            performanceReportScope.launch(Dispatchers.Default) {
                Timber.tag(NAVIGATION_LOG_TAG).i(performanceRecorder.report().toLogLine())
            }
        }
    }

    fun startPerformanceTransition(sourcePage: Int, targetPage: Int, input: NavigationInput) {
        if (sourcePage == targetPage) return
        val sourceRoute = performanceRouteId(sourcePage) ?: return
        val targetRoute = performanceRouteId(targetPage) ?: return
        val previousToken = activePerformanceToken
        val previousResult = previousToken?.let(performanceRecorder::result)
        if (previousResult != null &&
            previousResult.status != NavigationTransitionStatus.CANCELLED &&
            previousToken.target == targetRoute
        ) {
            return
        }
        activePerformanceToken = performanceRecorder.start(sourceRoute, targetRoute, input)
        previousToken?.let { emitTerminalPerformance(it, allowMissingFirstFrame = true) }
    }

    fun recordPageDataReady(page: Int, cacheHit: Boolean) {
        val pageRoute = performanceRouteId(page) ?: return
        activePerformanceToken?.let { token ->
            if (!isPageReadyForTransition(token, pageRoute)) return@let
            if (cacheHit) performanceRecorder.cacheHit(token)
            if (performanceRecorder.dataReady(token)) {
                emitTerminalPerformance(token)
            }
        }
    }

    LaunchedEffect(initialTab) {
        MainTopLevelPage.fromRoute(initialTab)?.let { targetPage ->
            startPerformanceTransition(
                sourcePage = pagerState.pagerState.settledPage,
                targetPage = targetPage.index,
                input = NavigationInput.DEEP_LINK,
            )
        }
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

    val pagerScrollInProgress = pagerState.pagerState.isScrollInProgress
    val pagerTargetPage = pagerState.pagerState.targetPage
    val pagerSettledPage = pagerState.pagerState.settledPage
    LaunchedEffect(
        pagerScrollInProgress,
        pagerTargetPage,
        pagerSettledPage,
        pagerState.isNavigating,
    ) {
        if (shouldStartUserSwipeTransition(
                isScrollInProgress = pagerScrollInProgress,
                isProgrammaticNavigation = pagerState.isNavigating,
                targetPage = pagerTargetPage,
                settledPage = pagerSettledPage,
            )
        ) {
            startPerformanceTransition(
                sourcePage = pagerSettledPage,
                targetPage = pagerTargetPage,
                input = NavigationInput.SWIPE,
            )
        }
    }
    LaunchedEffect(pagerState.pagerState.currentPage) {
        pagerState.syncPage()
    }
    LaunchedEffect(activePerformanceToken) {
        val token = activePerformanceToken ?: return@LaunchedEffect
        withFrameNanos { }
        if (performanceRecorder.firstFrame(token)) {
            emitTerminalPerformance(token)
        }
    }
    LaunchedEffect(pagerState.pagerState.settledPage, activePerformanceToken) {
        val token = activePerformanceToken ?: return@LaunchedEffect
        val settledRoute = performanceRouteId(pagerState.pagerState.settledPage)
        if (settledRoute == token.target && performanceRecorder.settled(token)) {
            emitTerminalPerformance(token)
        }
    }
    val currentPerformanceToken by rememberUpdatedState(activePerformanceToken)
    DisposableEffect(performanceRecorder) {
        onDispose {
            currentPerformanceToken?.let { token ->
                if (performanceRecorder.cancel(token)) {
                    emitTerminalPerformance(token)
                } else {
                    emitTerminalPerformance(token, allowMissingFirstFrame = true)
                }
            }
        }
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
            if (pendingPerformanceTargetPage != targetPage) {
                pendingPerformanceInput = NavigationInput.DEEP_LINK
                pendingPerformanceTargetPage = targetPage
            }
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
        if (routePagerReconciled && pendingPerformanceTargetPage == pagerState.pagerState.currentPage) {
            pendingPerformanceInput = null
            pendingPerformanceTargetPage = null
        }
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
                onChromeTransition = { transition ->
                    if (transition.targetPage != transition.settledPage) {
                        val hasPendingInput = pendingPerformanceTargetPage == transition.targetPage
                        val input = resolveNavigationInput(
                            pendingTargetPage = pendingPerformanceTargetPage,
                            pendingInput = pendingPerformanceInput,
                            observedTargetPage = transition.targetPage,
                            isProgrammaticNavigation = pagerState.isNavigating,
                        )
                        startPerformanceTransition(
                            sourcePage = transition.settledPage,
                            targetPage = transition.targetPage,
                            input = input,
                        )
                        if (hasPendingInput) {
                            pendingPerformanceInput = null
                            pendingPerformanceTargetPage = null
                        }
                    } else {
                        val token = activePerformanceToken
                        val settledRoute = performanceRouteId(transition.settledPage)
                        if (token != null && token.target != settledRoute && performanceRecorder.cancel(token)) {
                            emitTerminalPerformance(token)
                            activePerformanceToken = null
                        }
                    }
                },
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
                        onPageDataReady = { cacheHit -> recordPageDataReady(page, cacheHit) },
                    )
                    MainTopLevelPage.APP_BLOCK.index -> AppConfigScreen(
                        onBack = null,
                        refreshTrigger = appBlockRefreshTrigger,
                        viewModel = appConfigViewModel,
                        scrollChromeState = activePageScrollChromeState,
                        isActive = pageState.isActive,
                        keepDataActive = pageState.isDataActive,
                        onPageDataReady = { cacheHit -> recordPageDataReady(page, cacheHit) },
                    )
                    MainTopLevelPage.RECORDS.index -> CodeRecordScreen(
                        onBack = null,
                        refreshTrigger = recordsRefreshTrigger,
                        scrollChromeState = activePageScrollChromeState,
                        bottomNavigationPadding = contentPadding.calculateBottomPadding(),
                        isActive = pageState.isActive,
                        keepDataActive = pageState.isDataActive,
                        onPageDataReady = { cacheHit -> recordPageDataReady(page, cacheHit) },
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
                            onPageDataReady = { cacheHit -> recordPageDataReady(page, cacheHit) },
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
                onPageDataReady = { cacheHit ->
                    recordPageDataReady(MainTopLevelPage.APP_BLOCK.index, cacheHit)
                },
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

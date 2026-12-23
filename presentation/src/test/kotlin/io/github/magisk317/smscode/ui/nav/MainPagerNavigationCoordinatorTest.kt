package io.github.magisk317.smscode.ui.nav

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MainPagerNavigationCoordinatorTest {
    @Test
    fun `top-level and deep routes resolve to their owning pager page`() {
        assertEquals(MainTopLevelPage.OVERVIEW, MainTopLevelPage.fromRoute(AppDestinations.OVERVIEW))
        assertEquals(MainTopLevelPage.APP_BLOCK, MainTopLevelPage.fromRoute(AppDestinations.APP_BLOCK))
        assertEquals(MainTopLevelPage.APP_BLOCK, MainTopLevelPage.fromRoute(AppDestinations.APP_CONFIG))
        assertEquals(MainTopLevelPage.RECORDS, MainTopLevelPage.fromRoute(AppDestinations.RECORDS))
        assertEquals(MainTopLevelPage.SETTINGS, MainTopLevelPage.fromRoute(AppDestinations.SETTINGS))
        assertEquals(MainTopLevelPage.SETTINGS, MainTopLevelPage.fromRoute(AppDestinations.SMS_CODE_RULES))
        assertEquals(
            MainTopLevelPage.SETTINGS,
            MainTopLevelPage.fromRoute(AppDestinations.SMS_CODE_RULE_EDITOR_PATTERN),
        )
        assertEquals(MainTopLevelPage.SETTINGS, MainTopLevelPage.fromRoute(AppDestinations.SMS_CODE_RULE_SOURCE))
        assertEquals(MainTopLevelPage.SETTINGS, MainTopLevelPage.fromRoute(AppDestinations.BLACKLIST_HITS))
        assertEquals(MainTopLevelPage.SETTINGS, MainTopLevelPage.fromRoute(AppDestinations.THEME_SETTINGS))
        assertEquals(MainTopLevelPage.SETTINGS, MainTopLevelPage.fromRoute(AppDestinations.SMS_RECOGNITION))
        assertEquals(MainTopLevelPage.SETTINGS, MainTopLevelPage.fromRoute(AppDestinations.SMS_INTERCEPT))
        assertEquals(MainTopLevelPage.SETTINGS, MainTopLevelPage.fromRoute(AppDestinations.AUTO_INPUT))
        assertEquals(MainTopLevelPage.SETTINGS, MainTopLevelPage.fromRoute(AppDestinations.EXPERIMENTAL))
        assertEquals(MainTopLevelPage.SETTINGS, MainTopLevelPage.fromRoute(AppDestinations.ABOUT_UPDATES))
        assertEquals(MainTopLevelPage.SETTINGS, MainTopLevelPage.fromRoute(AppDestinations.BACKUP_RESTORE))
        assertNull(MainTopLevelPage.fromRoute("unknown_route"))
        assertNull(MainTopLevelPage.fromRoute(null))
    }

    /**
     * Regression cover for the route -> pager bridge (ported from the MiPush manager).
     *
     * A tab tap moves the pager first and lets the route controller catch up afterwards. The
     * intent guard exists because a plain lookup reads that gap as a real back navigation: the
     * tap animated the pager onto the tapped page, the follow-up lookup still saw the route the
     * user had just left, and the pager was bounced straight back.
     */
    @Test
    fun `a tab tap is not undone by the route the user just left`() {
        val synchronizer = MainRoutePagerSynchronizer()
        synchronizer.notifyUserIntent(MainTopLevelPage.SETTINGS)

        // The animation finished (pager on Settings) but the route controller has not published
        // the navigation yet, so the lookup still reads Overview. It must not command the pager.
        assertNull(
            synchronizer.targetPageFor(
                routePage = MainTopLevelPage.OVERVIEW,
                currentPage = MainTopLevelPage.SETTINGS.index,
                isNavigating = false,
            ),
        )
    }

    @Test
    fun `the intent is released once the route catches up and real navigation works again`() {
        val synchronizer = MainRoutePagerSynchronizer()
        synchronizer.notifyUserIntent(MainTopLevelPage.SETTINGS)

        // Route caught up while the pager was still animating: intent fulfilled, no pager command.
        assertNull(
            synchronizer.targetPageFor(
                routePage = MainTopLevelPage.SETTINGS,
                currentPage = MainTopLevelPage.OVERVIEW.index,
                isNavigating = true,
            ),
        )

        // The guard is gone, so a genuine back navigation to Overview still drives the pager.
        assertEquals(
            MainTopLevelPage.OVERVIEW.index,
            synchronizer.targetPageFor(
                routePage = MainTopLevelPage.OVERVIEW,
                currentPage = MainTopLevelPage.SETTINGS.index,
                isNavigating = false,
            ),
        )
    }

    @Test
    fun `a later tap supersedes the intent it replaces`() {
        val synchronizer = MainRoutePagerSynchronizer()
        synchronizer.notifyUserIntent(MainTopLevelPage.SETTINGS)
        synchronizer.notifyUserIntent(MainTopLevelPage.RECORDS)

        // The intermediate route is now stale too: only the newest tap may be honoured.
        assertNull(
            synchronizer.targetPageFor(
                routePage = MainTopLevelPage.SETTINGS,
                currentPage = MainTopLevelPage.OVERVIEW.index,
                isNavigating = false,
            ),
        )
    }

    @Test
    fun `a genuine route change still drives the pager exactly once`() {
        val synchronizer = MainRoutePagerSynchronizer()

        assertEquals(
            MainTopLevelPage.RECORDS.index,
            synchronizer.targetPageFor(
                routePage = MainTopLevelPage.RECORDS,
                currentPage = MainTopLevelPage.OVERVIEW.index,
                isNavigating = false,
            ),
        )
        // Already published: the same route must not re-issue the command on every recomposition.
        assertNull(
            synchronizer.targetPageFor(
                routePage = MainTopLevelPage.RECORDS,
                currentPage = MainTopLevelPage.OVERVIEW.index,
                isNavigating = false,
            ),
        )
    }

    @Test
    fun `route restoration commands one pager move without a feedback loop`() {
        val synchronizer = MainRoutePagerSynchronizer()

        assertEquals(
            MainTopLevelPage.SETTINGS.index,
            synchronizer.targetPageFor(
                routePage = MainTopLevelPage.SETTINGS,
                currentPage = MainTopLevelPage.OVERVIEW.index,
                isNavigating = false,
            ),
        )
        assertNull(
            synchronizer.targetPageFor(
                routePage = MainTopLevelPage.SETTINGS,
                currentPage = MainTopLevelPage.SETTINGS.index,
                isNavigating = false,
            ),
        )
        assertTrue(
            synchronizer.isReconciled(
                routePage = MainTopLevelPage.SETTINGS,
                currentPage = MainTopLevelPage.SETTINGS.index,
                isNavigating = false,
            ),
        )
    }

    @Test
    fun `an in-flight animation is never synchronized`() {
        val synchronizer = MainRoutePagerSynchronizer()

        assertNull(
            synchronizer.targetPageFor(
                routePage = MainTopLevelPage.RECORDS,
                currentPage = MainTopLevelPage.OVERVIEW.index,
                isNavigating = true,
            ),
        )
    }

    @Test
    fun `routes outside the pager never move it`() {
        val synchronizer = MainRoutePagerSynchronizer()

        assertNull(synchronizer.targetPageFor(routePage = null, currentPage = 0, isNavigating = false))
    }

    @Test
    fun `reconciliation is reported only when route and pager agree`() {
        val synchronizer = MainRoutePagerSynchronizer()

        assertFalse(
            synchronizer.isReconciled(
                routePage = MainTopLevelPage.SETTINGS,
                currentPage = MainTopLevelPage.OVERVIEW.index,
                isNavigating = false,
            ),
        )
        assertTrue(
            synchronizer.isReconciled(
                routePage = MainTopLevelPage.SETTINGS,
                currentPage = MainTopLevelPage.SETTINGS.index,
                isNavigating = false,
            ),
        )
        assertFalse(
            synchronizer.isReconciled(
                routePage = MainTopLevelPage.SETTINGS,
                currentPage = MainTopLevelPage.SETTINGS.index,
                isNavigating = true,
            ),
        )
    }

    @Test
    fun `interaction follows settled page while activated data stays warm`() {
        val settled = MainPagerPageState(page = 2, settledPage = 2, hasActivated = true)
        val current = MainPagerPageState(page = 1, settledPage = 2, hasActivated = true)
        val adjacent = MainPagerPageState(page = 0, settledPage = 2)

        assertTrue(settled.isActive)
        assertTrue(settled.isDataActive)
        assertTrue(settled.ownsSharedChrome)
        assertFalse(current.isActive)
        assertTrue(current.isDataActive)
        assertFalse(current.ownsSharedChrome)
        assertFalse(adjacent.isActive)
        assertFalse(adjacent.isDataActive)
        assertFalse(adjacent.ownsSharedChrome)
    }

    @Test
    fun `activation tracker latches pages after first settled visit`() {
        val tracker = MainPagerActivationTracker(pageCount = 4)

        assertFalse(tracker.observe(page = 2, isActive = false))
        assertTrue(tracker.observe(page = 2, isActive = true))
        assertTrue(tracker.observe(page = 2, isActive = false))
        assertFalse(tracker.observe(page = -1, isActive = true))
        assertFalse(tracker.observe(page = 4, isActive = true))
    }

    @Test
    fun `records gesture lock disables user swipes until released`() {
        val arbitrator = RecordSwipeGestureArbitrator()

        assertTrue(arbitrator.pagerUserScrollEnabled)
        arbitrator.onRecordSwipeGestureActiveChanged(true)
        assertTrue(arbitrator.isRecordSwipeGestureActive)
        assertFalse(arbitrator.pagerUserScrollEnabled)

        arbitrator.release()
        assertFalse(arbitrator.isRecordSwipeGestureActive)
        assertTrue(arbitrator.pagerUserScrollEnabled)
    }
}

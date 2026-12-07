package com.ltx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformBrowsePolicyTest {
    private val douyin = "com.ss.android.ugc.aweme"
    private val wechat = "com.tencent.mm"

    @Test fun originalModeIsNotRestricted() {
        assertTrue(PlatformBrowsePolicy.isAllowedPackage(false, emptySet(), null))
    }

    @Test fun optInRequiresKnownSelectedPackage() {
        assertTrue(PlatformBrowsePolicy.isAllowedPackage(true, setOf(douyin), douyin))
        assertFalse(PlatformBrowsePolicy.isAllowedPackage(true, setOf(douyin), wechat))
        assertFalse(PlatformBrowsePolicy.isAllowedPackage(true, setOf("com.unknown"), "com.unknown"))
        assertFalse(PlatformBrowsePolicy.isAllowedPackage(true, emptySet(), douyin))
        assertFalse(PlatformBrowsePolicy.isAllowedPackage(true, setOf(douyin), null))
    }

    @Test fun chatLauncherIsNeverTreatedAsVideoChannel() {
        assertFalse(PlatformBrowsePolicy.isWechatFinderWindow(null))
        assertFalse(PlatformBrowsePolicy.isWechatFinderWindow("com.tencent.mm.ui.LauncherUI"))
        assertFalse(PlatformBrowsePolicy.isWechatFinderWindow("com.tencent.mm.ui.ChattingUI"))
        assertTrue(PlatformBrowsePolicy.isWechatFinderWindow(
            "com.tencent.mm.plugin.finder.ui.FinderHomeUI"))
    }

    @Test fun boundedSessionAlwaysStopsAtCap() {
        assertTrue(PlatformBrowsePolicy.withinBudget(0, 0))
        assertTrue(PlatformBrowsePolicy.withinBudget(1_799_999, 99))
        assertFalse(PlatformBrowsePolicy.withinBudget(1_800_000, 50))
        assertFalse(PlatformBrowsePolicy.withinBudget(200, 100))
        assertFalse(PlatformBrowsePolicy.withinBudget(-1, 1))
    }

    @Test fun scopedIntervalNeverRapidLoops() {
        assertEquals(10..30, PlatformBrowsePolicy.intervalSeconds(PAUSE_MODE_NONE, 1, 1, 2))
        assertEquals(10..10, PlatformBrowsePolicy.intervalSeconds(PAUSE_MODE_FIXED, 1, 0, 0))
        assertEquals(30..30, PlatformBrowsePolicy.intervalSeconds(PAUSE_MODE_FIXED, 80, 0, 0))
        assertEquals(10..30, PlatformBrowsePolicy.intervalSeconds(PAUSE_MODE_RANDOM, 5, 35, 1))
        assertEquals(14..20, PlatformBrowsePolicy.intervalSeconds(PAUSE_MODE_RANDOM, 5, 20, 14))
    }
}

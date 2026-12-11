package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/**
 * Locks the rule that list handling only blocks the feed swipe when a card open or list scroll
 * actually starts; otherwise the swipe loop can reach quota and advance to the next platform.
 */
public class ListSwipeGatePolicyTest {
    private static final List<String> QUEUE = Arrays.asList(
            "com.ss.android.ugc.aweme", "tv.danmaku.bili", "com.smile.gifmaker");

    @Test
    public void nonGridFallsThroughSoFeedSwipeCanCount() {
        assertEquals(ListSwipeGatePolicy.Action.FALL_THROUGH,
                ListSwipeGatePolicy.choose(FeedLayoutPolicy.Kind.FULLSCREEN_PLAYER, 3, 0));
        assertEquals(ListSwipeGatePolicy.Action.FALL_THROUGH,
                ListSwipeGatePolicy.choose(FeedLayoutPolicy.Kind.UNKNOWN, -1, 0));
    }

    @Test
    public void unopenedCardMayBlockForOpen() {
        assertEquals(ListSwipeGatePolicy.Action.OPEN_CARD,
                ListSwipeGatePolicy.choose(FeedLayoutPolicy.Kind.CARD_GRID, 2, 0));
    }

    @Test
    public void exhaustedGridFallsThroughInsteadOfBlockingForever() {
        assertEquals(ListSwipeGatePolicy.Action.SCROLL_FOR_MORE,
                ListSwipeGatePolicy.choose(FeedLayoutPolicy.Kind.CARD_GRID, -1, 0));
        assertEquals(ListSwipeGatePolicy.Action.SCROLL_FOR_MORE,
                ListSwipeGatePolicy.choose(FeedLayoutPolicy.Kind.CARD_GRID, -1, 1));
        assertEquals(ListSwipeGatePolicy.Action.FALL_THROUGH,
                ListSwipeGatePolicy.choose(FeedLayoutPolicy.Kind.CARD_GRID, -1,
                        ListSwipeGatePolicy.MAX_UNCOUNTED_LIST_SCROLLS));
        assertEquals(ListSwipeGatePolicy.Action.FALL_THROUGH,
                ListSwipeGatePolicy.choose(FeedLayoutPolicy.Kind.CARD_GRID, -1, 99));
    }

    @Test
    public void failedCardOpenMustNotBlockSwipe() {
        assertFalse(ListSwipeGatePolicy.blocksSwipeAfterFailedOpen());
    }

    @Test
    public void successfulListAttemptMustNotCancelFeedSwipe() {
        assertFalse(ListSwipeGatePolicy.successfulListAttemptCancelsFeedSwipe());
    }

    @Test
    public void quotaMetAdvancesAndExposesNextUnfinishedPlatformPackage() {
        SessionRunner runner = new SessionRunner(QUEUE, 1_000L, 2, 0, 0, 0, 0,
                ContentTargeting.Config.disabled(), 0);
        assertEquals("com.ss.android.ugc.aweme", runner.targetPackage());
        assertEquals(SessionRunner.SwipeOutcome.CONTINUE, runner.onSwipeCompleted(false, false));
        assertEquals(1, runner.activeVideos());
        assertEquals(SessionRunner.SwipeOutcome.PLATFORM_COMPLETED,
                runner.onSwipeCompleted(false, false));
        assertEquals(2, runner.activeVideos());
        assertTrue("quota full must hand off to the next platform", runner.advance(false));
        assertEquals("tv.danmaku.bili", runner.targetPackage());
        assertEquals(0, runner.activeVideos());
        assertEquals(2, runner.quota());
    }
}

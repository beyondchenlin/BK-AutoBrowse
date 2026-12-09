package com.example.videobrowseassistant;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Locks the gates that keep engagement (like / favorite / comment) from racing the swipe wait
 * and from re-running on the same video after a cancelled gesture.
 */
public class SwipeSchedulePolicyTest {
    @Test
    public void blocksNewSwipeWaitWhileEngagementBusyOrStepScheduled() {
        assertFalse(SwipeSchedulePolicy.allowsSchedulingSwipeWait(
                false, true, false, false));
        assertFalse(SwipeSchedulePolicy.allowsSchedulingSwipeWait(
                false, false, true, false));
        assertFalse(SwipeSchedulePolicy.allowsSchedulingSwipeWait(
                true, false, false, false));
        assertFalse(SwipeSchedulePolicy.allowsSchedulingSwipeWait(
                false, false, false, true));
        assertTrue(SwipeSchedulePolicy.allowsSchedulingSwipeWait(
                false, false, false, false));
    }

    @Test
    public void skipsEngagementWhenOrdinalAlreadyHandled() {
        assertTrue(SwipeSchedulePolicy.shouldEngageOrdinal(0, -1));
        assertTrue(SwipeSchedulePolicy.shouldEngageOrdinal(3, 2));
        assertFalse(SwipeSchedulePolicy.shouldEngageOrdinal(3, 3));
        assertFalse(SwipeSchedulePolicy.shouldEngageOrdinal(0, 0));
    }
}

package com.example.videobrowseassistant;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

/**
 * Locks the ClipPilot-aligned auto-swipe loop decisions so real-platform browsing does not stop
 * for missing titles, UNKNOWN page classification, or a single cancelled gesture.
 */
public class SwipeLoopPolicyTest {
    @Test
    public void clipPilotSchedulesWithoutRecognizedFeedOrContentId() {
        assertFalse(SwipeLoopPolicy.requiresRecognizedFeedBeforeScheduling());
        assertFalse(SwipeLoopPolicy.requiresContentIdentityBeforeSwipe());
        assertFalse(SwipeLoopPolicy.requiresConfirmedContentSwitchAfterSwipe());
        assertFalse(SwipeLoopPolicy.stopSessionForUnknownPage());
    }

    @Test
    public void clipPilotReschedulesAfterGestureFailure() {
        assertEquals(SwipeLoopPolicy.GestureFailureAction.RESCHEDULE,
                SwipeLoopPolicy.actionAfterGestureFailure());
    }

    @Test
    public void clipPilotDoesNotEndSessionWhenLeavingDuringGesture() {
        assertFalse(SwipeLoopPolicy.endSessionWhenLeavingDuringGesture());
    }
}

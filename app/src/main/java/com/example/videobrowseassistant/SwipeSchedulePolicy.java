package com.example.videobrowseassistant;

/**
 * Pure gates for the auto-swipe wait versus the per-video engagement sequence (like / favorite /
 * comment). Keeps a second swipe timer from arming while engagement is mid-flight, and keeps a
 * failed swipe from re-running engagement on the same video ordinal.
 */
final class SwipeSchedulePolicy {
    private SwipeSchedulePolicy() {
    }

    /**
     * Whether {@code scheduleRandomSwipe} may arm a new 10–30 s wait.
     * Engagement in progress (or already scheduled as the next step) must block a fresh wait;
     * otherwise a target-package content-change event re-arms a swipe that resets the engagement
     * phase mid-comment.
     */
    static boolean allowsSchedulingSwipeWait(boolean swipeAlreadyScheduled, boolean engagementBusy,
                                             boolean engagementStepScheduled,
                                             boolean needsContentDecision) {
        return !swipeAlreadyScheduled
                && !engagementBusy
                && !engagementStepScheduled
                && !needsContentDecision;
    }

    /**
     * Whether the engagement sequence should run for {@code currentOrdinal}.
     * After engagement finishes for an ordinal, a cancelled/refused swipe must only retry the
     * swipe — not like / favorite / comment again on the same video.
     */
    static boolean shouldEngageOrdinal(int currentOrdinal, int lastEngagedOrdinal) {
        return currentOrdinal != lastEngagedOrdinal;
    }
}

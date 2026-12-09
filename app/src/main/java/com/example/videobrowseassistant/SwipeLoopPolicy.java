package com.example.videobrowseassistant;

/**
 * ClipPilot-aligned decisions for the user-started auto-swipe loop on real platforms.
 *
 * <p>Upstream ClipPilot schedules the next swipe whenever the target app is in the foreground.
 * It does not require page classification, content identity, or a proven content switch, and it
 * reschedules after gesture cancel or dispatch refusal instead of ending the session.</p>
 */
final class SwipeLoopPolicy {
    enum GestureFailureAction {
        /** Keep the session and schedule another swipe attempt. */
        RESCHEDULE,
        /** End the browsing session. */
        END_SESSION
    }

    private SwipeLoopPolicy() {
    }

    /**
     * Whether the swipe loop must recognize {@code VIDEO_FEED} (or similar) before scheduling.
     * ClipPilot: false — target package in foreground is enough.
     */
    static boolean requiresRecognizedFeedBeforeScheduling() {
        return false;
    }

    /**
     * Whether a non-empty content identity is required before dispatching a swipe.
     * ClipPilot: false — only the target window bounds are required.
     */
    static boolean requiresContentIdentityBeforeSwipe() {
        return false;
    }

    /**
     * Whether a completed gesture must prove the visible content changed before counting.
     * ClipPilot: false — onCompleted counts immediately and schedules the next wait.
     */
    static boolean requiresConfirmedContentSwitchAfterSwipe() {
        return false;
    }

    /**
     * What to do when the system cancels a gesture or refuses {@code dispatchGesture}.
     * ClipPilot: reschedule; do not end the session.
     */
    static GestureFailureAction actionAfterGestureFailure() {
        return GestureFailureAction.RESCHEDULE;
    }

    /**
     * Whether leaving the target app while a gesture is in flight should end the session.
     * ClipPilot: false — pause and wait for the target to return.
     */
    static boolean endSessionWhenLeavingDuringGesture() {
        return false;
    }

    /**
     * Whether {@link PageStateClassifier.State#UNKNOWN} alone should stop the session.
     * ClipPilot: false — real feeds often lack comment/like/title chrome.
     */
    static boolean stopSessionForUnknownPage() {
        return false;
    }
}

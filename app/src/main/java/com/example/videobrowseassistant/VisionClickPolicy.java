package com.example.videobrowseassistant;

/**
 * Vision click is the last resort after popup text, list entry, and the dual-app chooser.
 * It never runs for a user who left or paused, and a failed or unconfigured model must not tap.
 */
final class VisionClickPolicy {
    private VisionClickPolicy() {
    }

    static boolean shouldAttempt(boolean gatewayEnabled, boolean tokenReady, boolean alreadyAttempted,
                                 boolean inFlight, boolean targetInForeground, boolean userPaused) {
        return gatewayEnabled
                && tokenReady
                && !alreadyAttempted
                && !inFlight
                && targetInForeground
                && !userPaused;
    }

    /**
     * Leaving the target, or an explicit pause, keeps waiting. It does not switch platforms
     * and it does not ask the model where to tap.
     */
    static boolean keepWaitingForUser(boolean targetInForeground, boolean userPaused) {
        return userPaused || !targetInForeground;
    }
}

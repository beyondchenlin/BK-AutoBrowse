package com.example.videobrowseassistant;

/**
 * Gate for automated like / favorite / comment-send during a user-started internal-test session.
 * COMMENT_ASSIST (fill-only) is never an automated action here.
 */
final class EngagementPolicy {
    private EngagementPolicy() {
    }

    enum Action {
        LIKE,
        FAVORITE,
        COMMENT_ASSIST,
        COMMENT_SEND
    }

    /**
     * Allows LIKE, FAVORITE or COMMENT_SEND when the user enabled the action, the session budget
     * remains, and the target is either this app (self-test) or a first-phase internal-test package.
     */
    static boolean allowsAutomatedAction(String targetPackage, String ownPackage, Action action,
            boolean userEnabled, int actionCount, int maximumCount) {
        if (!userEnabled || action == null || maximumCount <= 0 || actionCount >= maximumCount) {
            return false;
        }
        if (action != Action.LIKE && action != Action.FAVORITE && action != Action.COMMENT_SEND) {
            return false;
        }
        if (targetPackage == null || targetPackage.isEmpty()) {
            return false;
        }
        if (ownPackage != null && targetPackage.equals(ownPackage)) {
            return true;
        }
        return PreviewPlatformPolicy.isInternalTestExecutable(targetPackage);
    }
}

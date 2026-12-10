package com.example.videobrowseassistant;

/**
 * How to leave a video that was opened from a card list.
 *
 * <p>Back is refused unless this session itself opened the detail from a grid and the screen is
 * no longer that grid. A comment sheet is never closed with Back. A second attempt is refused
 * so a failed return cannot walk out of the app.</p>
 */
final class ListDetailNavigationPolicy {
    enum Action {
        NONE,
        CLICK_LABELED_BACK,
        CLICK_TOP_LEFT,
        PRESS_BACK
    }

    private ListDetailNavigationPolicy() {
    }

    /** In-app back labels only. Exit, send, and update controls are not back. */
    static boolean isBackLabel(String raw) {
        String label = FeedLayoutPolicy.normalizeLabel(raw);
        if (label.isEmpty()) {
            return false;
        }
        switch (label) {
            case "返回":
            case "返回上一页":
            case "返回上一级":
            case "back":
            case "navigate up":
                return true;
            default:
                return false;
        }
    }

    static Action choose(boolean enteredFromList, boolean stillOnCardGrid, boolean fullscreenPlayer,
                         boolean labeledBackVisible, boolean topLeftChromeVisible,
                         boolean commentSheetOpen, int attemptsAlready) {
        if (!enteredFromList || stillOnCardGrid || commentSheetOpen || attemptsAlready >= 1) {
            return Action.NONE;
        }
        if (labeledBackVisible) {
            return Action.CLICK_LABELED_BACK;
        }
        if (fullscreenPlayer && topLeftChromeVisible) {
            return Action.CLICK_TOP_LEFT;
        }
        if (fullscreenPlayer) {
            return Action.PRESS_BACK;
        }
        return Action.NONE;
    }
}

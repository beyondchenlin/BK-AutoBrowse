package com.example.videobrowseassistant;

/**
 * Decides whether list-card handling may cancel the normal feed swipe that increments
 * {@code activeVideos} and eventually advances to the next platform.
 *
 * <p>Only a real card open or a real "reveal more cards" scroll may block. A grid that has no
 * unopened card left, a failed card click, or a non-grid layout must fall through so the swipe
 * loop keeps counting and can switch platforms after the quota.</p>
 */
final class ListSwipeGatePolicy {
    enum Action {
        /** Click an unopened card; block the feed swipe while entry is in flight. */
        OPEN_CARD,
        /** Scroll once to reveal more cards; block the feed swipe for that scroll only. */
        SCROLL_FOR_MORE,
        /** Do not touch the list path; keep the normal swipe / engagement loop. */
        FALL_THROUGH
    }

    static final int MAX_UNCOUNTED_LIST_SCROLLS = 2;

    private ListSwipeGatePolicy() {
    }

    /**
     * @param kind               layout from {@link FeedLayoutPolicy}
     * @param openSourceIndex    card index to open, or {@code -1} when none
     * @param scrollsWithoutCard how many uncounted list scrolls already ran this visit
     */
    static Action choose(FeedLayoutPolicy.Kind kind, int openSourceIndex, int scrollsWithoutCard) {
        if (kind != FeedLayoutPolicy.Kind.CARD_GRID) {
            return Action.FALL_THROUGH;
        }
        if (openSourceIndex >= 0) {
            return Action.OPEN_CARD;
        }
        if (scrollsWithoutCard < MAX_UNCOUNTED_LIST_SCROLLS) {
            return Action.SCROLL_FOR_MORE;
        }
        // Exhausted: no unopened card and scroll budget used. Must not keep blocking swipes.
        return Action.FALL_THROUGH;
    }

    /** A rejected card click must not cancel the feed swipe or platform advance path. */
    static boolean blocksSwipeAfterFailedOpen() {
        return false;
    }

    /**
     * A successful card click or list scroll also must not cancel the counted feed swipe.
     * Xiaohongshu / Bilibili grids can keep offering cards, so cancelling the swipe leaves
     * {@code activeVideos} short of quota; the 90s no-progress watchdog then treats the
     * platform as stuck and the exception path skips it instead of switching after a full count.
     */
    static boolean successfulListAttemptCancelsFeedSwipe() {
        return false;
    }
}

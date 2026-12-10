package com.example.videobrowseassistant;

/**
 * Decides what a list-card path may do while a Xiaohongshu-style publish sheet
 * ({@code 从相册选择} / {@code 相机} / {@code 写文字} / {@code 取消}) is on screen.
 *
 * <p>The publish-sheet rows are full-width, stacked buttons. They pass the content-card size
 * thresholds and can be read as a stacked list, so the list path could click {@code 从相册选择}
 * and could cancel the pending feed swipe. While the sheet is present the only allowed click is
 * {@code 取消}; no list card is opened, no list scroll starts, and the feed swipe is not blocked,
 * so the watched count keeps growing and a full quota still advances to the next platform.</p>
 *
 * <p>No Android types.</p>
 */
final class PublishSheetListPathPolicy {
    enum ListPathAction {
        /** Sheet present: click only 取消, skip list cards, do not block the feed swipe. */
        DISMISS_PUBLISH_SHEET_ONLY,
        /** No sheet: run the existing list-card logic unchanged. */
        RUN_LIST_PATH
    }

    private PublishSheetListPathPolicy() {
    }

    static ListPathAction beforeListCardPath(boolean publishSheetVisible) {
        return publishSheetVisible
                ? ListPathAction.DISMISS_PUBLISH_SHEET_ONLY
                : ListPathAction.RUN_LIST_PATH;
    }

    /**
     * Handling the publish sheet is neither a card open nor a list scroll, so the caller must
     * not treat it as "list path took over" and must not cancel the pending feed swipe.
     */
    static boolean listPathTakesOverAfterPublishSheet() {
        return false;
    }

    /**
     * Whether this dismiss attempt may click 取消 on the publish sheet. The per-video dismiss
     * budget still applies so a sheet that refuses to close is not clicked forever; once the
     * budget is used the sheet is still left alone by the list path (no card click, no scroll).
     */
    static boolean mayClickCancel(boolean publishSheetVisible, int dismissAttemptsSoFar) {
        return publishSheetVisible && PlatformPopupPolicy.allowsDismissAttempt(dismissAttemptsSoFar);
    }

    /**
     * Publish-sheet rows and their 取消 button are never feed cards, even when the sheet is not
     * recognized as a whole (for example 取消 not exposed to accessibility).
     */
    static boolean isPublishSheetCardLabel(String label) {
        return PlatformPopupPolicy.isPublishEntryLabel(label)
                || PlatformPopupPolicy.isCancelDismissLabel(label);
    }

    /**
     * Sheet rows start around 66% of the screen height in the phone screenshot. A control whose
     * center is in the lower part of the screen and carries a sheet label is a sheet row.
     */
    static final int SHEET_ROW_MIN_CENTER_PERCENT = 55;

    static boolean isPublishSheetRow(FeedLayoutPolicy.Bounds bounds, int screenWidth,
                                     int screenHeight, String label) {
        if (bounds == null || !bounds.valid() || screenWidth < 200 || screenHeight < 400) {
            return false;
        }
        if (!isPublishSheetCardLabel(label)) {
            return false;
        }
        return bounds.centerY() * 100 >= screenHeight * SHEET_ROW_MIN_CENTER_PERCENT;
    }
}

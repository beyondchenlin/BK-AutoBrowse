package com.example.videobrowseassistant;

/**
 * Pure gates for the auto-comment sheet: retry fill while the composer is still opening, and
 * dismiss an open sheet / folder picker with a tap — never {@code GLOBAL_ACTION_BACK}.
 *
 * <p>After an auto send (or after opening the composer and giving up), a vertical swipe would scroll
 * the comment list instead of the next video. Closing with Back was explicitly rejected for this
 * flow; a light tap near the top of the target window is the safe dismiss used instead.</p>
 */
final class CommentPanelPolicy {
    static final int MAX_FILL_ATTEMPTS = 3;
    static final int MAX_DISMISS_ATTEMPTS = 2;

    private CommentPanelPolicy() {
    }

    /** Composer / send controls still look present on the tree. */
    static boolean commentComposerOpen(boolean hasEditableInput, boolean hasCommentSend) {
        return hasEditableInput || hasCommentSend;
    }

    /**
     * Whether engagement should wait and re-scan for the editable field after opening comments.
     * Opening the sheet often takes longer than one step delay; skipping immediately leaves the
     * sheet open and the next swipe scrolls comments.
     */
    static boolean shouldRetryFill(boolean hasEditableInput, int fillAttempts) {
        return !hasEditableInput && fillAttempts < MAX_FILL_ATTEMPTS;
    }

    /**
     * Whether a tap-dismiss should run before the next swipe.
     * Folder pickers and an opened comment composer both block a clean feed swipe.
     */
    static boolean shouldTapDismiss(boolean folderPickerVisible, boolean commentSurfaceTouched,
                                    boolean hasEditableInput, boolean hasCommentSend,
                                    int dismissAttempts) {
        if (dismissAttempts >= MAX_DISMISS_ATTEMPTS) {
            return false;
        }
        if (folderPickerVisible) {
            return true;
        }
        return commentSurfaceTouched
                && commentComposerOpen(hasEditableInput, hasCommentSend);
    }

    /** Auto engagement must not close the comment sheet with Back. */
    static boolean allowGlobalBackToCloseComment() {
        return false;
    }

    /** Y position as a fraction of the target window height (above typical bottom sheets). */
    static float dismissTapYFraction() {
        return 0.18f;
    }
}

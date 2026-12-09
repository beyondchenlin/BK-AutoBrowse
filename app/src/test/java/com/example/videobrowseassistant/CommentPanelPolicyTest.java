package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CommentPanelPolicyTest {
    @Test
    public void composerLooksOpenWhenEditableOrSendPresent() {
        assertTrue(CommentPanelPolicy.commentComposerOpen(true, false));
        assertTrue(CommentPanelPolicy.commentComposerOpen(false, true));
        assertFalse(CommentPanelPolicy.commentComposerOpen(false, false));
    }

    @Test
    public void retriesFillUntilBudgetThenStops() {
        assertTrue(CommentPanelPolicy.shouldRetryFill(false, 0));
        assertTrue(CommentPanelPolicy.shouldRetryFill(false, CommentPanelPolicy.MAX_FILL_ATTEMPTS - 1));
        assertFalse(CommentPanelPolicy.shouldRetryFill(false, CommentPanelPolicy.MAX_FILL_ATTEMPTS));
        assertFalse(CommentPanelPolicy.shouldRetryFill(true, 0));
    }

    @Test
    public void tapDismissesOpenComposerOrFolderButNeverUsesBack() {
        assertFalse(CommentPanelPolicy.allowGlobalBackToCloseComment());
        assertTrue(CommentPanelPolicy.shouldTapDismiss(true, false, false, false, 0));
        assertTrue(CommentPanelPolicy.shouldTapDismiss(false, true, true, false, 0));
        assertTrue(CommentPanelPolicy.shouldTapDismiss(false, true, false, true, 1));
        assertFalse(CommentPanelPolicy.shouldTapDismiss(false, true, true, true,
                CommentPanelPolicy.MAX_DISMISS_ATTEMPTS));
        assertFalse(CommentPanelPolicy.shouldTapDismiss(false, false, true, true, 0));
        assertEquals(0.18f, CommentPanelPolicy.dismissTapYFraction(), 0.0001f);
    }
}

package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PageStateClassifierTest {
    private PageStateClassifier.Signals signals(boolean partial, boolean dialog, boolean login,
            boolean security, boolean network, boolean loading, boolean profile, boolean comment,
            boolean playback, boolean social, int editable, String identity) {
        return new PageStateClassifier.Signals(true, true, partial, dialog, login, security,
                network, loading, profile, comment, playback, social, editable, 1, identity);
    }

    @Test
    public void onlyCompleteScrollableContentWithActionsIsFeed() {
        PageStateClassifier.Result result = PageStateClassifier.classify(
                signals(false, false, false, false, false, false, false,
                        true, true, true, 0, "video-1"));
        assertEquals(PageStateClassifier.State.VIDEO_FEED, result.state);
        assertEquals(PageStateClassifier.Recovery.CONTINUE, result.recovery);
        assertTrue(result.isVideoFeed());
    }

    @Test
    public void commentPanelRequiresEditableNodeAndKnownCommentControl() {
        PageStateClassifier.Result result = PageStateClassifier.classify(
                signals(false, false, false, false, false, false, false,
                        true, true, true, 1, "video-1"));
        assertEquals(PageStateClassifier.State.COMMENT_PANEL, result.state);
        assertEquals(PageStateClassifier.Recovery.CLOSE_COMMENT_PANEL_ONCE, result.recovery);
    }

    @Test
    public void securityAndLoginOutrankVideoClues() {
        assertEquals(PageStateClassifier.State.SECURITY_CHALLENGE,
                PageStateClassifier.classify(signals(false, false, true, true, false,
                        false, false, true, true, true, 0, "v")).state);
        assertEquals(PageStateClassifier.State.LOGIN,
                PageStateClassifier.classify(signals(false, false, true, false, false,
                        false, false, true, true, true, 0, "v")).state);
    }

    @Test
    public void networkLoadingProfileAndDialogNeverBecomeFeed() {
        assertEquals(PageStateClassifier.State.NETWORK_ERROR,
                PageStateClassifier.classify(signals(false, false, false, false, true,
                        false, false, true, true, true, 0, "v")).state);
        assertEquals(PageStateClassifier.State.LOADING,
                PageStateClassifier.classify(signals(false, false, false, false, false,
                        true, false, true, true, true, 0, "v")).state);
        assertEquals(PageStateClassifier.State.PROFILE,
                PageStateClassifier.classify(signals(false, false, false, false, false,
                        false, true, true, true, true, 0, "v")).state);
        assertEquals(PageStateClassifier.State.DIALOG,
                PageStateClassifier.classify(signals(false, true, false, false, false,
                        false, false, true, true, true, 0, "v")).state);
    }

    @Test
    public void missingFeedChromeOrWrongPackageNeverAllowsGesture() {
        // No feed chrome (comment/social/playback all false) stays UNKNOWN.
        assertEquals(PageStateClassifier.State.UNKNOWN,
                PageStateClassifier.classify(signals(false, false, false, false, false,
                        false, false, false, false, false, 0, "v")).state);
        // Social missing but comment present still counts as feed chrome.
        assertEquals(PageStateClassifier.State.VIDEO_FEED,
                PageStateClassifier.classify(signals(false, false, false, false, false,
                        false, false, true, false, false, 0, "")).state);
        assertEquals(PageStateClassifier.State.OUTSIDE_TARGET,
                PageStateClassifier.classify(new PageStateClassifier.Signals(false, true, false,
                        false, false, false, false, false, false, true, true, true, 0, 1, "v")).state);
    }

    @Test
    public void missingContentIdentityStillAllowsFeedWhenChromePresent() {
        PageStateClassifier.Result result = PageStateClassifier.classify(
                signals(false, false, false, false, false, false, false,
                        false, true, true, 0, ""));
        assertEquals(PageStateClassifier.State.VIDEO_FEED, result.state);
        assertEquals(PageStateClassifier.Recovery.CONTINUE, result.recovery);
        assertTrue(result.isVideoFeed());
        assertTrue(!result.hasStableContentId());
    }

    @Test
    public void truncatedTreeWithFeedChromeStillAllowsBrowse() {
        PageStateClassifier.Result result = PageStateClassifier.classify(
                signals(true, false, false, false, false, false, false,
                        true, false, true, 0, "video-1"));
        assertEquals(PageStateClassifier.State.VIDEO_FEED, result.state);
        assertTrue(result.hasStableContentId());
    }

    @Test
    public void transientMissingRootWaitsInsteadOfImmediatelyFailing() {
        assertEquals(PageStateClassifier.State.LOADING,
                PageStateClassifier.waiting("root not ready").state);
        assertEquals(PageStateClassifier.Recovery.WAIT_AND_RECHECK,
                PageStateClassifier.waiting("root not ready").recovery);
    }

    @Test
    public void recoveryPolicyIsBoundedAndConservative() {
        assertEquals(PageStateClassifier.Recovery.WAIT_AND_RECHECK,
                PageStateClassifier.classify(signals(false, false, false, false, true,
                        false, false, false, false, false, 0, "")).recovery);
        assertEquals(PageStateClassifier.Recovery.STOP,
                PageStateClassifier.classify(signals(false, false, false, true, false,
                        false, false, false, false, false, 0, "")).recovery);
    }
}

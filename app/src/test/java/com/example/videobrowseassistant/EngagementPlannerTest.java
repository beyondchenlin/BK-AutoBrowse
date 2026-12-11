package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class EngagementPlannerTest {
    private static final String DOUYIN = "com.ss.android.ugc.aweme";
    private static final String OWN = "com.bk.autobrowse";
    private static final String WECHAT = "com.tencent.mm";

    private static EngagementLabels.Control like(EngagementLabels.State state) {
        return new EngagementLabels.Control(EngagementLabels.Kind.LIKE, state);
    }

    private static EngagementLabels.Control favorite(EngagementLabels.State state) {
        return new EngagementLabels.Control(EngagementLabels.Kind.FAVORITE, state);
    }

    private static EngagementLabels.Control none() {
        return new EngagementLabels.Control(EngagementLabels.Kind.NONE, EngagementLabels.State.UNKNOWN);
    }

    private static EngagementPlanner.Snapshot snap(
            boolean running, boolean paused, String target, boolean likeOn, boolean favOn,
            boolean commentOn, EngagementLabels.Control like, EngagementLabels.Control favorite,
            boolean commentOpen, boolean commentSend, boolean editable, boolean folder,
            boolean draft, EngagementPlanner.Phase phase) {
        return new EngagementPlanner.Snapshot(
                running, paused, target, OWN, likeOn, favOn, commentOn,
                0, 0, 0, EngagementSession.MAX_ACTIONS_PER_SESSION,
                like, favorite, commentOpen, commentSend, editable, folder, draft, phase);
    }

    @Test
    public void clicksLikeWhenNotLiked() {
        EngagementPlanner.Step step = EngagementPlanner.decide(snap(
                true, false, DOUYIN, true, true, true,
                like(EngagementLabels.State.OFF), none(),
                false, false, false, false, true, EngagementPlanner.Phase.LIKE));
        assertEquals(EngagementPlanner.Step.CLICK_LIKE, step);
    }

    @Test
    public void skipsLikeWhenAlreadyLiked() {
        EngagementPlanner.Step step = EngagementPlanner.decide(snap(
                true, false, DOUYIN, true, true, true,
                like(EngagementLabels.State.ON), none(),
                false, false, false, false, true, EngagementPlanner.Phase.LIKE));
        assertEquals(EngagementPlanner.Step.SKIP_LIKE_ALREADY, step);
    }

    @Test
    public void clicksFavoriteWhenNotSaved() {
        EngagementPlanner.Step step = EngagementPlanner.decide(snap(
                true, false, DOUYIN, true, true, true,
                none(), favorite(EngagementLabels.State.OFF),
                false, false, false, false, true, EngagementPlanner.Phase.FAVORITE));
        assertEquals(EngagementPlanner.Step.CLICK_FAVORITE, step);
    }

    @Test
    public void skipsFavoriteWhenAlreadySaved() {
        EngagementPlanner.Step step = EngagementPlanner.decide(snap(
                true, false, DOUYIN, true, true, true,
                none(), favorite(EngagementLabels.State.ON),
                false, false, false, false, true, EngagementPlanner.Phase.FAVORITE));
        assertEquals(EngagementPlanner.Step.SKIP_FAVORITE_ALREADY, step);
    }

    @Test
    public void skipsFavoriteWhenFolderPickerAmbiguous() {
        EngagementPlanner.Step step = EngagementPlanner.decide(snap(
                true, false, DOUYIN, true, true, true,
                none(), favorite(EngagementLabels.State.OFF),
                false, false, false, true, true, EngagementPlanner.Phase.FAVORITE));
        assertEquals(EngagementPlanner.Step.SKIP_FAVORITE_FOLDER_AMBIGUOUS, step);
    }

    @Test
    public void commentClicksSendWhenSendControlPresent() {
        EngagementPlanner.Step step = EngagementPlanner.decide(snap(
                true, false, DOUYIN, true, true, true,
                none(), none(),
                false, true, true, false, true, EngagementPlanner.Phase.COMMENT_SEND));
        assertEquals(EngagementPlanner.Step.CLICK_COMMENT_SEND, step);
    }

    @Test
    public void commentFillsWhenEditablePresent() {
        EngagementPlanner.Step step = EngagementPlanner.decide(snap(
                true, false, DOUYIN, true, true, true,
                none(), none(),
                false, true, true, false, true, EngagementPlanner.Phase.COMMENT_FILL));
        assertEquals(EngagementPlanner.Step.FILL_COMMENT, step);
    }

    @Test
    public void sendControlAloneCannotStartAComment() {
        EngagementPlanner.Step step = EngagementPlanner.decide(snap(
                true, false, DOUYIN, false, false, true, none(), none(),
                false, true, false, false, true, EngagementPlanner.Phase.LIKE));
        assertEquals(EngagementPlanner.Step.SKIP_COMMENT_MISSING, step);
        assertEquals(EngagementPlanner.Phase.COMMENT_DISMISS, EngagementPlanner.advanceAfterUnperformedStep(step));
    }

    @Test
    public void unrelatedEditableFieldCannotStartAComment() {
        assertEquals(EngagementPlanner.Step.SKIP_COMMENT_MISSING, EngagementPlanner.decide(snap(
                true, false, DOUYIN, false, false, true, none(), none(),
                false, true, true, false, true, EngagementPlanner.Phase.COMMENT_OPEN)));
        assertEquals(EngagementPlanner.Step.SKIP_COMMENT_MISSING, EngagementPlanner.decide(snap(
                true, false, DOUYIN, false, false, true, none(), none(),
                false, true, false, false, true, EngagementPlanner.Phase.COMMENT_SEND)));
    }

    @Test
    public void countedLabelsRespectExplicitLikeAndFavoriteState() {
        assertEquals(EngagementLabels.Kind.COMMENT_OPEN,
                EngagementLabels.classify("评论，1.2万条", null).kind);
        assertTrue(EngagementLabels.shouldActivate(
                EngagementLabels.classify("未点赞，1,234", null)));
        assertTrue(EngagementLabels.alreadyActive(
                EngagementLabels.classify("收藏 58，已收藏", null)));
        assertEquals(EngagementLabels.Kind.NONE,
                EngagementLabels.classify("这条有 123 人点赞", null).kind);
        assertEquals(EngagementLabels.Kind.NONE, EngagementLabels.classify("发布", null).kind);
        assertFalse(EngagementLabels.shouldActivate(
                EngagementLabels.classify("点赞 123，未点赞", "已点赞")));
        assertFalse(EngagementLabels.shouldActivate(
                EngagementLabels.classify("点赞 123", null)));
        assertEquals(EngagementPlanner.Step.SKIP_LIKE_UNKNOWN, EngagementPlanner.decide(snap(
                true, false, DOUYIN, true, false, false,
                EngagementLabels.classify("点赞 123", null), none(),
                false, false, false, false, false, EngagementPlanner.Phase.LIKE)));
    }

    @Test
    public void nonFirstPhasePackageDoesNotClickLike() {
        EngagementPlanner.Step step = EngagementPlanner.decide(snap(
                true, false, WECHAT, true, true, true,
                like(EngagementLabels.State.OFF), none(),
                false, false, false, false, true, EngagementPlanner.Phase.LIKE));
        // Policy refuses WeChat for all three actions; planner falls through to swipe.
        assertEquals(EngagementPlanner.Step.PROCEED_SWIPE, step);
        assertFalse(EngagementPolicy.allowsAutomatedAction(
                WECHAT, OWN, EngagementPolicy.Action.LIKE, true, 0, 5));
    }

    @Test
    public void notRunningBlocksAllEngagement() {
        EngagementPlanner.Step step = EngagementPlanner.decide(snap(
                false, false, DOUYIN, true, true, true,
                like(EngagementLabels.State.OFF), none(),
                false, false, false, false, true, EngagementPlanner.Phase.LIKE));
        assertEquals(EngagementPlanner.Step.BLOCKED, step);
    }

    @Test
    public void pausedBlocksAllEngagement() {
        EngagementPlanner.Step step = EngagementPlanner.decide(snap(
                true, true, DOUYIN, true, true, true,
                like(EngagementLabels.State.OFF), none(),
                false, false, false, false, true, EngagementPlanner.Phase.LIKE));
        assertEquals(EngagementPlanner.Step.BLOCKED, step);
    }

    @Test
    public void disabledTogglesSkipStraightToSwipe() {
        EngagementPlanner.Step step = EngagementPlanner.decide(snap(
                true, false, DOUYIN, false, false, false,
                like(EngagementLabels.State.OFF), favorite(EngagementLabels.State.OFF),
                true, true, true, false, true, EngagementPlanner.Phase.LIKE));
        assertEquals(EngagementPlanner.Step.PROCEED_SWIPE, step);
    }

    @Test
    public void policyAllowsFirstPhasePackages() {
        assertTrue(EngagementPolicy.allowsAutomatedAction(
                DOUYIN, OWN, EngagementPolicy.Action.LIKE, true, 0, 5));
        assertTrue(EngagementPolicy.allowsAutomatedAction(
                "com.smile.gifmaker", OWN, EngagementPolicy.Action.FAVORITE, true, 0, 5));
        assertTrue(EngagementPolicy.allowsAutomatedAction(
                "tv.danmaku.bili", OWN, EngagementPolicy.Action.COMMENT_SEND, true, 0, 5));
        assertTrue(EngagementPolicy.allowsAutomatedAction(
                "com.xingin.xhs", OWN, EngagementPolicy.Action.COMMENT_SEND, true, 0, 5));
        assertFalse(EngagementPolicy.allowsAutomatedAction(
                DOUYIN, OWN, EngagementPolicy.Action.COMMENT_ASSIST, true, 0, 5));
        assertFalse(EngagementPolicy.allowsAutomatedAction(
                DOUYIN, OWN, EngagementPolicy.Action.LIKE, false, 0, 5));
        assertFalse(EngagementPolicy.allowsAutomatedAction(
                DOUYIN, OWN, EngagementPolicy.Action.LIKE, true, 5, 5));
    }

    @Test
    public void labelsClassifyLikedAndUnliked() {
        assertTrue(EngagementLabels.alreadyActive(
                EngagementLabels.classify("已点赞", null)));
        assertTrue(EngagementLabels.shouldActivate(
                EngagementLabels.classify("点赞", "未点赞")));
        assertFalse(EngagementLabels.shouldActivate(
                EngagementLabels.classify("取消点赞", null)));
        assertTrue(EngagementLabels.alreadyActive(
                EngagementLabels.classify("已收藏", null)));
        assertEquals(EngagementLabels.Kind.COMMENT_SEND,
                EngagementLabels.classify("发送", null).kind);
        assertEquals(EngagementLabels.Kind.FOLDER_PICKER,
                EngagementLabels.classify("选择收藏夹", null).kind);
    }

    @Test
    public void advancePhasesMatchPipeline() {
        assertEquals(EngagementPlanner.Phase.FAVORITE,
                EngagementPlanner.advanceAfterAction(
                        EngagementPlanner.Phase.LIKE, EngagementPlanner.Step.CLICK_LIKE));
        assertEquals(EngagementPlanner.Phase.COMMENT_SEND,
                EngagementPlanner.advanceAfterAction(
                        EngagementPlanner.Phase.COMMENT_FILL, EngagementPlanner.Step.FILL_COMMENT));
        assertEquals(EngagementPlanner.Phase.COMMENT_DISMISS,
                EngagementPlanner.advanceAfterAction(
                        EngagementPlanner.Phase.COMMENT_SEND, EngagementPlanner.Step.CLICK_COMMENT_SEND));
    }

    @Test
    public void afterSendGoesToDismissNotDoneAndRetryFillWhenInputMissing() {
        EngagementPlanner.Snapshot openFill = new EngagementPlanner.Snapshot(
                true, false, DOUYIN, OWN, false, false, true,
                0, 0, 0, EngagementSession.MAX_ACTIONS_PER_SESSION,
                none(), none(), false, false, false, false, true,
                EngagementPlanner.Phase.COMMENT_FILL, true, 0, 0);
        assertEquals(EngagementPlanner.Step.RETRY_COMMENT_FILL, EngagementPlanner.decide(openFill));

        EngagementPlanner.Snapshot dismissNeeded = new EngagementPlanner.Snapshot(
                true, false, DOUYIN, OWN, false, false, false,
                0, 0, 0, EngagementSession.MAX_ACTIONS_PER_SESSION,
                none(), none(), false, true, true, false, true,
                EngagementPlanner.Phase.COMMENT_DISMISS, true, 0, 0);
        assertEquals(EngagementPlanner.Step.TAP_DISMISS_COMMENT,
                EngagementPlanner.decide(dismissNeeded));

        EngagementPlanner.Snapshot dismissDone = new EngagementPlanner.Snapshot(
                true, false, DOUYIN, OWN, false, false, false,
                0, 0, 0, EngagementSession.MAX_ACTIONS_PER_SESSION,
                none(), none(), false, true, true, false, true,
                EngagementPlanner.Phase.COMMENT_DISMISS, true, 0,
                CommentPanelPolicy.MAX_DISMISS_ATTEMPTS);
        assertEquals(EngagementPlanner.Step.PROCEED_SWIPE, EngagementPlanner.decide(dismissDone));
    }

    @Test
    public void disabledCommentsStillReachDismissPhaseForLeftoverSheet() {
        EngagementPlanner.Step step = EngagementPlanner.decide(new EngagementPlanner.Snapshot(
                true, false, DOUYIN, OWN, false, false, false,
                0, 0, 0, EngagementSession.MAX_ACTIONS_PER_SESSION,
                none(), none(), false, true, true, false, true,
                EngagementPlanner.Phase.LIKE, true, 0, 0));
        assertEquals(EngagementPlanner.Step.TAP_DISMISS_COMMENT, step);
    }
}

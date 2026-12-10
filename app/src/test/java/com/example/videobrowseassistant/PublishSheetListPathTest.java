package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Locks: while the Xiaohongshu publish sheet is open, list-card paths do not click
 * 从相册选择 / 相机 / 写文字, only 取消 is clicked, and the feed swipe is not blocked.
 */
public class PublishSheetListPathTest {
    private static final int WIDTH = 1080;
    private static final int HEIGHT = 2400;

    /** Rows modelled on the phone screenshot: 从相册选择 starts near 66% height, ~14% tall. */
    private static List<FeedLayoutPolicy.Card> publishSheetRows() {
        return Arrays.asList(
                card(0, 0, 1584, WIDTH, 1920, "从相册选择"),
                card(1, 0, 1920, WIDTH, 2112, "相机"),
                card(2, 0, 2112, WIDTH, 2256, "写文字"),
                card(3, 0, 2256, WIDTH, 2400, "取消"));
    }

    @Test
    public void publishSheetRowsAloneAreNotAListToOpen() {
        FeedLayoutPolicy.Decision decision = FeedLayoutPolicy.classify(
                WIDTH, HEIGHT, publishSheetRows(), Collections.emptySet());
        assertNotEquals(FeedLayoutPolicy.Kind.CARD_GRID, decision.kind);
        assertEquals(-1, decision.openSourceIndex);
        assertEquals(ListSwipeGatePolicy.Action.FALL_THROUGH, ListSwipeGatePolicy.choose(
                decision.kind, decision.openSourceIndex, 0));
    }

    @Test
    public void publishSheetOverTwoColumnDiscoverNeverOpensASheetRow() {
        List<FeedLayoutPolicy.Card> cards = Arrays.asList(
                card(0, 24, 280, 520, 980, "海边散步的一天"),
                card(1, 560, 280, 1056, 980, "城市夜景延时"),
                card(2, 0, 1584, WIDTH, 1920, "从相册选择"),
                card(3, 0, 1920, WIDTH, 2112, "相机"),
                card(4, 0, 2112, WIDTH, 2256, "写文字"),
                card(5, 0, 2256, WIDTH, 2400, "取消"));
        FeedLayoutPolicy.Decision decision = FeedLayoutPolicy.classify(
                WIDTH, HEIGHT, cards, Collections.emptySet());
        // Underlying discover grid may still be a grid, but the opened card is never a sheet row.
        if (decision.openSourceIndex >= 0) {
            String label = cards.get(decision.openSourceIndex).label;
            assertFalse(PublishSheetListPathPolicy.isPublishSheetCardLabel(label));
        }
    }

    @Test
    public void listPathBeforeCardClickGoesToCancelOnlyWhenSheetVisible() {
        assertEquals(PublishSheetListPathPolicy.ListPathAction.DISMISS_PUBLISH_SHEET_ONLY,
                PublishSheetListPathPolicy.beforeListCardPath(true));
        assertEquals(PublishSheetListPathPolicy.ListPathAction.RUN_LIST_PATH,
                PublishSheetListPathPolicy.beforeListCardPath(false));
        // Sheet handled: list path does not take over, so onTargetEvent does not cancel the swipe.
        assertFalse(PublishSheetListPathPolicy.listPathTakesOverAfterPublishSheet());
    }

    @Test
    public void onlyCancelIsClickedOnTheSheetAndBudgetIsRespected() {
        assertTrue(PublishSheetListPathPolicy.mayClickCancel(true, 0));
        assertTrue(PublishSheetListPathPolicy.mayClickCancel(
                true, PlatformPopupPolicy.MAX_DISMISS_ATTEMPTS_PER_VIDEO - 1));
        assertFalse(PublishSheetListPathPolicy.mayClickCancel(
                true, PlatformPopupPolicy.MAX_DISMISS_ATTEMPTS_PER_VIDEO));
        assertFalse(PublishSheetListPathPolicy.mayClickCancel(false, 0));

        assertTrue(PlatformPopupPolicy.shouldClickDismiss(
                true, true, true, "取消", null, true));
        assertFalse(PlatformPopupPolicy.shouldClickDismiss(
                true, true, true, "从相册选择", null, true));
        assertFalse(PlatformPopupPolicy.shouldClickDismiss(
                true, true, true, "相机", null, true));
        assertFalse(PlatformPopupPolicy.shouldClickDismiss(
                true, true, true, "写文字", null, true));
    }

    @Test
    public void sheetRowLabelsAreRecognizedAsNotFeedCards() {
        assertTrue(PublishSheetListPathPolicy.isPublishSheetCardLabel("从相册选择"));
        assertTrue(PublishSheetListPathPolicy.isPublishSheetCardLabel("相机"));
        assertTrue(PublishSheetListPathPolicy.isPublishSheetCardLabel("写文字"));
        assertTrue(PublishSheetListPathPolicy.isPublishSheetCardLabel("取消"));
        assertFalse(PublishSheetListPathPolicy.isPublishSheetCardLabel("海边散步的一天"));
        assertFalse(PublishSheetListPathPolicy.isPublishSheetCardLabel(""));
    }

    @Test
    public void noteCardTitledLikeASheetEntryHigherUpStaysACard() {
        // "直播" is a sheet-entry label, but a discover card in the upper half is a real card.
        List<FeedLayoutPolicy.Card> cards = Arrays.asList(
                card(0, 24, 280, 520, 980, "直播"),
                card(1, 560, 280, 1056, 980, "城市夜景延时"));
        FeedLayoutPolicy.Decision decision = FeedLayoutPolicy.classify(
                WIDTH, HEIGHT, cards, Collections.emptySet());
        assertEquals(FeedLayoutPolicy.Kind.CARD_GRID, decision.kind);
        assertEquals(0, decision.openSourceIndex);
        assertFalse(PublishSheetListPathPolicy.isPublishSheetRow(
                cards.get(0).bounds, WIDTH, HEIGHT, "直播"));
        assertTrue(PublishSheetListPathPolicy.isPublishSheetRow(
                new FeedLayoutPolicy.Bounds(0, 1584, WIDTH, 1920), WIDTH, HEIGHT, "从相册选择"));
    }

    private static FeedLayoutPolicy.Card card(int index, int left, int top, int right, int bottom,
                                              String label) {
        return new FeedLayoutPolicy.Card(index,
                new FeedLayoutPolicy.Bounds(left, top, right, bottom), label);
    }
}

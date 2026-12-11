package com.example.videobrowseassistant;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Locks bottom-nav / publish-FAB exclusion so Xiaohongshu's center "+" is never opened as a
 * card or treated as comment-send.
 */
public class BottomChromePolicyTest {
    private static final int WIDTH = 1080;
    private static final int HEIGHT = 2400;

    @Test
    public void centerPublishFabIsForbiddenEvenWithPublishLabel() {
        // Screenshot-scale +: ~13% wide, ~4% tall, bottom center.
        int left = 470;
        int top = 2260;
        int right = 610;
        int bottom = 2360;
        assertTrue(BottomChromePolicy.isForbiddenFeedCard(
                left, top, right, bottom, WIDTH, HEIGHT, "发布"));
        assertTrue(BottomChromePolicy.isForbiddenEngagementTarget(
                left, top, right, bottom, WIDTH, HEIGHT, "发布"));
        assertTrue(BottomChromePolicy.isForbiddenFeedCard(
                left, top, right, bottom, WIDTH, HEIGHT, ""));
        assertTrue(BottomChromePolicy.isForbiddenEngagementTarget(
                left, top, right, bottom, WIDTH, HEIGHT, "+"));
    }

    @Test
    public void bottomNavTabsAreForbiddenFeedCards() {
        assertTrue(BottomChromePolicy.isForbiddenFeedCard(
                40, 2260, 200, 2380, WIDTH, HEIGHT, "首页"));
        assertTrue(BottomChromePolicy.isForbiddenFeedCard(
                220, 2260, 380, 2380, WIDTH, HEIGHT, "发现"));
        assertTrue(BottomChromePolicy.isForbiddenFeedCard(
                700, 2260, 860, 2380, WIDTH, HEIGHT, "消息"));
        assertTrue(BottomChromePolicy.isForbiddenFeedCard(
                880, 2260, 1040, 2380, WIDTH, HEIGHT, "我"));
    }

    @Test
    public void realContentCardsAboveBottomBandStayAllowed() {
        assertFalse(BottomChromePolicy.isForbiddenFeedCard(
                24, 280, 520, 980, WIDTH, HEIGHT, "笔记标题很长"));
        assertFalse(BottomChromePolicy.isForbiddenEngagementTarget(
                960, 1100, 1060, 1220, WIDTH, HEIGHT, "点赞"));
    }

    @Test
    public void commentSendLabelAtBottomIsStillAllowedForEngagement() {
        // Composer send sits low; must not be blocked the way the publish FAB is.
        assertFalse(BottomChromePolicy.isForbiddenEngagementTarget(
                900, 2200, 1060, 2340, WIDTH, HEIGHT, "发送"));
        assertFalse(BottomChromePolicy.isForbiddenEngagementTarget(
                900, 2200, 1060, 2340, WIDTH, HEIGHT, "发送评论"));
        assertTrue(BottomChromePolicy.isCommentSendSafeLabel(
                BottomChromePolicy.normalizeLabel("发布评论")));
    }

    @Test
    public void publishFabIsNotChosenAsGridCardAmongDiscoverCards() {
        List<FeedLayoutPolicy.Card> cards = Arrays.asList(
                card(0, 24, 280, 520, 980, "左侧笔记"),
                card(1, 560, 280, 1056, 980, "右侧笔记"),
                card(2, 470, 2260, 610, 2360, "发布"));
        FeedLayoutPolicy.Decision decision = FeedLayoutPolicy.classify(
                WIDTH, HEIGHT, cards, Collections.<String>emptySet());
        assertEquals(FeedLayoutPolicy.Kind.CARD_GRID, decision.kind);
        assertEquals(0, decision.openSourceIndex);
        assertFalse("publish FAB must not be the opened card", decision.openSourceIndex == 2);
    }

    @Test
    public void visionTapInBottomBandIsRejected() {
        assertTrue(BottomChromePolicy.isForbiddenVisionTap(
                540f, 2300f, 0, 0, WIDTH, HEIGHT));
        assertFalse(BottomChromePolicy.isForbiddenVisionTap(
                540f, 1200f, 0, 0, WIDTH, HEIGHT));
    }

    private static FeedLayoutPolicy.Card card(int index, int left, int top, int right, int bottom,
                                              String label) {
        return new FeedLayoutPolicy.Card(index,
                new FeedLayoutPolicy.Bounds(left, top, right, bottom), label);
    }

    @Test
    public void offCenterPublishLabelInBottomBandIsStillForbidden() {
        assertTrue(BottomChromePolicy.isForbiddenEngagementTarget(
                800, 2260, 1000, 2360, WIDTH, HEIGHT, "发布"));
        assertFalse(BottomChromePolicy.isForbiddenEngagementTarget(
                800, 2260, 1000, 2360, WIDTH, HEIGHT, "发送"));
    }
}

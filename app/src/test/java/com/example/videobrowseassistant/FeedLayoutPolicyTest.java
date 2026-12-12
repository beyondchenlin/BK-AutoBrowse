package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Card geometry, not widget class name, separates a grid from a full-screen vertical feed.
 */
public class FeedLayoutPolicyTest {
    private static final int WIDTH = 1080;
    private static final int HEIGHT = 2400;

    @Test
    public void douyinFullScreenFeedIsNotACardGrid() {
        FeedLayoutPolicy.Card wrapper = card(0, 0, 0, WIDTH, HEIGHT, "");
        FeedLayoutPolicy.Card player = card(1, 0, 80, WIDTH, 2200, "");
        FeedLayoutPolicy.Card peek = card(2, 0, 2200, WIDTH, HEIGHT, "");
        FeedLayoutPolicy.Card like = card(3, 960, 1100, 1060, 1220, "点赞");
        FeedLayoutPolicy.Card comment = card(4, 960, 1280, 1060, 1400, "评论");
        FeedLayoutPolicy.Decision decision = FeedLayoutPolicy.classify(
                WIDTH, HEIGHT, Arrays.asList(wrapper, player, peek, like, comment),
                Collections.emptySet());

        assertEquals(FeedLayoutPolicy.Kind.FULLSCREEN_PLAYER, decision.kind);
        assertEquals(-1, decision.openSourceIndex);
        assertFalse(decision.reason.contains("grid"));
    }

    @Test
    public void twoColumnGridOpensTheFirstUnopenedCard() {
        List<FeedLayoutPolicy.Card> cards = Arrays.asList(
                card(0, 0, 0, WIDTH, HEIGHT, ""),
                card(1, 24, 280, 520, 980, "海边散步的一天"),
                card(2, 560, 280, 1056, 980, "城市夜景延时"),
                card(3, 24, 1020, 520, 1720, "厨房小实验"),
                card(4, 560, 1020, 1056, 1720, "书桌改造记录"));
        FeedLayoutPolicy.Decision first = FeedLayoutPolicy.classify(
                WIDTH, HEIGHT, cards, Collections.emptySet());
        assertEquals(FeedLayoutPolicy.Kind.CARD_GRID, first.kind);
        assertEquals(1, first.openSourceIndex);
        assertEquals("t:海边散步的一天", first.openKey);

        Set<String> opened = new LinkedHashSet<>();
        opened.add(first.openKey);
        FeedLayoutPolicy.Decision second = FeedLayoutPolicy.classify(WIDTH, HEIGHT, cards, opened);
        assertEquals(FeedLayoutPolicy.Kind.CARD_GRID, second.kind);
        assertEquals(2, second.openSourceIndex);
        assertEquals("t:城市夜景延时", second.openKey);
    }

    @Test
    public void xhsRecognizesStaggeredColumnsAndKeepsWideHeaderOutOfTheClickTargets() {
        List<FeedLayoutPolicy.Card> cards = Arrays.asList(
                card(0, 20, 50, 1060, 400, "首页横向内容"),
                card(1, 24, 430, 520, 1660, "左侧长帖"),
                card(2, 556, 950, 1056, 1330, "右侧短帖"));
        FeedLayoutPolicy.Decision ordinary = FeedLayoutPolicy.classify(
                WIDTH, HEIGHT, cards, Collections.emptySet());
        assertEquals(FeedLayoutPolicy.Kind.UNKNOWN, ordinary.kind);

        FeedLayoutPolicy.Decision xhs = FeedLayoutPolicy.classify(Platform.REDNOTE.packageName,
                WIDTH, HEIGHT, cards, Collections.emptySet());
        assertEquals(FeedLayoutPolicy.Kind.CARD_GRID, xhs.kind);
        assertTrue(xhs.xhsColumnGrid);
        assertEquals(1, xhs.openSourceIndex);

        FeedLayoutPolicy.Decision exhausted = FeedLayoutPolicy.classify(Platform.REDNOTE.packageName,
                WIDTH, HEIGHT, cards, new LinkedHashSet<>(Arrays.asList("t:左侧长帖", "t:右侧短帖")));
        assertEquals(-1, exhausted.openSourceIndex);
    }

    @Test
    public void singleColumnShortCardsAreAGridAndPositionKeysStayStable() {
        FeedLayoutPolicy.Card upper = card(0, 40, 200, 1040, 700, "");
        FeedLayoutPolicy.Card lower = card(1, 40, 740, 1040, 1240, "");
        FeedLayoutPolicy.Decision decision = FeedLayoutPolicy.classify(
                WIDTH, HEIGHT, Arrays.asList(upper, lower), Collections.emptySet());
        assertEquals(FeedLayoutPolicy.Kind.CARD_GRID, decision.kind);
        assertEquals(0, decision.openSourceIndex);

        FeedLayoutPolicy.Card shifted = card(0, 48, 210, 1032, 710, "");
        assertEquals(FeedLayoutPolicy.cardKey(upper, WIDTH, HEIGHT),
                FeedLayoutPolicy.cardKey(shifted, WIDTH, HEIGHT));
    }

    @Test
    public void bilibiliRecognizesCompactCardsRatherThanSelectingWideHeader() {
        List<FeedLayoutPolicy.Card> cards = Arrays.asList(
                card(0, 0, 0, WIDTH, 1450, ""),
                card(1, 24, 420, 520, 640, "左边视频"),
                card(2, 556, 435, 1056, 655, "右边视频"));
        FeedLayoutPolicy.Decision decision = FeedLayoutPolicy.classify(Platform.BILIBILI.packageName,
                WIDTH, HEIGHT, cards, Collections.emptySet());
        assertEquals(FeedLayoutPolicy.Kind.CARD_GRID, decision.kind);
        assertEquals(1, decision.openSourceIndex);
        assertFalse(decision.xhsColumnGrid);
    }

    @Test
    public void detailNeedsContentEvidenceAndCommentsExtendTheReadingTime() {
        assertFalse(ListReadingPolicy.confirmsDetail(FeedLayoutPolicy.Kind.UNKNOWN, true, false, false, false));
        assertFalse(ListReadingPolicy.confirmsDetail(FeedLayoutPolicy.Kind.CARD_GRID, true, true, true, false));
        assertFalse(ListReadingPolicy.confirmsDetail(FeedLayoutPolicy.Kind.UNKNOWN, true, true, true, true));
        assertTrue(ListReadingPolicy.confirmsDetail(FeedLayoutPolicy.Kind.UNKNOWN, true, false, true, false));
        assertTrue(ListReadingPolicy.explicitlyEmpty("评论 0"));
        assertTrue(ListReadingPolicy.hasCommentCount("全部评论（12）"));
        assertFalse(ListReadingPolicy.isCommentsHeading("评论 12"));
        java.util.Random random = new java.util.Random(71);
        for (int index = 0; index < 30; index++) {
            int shorter = ListReadingPolicy.readingSeconds(false, random);
            int longer = ListReadingPolicy.readingSeconds(true, random);
            assertTrue(shorter >= 10 && shorter <= 16);
            assertTrue(longer >= 18 && longer <= 28);
        }
    }

    @Test
    public void onePartialPlayerIsNotTreatedAsAList() {
        FeedLayoutPolicy.Card player = card(0, 0, 120, WIDTH, 1080, "正在播放");
        FeedLayoutPolicy.Decision decision = FeedLayoutPolicy.classify(
                WIDTH, HEIGHT, Collections.singletonList(player), Collections.emptySet());
        assertEquals(FeedLayoutPolicy.Kind.UNKNOWN, decision.kind);
        assertEquals(-1, decision.openSourceIndex);
    }

    @Test
    public void tinyControlsAloneDoNotOpenAnything() {
        FeedLayoutPolicy.Decision decision = FeedLayoutPolicy.classify(WIDTH, HEIGHT, Arrays.asList(
                card(0, 40, 80, 160, 200, "搜索"),
                card(1, 900, 2100, 1040, 2240, "我的")), Collections.emptySet());
        assertEquals(FeedLayoutPolicy.Kind.UNKNOWN, decision.kind);
    }

    @Test
    public void exhaustedGridDoesNotInventAnotherCard() {
        FeedLayoutPolicy.Card left = card(0, 24, 280, 520, 980, "同一条标题");
        FeedLayoutPolicy.Card right = card(1, 560, 280, 1056, 980, "另一条标题");
        Set<String> opened = new LinkedHashSet<>(Arrays.asList("t:同一条标题", "t:另一条标题"));
        FeedLayoutPolicy.Decision decision = FeedLayoutPolicy.classify(
                WIDTH, HEIGHT, Arrays.asList(left, right), opened);
        assertEquals(FeedLayoutPolicy.Kind.CARD_GRID, decision.kind);
        assertEquals(-1, decision.openSourceIndex);
        assertTrue(decision.openKey.isEmpty());
    }

    @Test
    public void topLeftChromeIsSmallAndLabeledBackIsExact() {
        assertTrue(FeedLayoutPolicy.isTopLeftBackChrome(
                new FeedLayoutPolicy.Bounds(24, 80, 120, 176), WIDTH, HEIGHT));
        assertFalse(FeedLayoutPolicy.isTopLeftBackChrome(
                new FeedLayoutPolicy.Bounds(800, 80, 1000, 200), WIDTH, HEIGHT));
        assertTrue(ListDetailNavigationPolicy.isBackLabel("返回"));
        assertTrue(ListDetailNavigationPolicy.isBackLabel(" Back "));
        assertFalse(ListDetailNavigationPolicy.isBackLabel("退出"));
        assertFalse(ListDetailNavigationPolicy.isBackLabel("关闭"));
        assertFalse(ListDetailNavigationPolicy.isBackLabel("返回首页去看看别的"));
    }

    @Test
    public void returnToListRequiresAConfirmedDetailAndNeverClosesComments() {
        assertEquals(ListDetailNavigationPolicy.Action.NONE, ListDetailNavigationPolicy.choose(
                false, false, true, true, true, false, 0));
        assertEquals(ListDetailNavigationPolicy.Action.NONE, ListDetailNavigationPolicy.choose(
                true, true, false, true, true, false, 0));
        assertEquals(ListDetailNavigationPolicy.Action.NONE, ListDetailNavigationPolicy.choose(
                true, false, true, true, true, true, 0));
        assertEquals(ListDetailNavigationPolicy.Action.CLICK_LABELED_BACK,
                ListDetailNavigationPolicy.choose(true, false, true, true, true, false, 0));
        assertEquals(ListDetailNavigationPolicy.Action.CLICK_TOP_LEFT,
                ListDetailNavigationPolicy.choose(true, false, true, false, true, false, 0));
        assertEquals(ListDetailNavigationPolicy.Action.PRESS_BACK,
                ListDetailNavigationPolicy.choose(true, false, true, false, false, false, 0));
        assertEquals(ListDetailNavigationPolicy.Action.NONE, ListDetailNavigationPolicy.choose(
                true, false, false, false, true, false, 0));
        assertEquals(ListDetailNavigationPolicy.Action.NONE, ListDetailNavigationPolicy.choose(
                true, false, true, true, true, false, 1));
    }

    private static FeedLayoutPolicy.Card card(int index, int left, int top, int right, int bottom,
                                              String label) {
        return new FeedLayoutPolicy.Card(index,
                new FeedLayoutPolicy.Bounds(left, top, right, bottom), label);
    }
}

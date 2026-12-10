package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class CloneChooserPolicyTest {
    private static final int WIDTH = 1080;
    private static final int HEIGHT = 2400;
    private static final String TITLE = "选择要打开的应用";

    @Test
    public void firstLaunchPicksTheRequestedSideAndTheNextLaunchSwaps() {
        CloneChooserPolicy.Decision first = evaluate(TITLE, icons("抖音", "抖音"),
                CloneChooserPolicy.Side.UNSET, true);
        assertTrue(first.click);
        assertEquals(CloneChooserPolicy.Side.LEFT, first.side);
        assertEquals(0, first.iconIndex);

        CloneChooserPolicy.Decision swapped = evaluate(TITLE, icons("抖音", "抖音"),
                CloneChooserPolicy.Side.LEFT, true);
        assertEquals(CloneChooserPolicy.Side.RIGHT, swapped.side);
        assertEquals(1, swapped.iconIndex);

        CloneChooserPolicy.Decision back = evaluate(TITLE, icons("抖音", "抖音"),
                CloneChooserPolicy.Side.RIGHT, false);
        assertEquals(CloneChooserPolicy.Side.LEFT, back.side);
        assertEquals(0, back.iconIndex);
    }

    @Test
    public void rightIconListedFirstStillClicksTheRememberedSide() {
        CloneChooserPolicy.Icon right = icon(660, 900, 900, 1140, "抖音");
        CloneChooserPolicy.Icon left = icon(180, 900, 420, 1140, "抖音(分身)");
        CloneChooserPolicy.Decision decision = CloneChooserPolicy.evaluate(
                "com.android.intentresolver", TITLE, "com.ss.android.ugc.aweme",
                "com.bk.autobrowse", Arrays.asList(right, left), WIDTH, HEIGHT,
                CloneChooserPolicy.Side.UNSET, true);
        assertTrue(decision.click);
        assertEquals(CloneChooserPolicy.Side.LEFT, decision.side);
        assertEquals(1, decision.iconIndex);
        assertTrue(CloneChooserPolicy.sameAppLabels("抖音", "抖音(分身)"));
        assertTrue(CloneChooserPolicy.sameAppLabels("快手", "快手（双开）"));
    }

    @Test
    public void missingChooserOrDifferentAppsAreNotRecordedAsAChoice() {
        assertFalse(evaluate("", icons("抖音", "抖音"),
                CloneChooserPolicy.Side.UNSET, true).click);
        assertFalse(evaluate("打开方式", icons("抖音", "快手"),
                CloneChooserPolicy.Side.UNSET, true).click);
        assertFalse(evaluate(TITLE, icons("抖音", "快手"),
                CloneChooserPolicy.Side.UNSET, false).click);
        assertFalse(evaluate(TITLE, Collections.singletonList(icon(180, 900, 420, 1140, "抖音")),
                CloneChooserPolicy.Side.UNSET, true).click);
        assertFalse(evaluate(TITLE, Arrays.asList(
                icon(80, 900, 280, 1100, "抖音"),
                icon(400, 900, 600, 1100, "抖音"),
                icon(760, 900, 960, 1100, "抖音")),
                CloneChooserPolicy.Side.UNSET, true).click);
        assertFalse(evaluate(TITLE, icons("", ""),
                CloneChooserPolicy.Side.UNSET, true).click);
        CloneChooserPolicy.Decision withButton = evaluate(TITLE, Arrays.asList(
                icon(180, 900, 420, 1140, "抖音"),
                icon(660, 900, 900, 1140, "抖音"),
                icon(80, 1900, 1000, 2050, "始终")),
                CloneChooserPolicy.Side.UNSET, true);
        assertTrue(withButton.click);
        assertEquals(0, withButton.iconIndex);
        CloneChooserPolicy.Decision insideApp = CloneChooserPolicy.evaluate(
                "com.ss.android.ugc.aweme", TITLE, "com.ss.android.ugc.aweme",
                "com.bk.autobrowse", icons("抖音", "抖音"), WIDTH, HEIGHT,
                CloneChooserPolicy.Side.UNSET, true);
        assertFalse(insideApp.click);
        assertEquals(CloneChooserPolicy.Side.UNSET, insideApp.side);
    }

    @Test
    public void memoryRoundTripDoesNotInventASide() {
        assertEquals("", CloneChooserMemory.preferenceKey(""));
        assertEquals("", CloneChooserMemory.preferenceKey("com.bad/name"));
        assertEquals("clone_chooser_last_side.com.ss.android.ugc.aweme",
                CloneChooserMemory.preferenceKey("com.ss.android.ugc.aweme"));
        assertEquals("", CloneChooserMemory.encode(CloneChooserPolicy.Side.UNSET));
        assertEquals("left", CloneChooserMemory.encode(CloneChooserPolicy.Side.LEFT));
        assertEquals("right", CloneChooserMemory.encode(CloneChooserPolicy.Side.RIGHT));
        assertEquals(CloneChooserPolicy.Side.UNSET, CloneChooserMemory.decode(null));
        assertEquals(CloneChooserPolicy.Side.UNSET, CloneChooserMemory.decode(""));
        assertEquals(CloneChooserPolicy.Side.LEFT, CloneChooserMemory.decode("left"));
        assertEquals(CloneChooserPolicy.Side.RIGHT, CloneChooserMemory.decode("right"));
        assertEquals(CloneChooserPolicy.Side.RIGHT,
                CloneChooserPolicy.opposite(CloneChooserPolicy.Side.LEFT));
    }

    private static CloneChooserPolicy.Decision evaluate(String title,
                                                        java.util.List<CloneChooserPolicy.Icon> icons,
                                                        CloneChooserPolicy.Side last,
                                                        boolean preferLeft) {
        return CloneChooserPolicy.evaluate("android", title, "com.ss.android.ugc.aweme",
                "com.bk.autobrowse", icons, WIDTH, HEIGHT, last, preferLeft);
    }

    private static java.util.List<CloneChooserPolicy.Icon> icons(String leftLabel, String rightLabel) {
        return Arrays.asList(
                icon(180, 900, 420, 1140, leftLabel),
                icon(660, 900, 900, 1140, rightLabel));
    }

    private static CloneChooserPolicy.Icon icon(int left, int top, int right, int bottom,
                                                String label) {
        return new CloneChooserPolicy.Icon(left, top, right, bottom, label);
    }

    @Test
    public void openMethodTitleWithTwoXiaohongshuIconsIsACloneChooser() {
        CloneChooserPolicy.Decision decision = evaluate("打开方式", icons("小红书", "小红书(分身)"),
                CloneChooserPolicy.Side.UNSET, true);
        assertTrue(decision.click);
    }

}

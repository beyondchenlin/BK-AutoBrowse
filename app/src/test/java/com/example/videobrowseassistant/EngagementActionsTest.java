package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@SuppressWarnings("deprecation")
public class EngagementActionsTest {
    @Test
    public void usesExplicitStandardClickLabelWhenTheDescriptionIsOnlyACount() {
        String target = Platform.DOUYIN.packageName;
        AccessibilityNodeInfo node = control(target, "1.2万", AccessibilityNodeInfo.ACTION_CLICK, "未点赞");
        node.setViewIdResourceName(target + ":id/simulated_button");
        EngagementActions.Scan scan = EngagementActions.scan(node, target, new AccessibilityReadBudget());
        try {
            assertNotNull(scan.likeNode);
            assertTrue(EngagementLabels.shouldActivate(scan.like));
            assertEquals(1, scan.countOnlyNodes);
            assertEquals(1, scan.labeledClickNodes);
            assertEquals(1, scan.clickableNodesWithId);
            assertFalse(scan.diagnosticCounts().contains("simulated_button"));
            assertFalse(scan.diagnosticCounts().contains("1.2万"));
        } finally {
            scan.recycleOwned();
            ContentScanner.recycle(node);
        }
    }

    @Test
    public void mergedNoteCardAndCustomActionAloneDoNotBecomeLikeButtons() {
        String target = Platform.REDNOTE.packageName;
        AccessibilityNodeInfo node = control(target, "客厅改造，分享装修心得，344 个赞",
                AccessibilityNodeInfo.ACTION_CLICK, "打开笔记");
        node.addAction(new AccessibilityNodeInfo.AccessibilityAction(0x01000001, "点赞"));
        EngagementActions.Scan scan = EngagementActions.scan(node, target, new AccessibilityReadBudget());
        try {
            assertEquals(0, scan.likeMatches);
            assertNull(scan.likeNode);
            assertNull(scan.commentOpenNode);
        } finally {
            scan.recycleOwned();
            ContentScanner.recycle(node);
        }
    }

    @Test
    public void conflictingClickLabelAndCheckedStateBlockToggle() {
        String target = Platform.KUAISHOU.packageName;
        AccessibilityNodeInfo node = control(target, "收藏", AccessibilityNodeInfo.ACTION_CLICK, "未收藏");
        node.setCheckable(true);
        node.setChecked(true);
        EngagementActions.Scan scan = EngagementActions.scan(node, target, new AccessibilityReadBudget());
        try {
            assertEquals(EngagementLabels.State.CONFLICT, scan.favorite.state);
            assertFalse(EngagementLabels.shouldActivate(scan.favorite));
        } finally {
            scan.recycleOwned();
            ContentScanner.recycle(node);
        }
    }

    @Test
    public void labeledNodeMustAdvertiseClickForItself() {
        String target = Platform.REDNOTE.packageName;
        AccessibilityNodeInfo node = control(target, "未点赞", AccessibilityNodeInfo.ACTION_LONG_CLICK, "打开菜单");
        node.setClickable(true);
        EngagementActions.Scan scan = EngagementActions.scan(node, target, new AccessibilityReadBudget());
        try {
            assertEquals(1, scan.likeMatches);
            assertNull(scan.likeNode);
        } finally {
            scan.recycleOwned();
            ContentScanner.recycle(node);
        }
    }

    @Test
    public void clickLabelForOpeningNoteDoesNotUseTheLikeDescription() {
        String target = Platform.REDNOTE.packageName;
        AccessibilityNodeInfo node = control(target, "未点赞", AccessibilityNodeInfo.ACTION_CLICK, "打开笔记");
        EngagementActions.Scan scan = EngagementActions.scan(node, target, new AccessibilityReadBudget());
        try {
            assertEquals(1, scan.likeMatches);
            assertNull(scan.likeNode);
        } finally {
            scan.recycleOwned();
            ContentScanner.recycle(node);
        }
    }

    @Test
    public void commentFillOnlySetsTextOnAnEmptyEditorWithTheAdvertisedAction() {
        AccessibilityNodeInfo editor = AccessibilityNodeInfo.obtain();
        editor.setEnabled(true);
        editor.setVisibleToUser(true);
        editor.setEditable(true);
        List<Integer> actions = new ArrayList<>();
        Shadows.shadowOf(editor).setOnPerformActionListener((action, arguments) -> actions.add(action));
        try {
            assertFalse(EngagementActions.fillEditable(editor, "测试评论"));
            editor.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT);
            editor.setText("用户原来的草稿");
            assertFalse(EngagementActions.fillEditable(editor, "测试评论"));
            assertTrue(actions.isEmpty());
            editor.setText("写评论");
            editor.setShowingHintText(true);
            assertTrue(EngagementActions.fillEditable(editor, "测试评论"));
            assertEquals(List.of(AccessibilityNodeInfo.ACTION_SET_TEXT), actions);
        } finally {
            ContentScanner.recycle(editor);
        }
    }

    @Test
    public void controlProbeReportsOnlyLayoutAndStaticMetadata() {
        String target = Platform.DOUYIN.packageName;
        AccessibilityNodeInfo node = control(target, "页面上不应分享的字",
                AccessibilityNodeInfo.ACTION_CLICK, "页面上不应分享的动作");
        node.setBoundsInScreen(new Rect(780, 960, 980, 1160));
        node.setViewIdResourceName(target + ":id/control123");
        node.setCheckable(true);
        node.setChecked(true);
        InteractionControlProbe probe = new InteractionControlProbe(target, new Rect(0, 0, 1000, 2000));
        try {
            probe.observe(node, node.getContentDescription(), "不应分享的状态");
            assertTrue(probe.describe().contains("control123 x=88 y=53 w=20 h=10"));
            assertTrue(probe.describe().contains("click=1 enabled=1 checked=on"));
            assertFalse(probe.describe().contains("不应分享"));

            node.setViewIdResourceName("another.app:id/unrelated");
            probe.observe(node, node.getContentDescription(), null);
            assertFalse(probe.describe().contains("unrelated"));
        } finally {
            ContentScanner.recycle(node);
        }
    }

    @Test
    public void douyinSampleFindsCommentAndPreservesUnknownToggleStates() {
        assertDouyinRail("41.4.0 (410401)", false, BuildConfig.DEBUG);
    }

    @Test
    public void douyinTalkBackRecognizesTheReportedLikeAndFavoriteLabels() {
        assertSpokenToggle(Platform.DOUYIN, "未点赞 喜欢1.9万 按钮", null, 1040,
                EngagementLabels.Kind.LIKE, EngagementLabels.State.OFF);
        assertSpokenToggle(Platform.DOUYIN, "未选中 收藏2038 按钮，点按两次可以激活", null, 1360,
                EngagementLabels.Kind.FAVORITE, EngagementLabels.State.OFF);
        assertSpokenToggle(Platform.DOUYIN, "喜欢 1.9万", "已点赞", 1040,
                EngagementLabels.Kind.LIKE, EngagementLabels.State.ON);
        assertSpokenToggle(Platform.DOUYIN, "收藏2038", "已选中", 1360,
                EngagementLabels.Kind.FAVORITE, EngagementLabels.State.ON);
    }

    @Test
    public void douyinTalkBackRequiresExplicitConsistentStateInTheVideoRail() {
        assertSpokenToggle(Platform.DOUYIN, "喜欢1.9万 按钮", null, 1040,
                EngagementLabels.Kind.LIKE, EngagementLabels.State.UNKNOWN);
        assertSpokenToggle(Platform.DOUYIN, "未点赞 喜欢1.9万 按钮", "已点赞", 1040,
                EngagementLabels.Kind.LIKE, EngagementLabels.State.CONFLICT);
        assertSpokenToggle(Platform.DOUYIN, "未选中 收藏2038 按钮，点按两次可以激活", null, 1840,
                EngagementLabels.Kind.NONE, EngagementLabels.State.UNKNOWN);
    }

    @Test
    public void kuaishouSpokenLikeUsesTheExplicitState() {
        assertSpokenToggle(Platform.KUAISHOU, "未点赞  点赞3531 点按两次即可激活", null, 1040,
                EngagementLabels.Kind.LIKE, EngagementLabels.State.OFF);
        assertSpokenToggle(Platform.KUAISHOU, "已点赞  点赞3531 点按两次即可激活", null, 1040,
                EngagementLabels.Kind.LIKE, EngagementLabels.State.ON);
    }

    @Test
    public void kuaishouChoosesTheUniqueCommentAndFavoriteOnTheVideoRail() {
        assertKuaishouDuplicates(true, false, true);
    }

    @Test
    public void scansWideParentsWithinTheOverallNodeBudget() {
        String target = Platform.KUAISHOU.packageName;
        AccessibilityNodeInfo root = AccessibilityNodeInfo.obtain();
        root.setPackageName(target);
        root.setBoundsInScreen(new Rect(0, 0, 1000, 2000));
        root.setVisibleToUser(true);
        List<AccessibilityNodeInfo> nodes = new ArrayList<>();
        for (int index = 0; index < 40; index++) {
            AccessibilityNodeInfo child = AccessibilityNodeInfo.obtain();
            child.setPackageName(target);
            Shadows.shadowOf(root).addChild(child);
            nodes.add(child);
        }
        nodes.add(addKuaishouControl(root, "查看评论", "late_comment", 910, 1190));
        EngagementActions.Scan scan = EngagementActions.scan(root, target, new AccessibilityReadBudget());
        try {
            assertFalse(scan.partial);
            assertFalse(scan.nodeLimitReached);
            assertEquals(target + ":id/late_comment", scan.commentOpenNode.getViewIdResourceName());
        } finally {
            scan.recycleOwned();
            for (AccessibilityNodeInfo node : nodes) {
                ContentScanner.recycle(node);
            }
            ContentScanner.recycle(root);
        }
    }

    @Test
    public void kuaishouLeavesDuplicatesUnresolvedWithoutAUniqueRailMatch() {
        assertKuaishouDuplicates(true, true, false);
        assertKuaishouDuplicates(false, false, false);
    }

    private static void assertKuaishouDuplicates(boolean anchor, boolean secondInRail, boolean matched) {
        String target = Platform.KUAISHOU.packageName;
        AccessibilityNodeInfo root = AccessibilityNodeInfo.obtain();
        root.setPackageName(target);
        root.setBoundsInScreen(new Rect(0, 0, 1000, 2000));
        root.setVisibleToUser(true);
        List<AccessibilityNodeInfo> nodes = new ArrayList<>();
        if (anchor) {
            nodes.add(addKuaishouControl(root, "点赞3531", "like_anchor", 910, 1040));
        }
        nodes.add(addKuaishouControl(root, "查看评论", "rail_comment", 910, 1190));
        nodes.add(addKuaishouControl(root, "未收藏 收藏2038", "rail_favorite", 910, 1320));
        int otherX = secondInRail ? 880 : 350;
        nodes.add(addKuaishouControl(root, "评论", "other_comment", otherX, 1460));
        nodes.add(addKuaishouControl(root, "取消收藏", "other_favorite", otherX, 1590));
        EngagementActions.Scan scan = EngagementActions.scan(root, target, new AccessibilityReadBudget());
        try {
            assertEquals(2, scan.commentOpenMatches);
            assertEquals(2, scan.favoriteMatches);
            assertEquals(2, scan.commentOpenDirectMatches);
            assertEquals(2, scan.favoriteDirectMatches);
            assertEquals(matched, scan.kuaishouCommentFromRail);
            assertEquals(matched, scan.kuaishouFavoriteFromRail);
            if (matched) {
                assertEquals(target + ":id/rail_comment", scan.commentOpenNode.getViewIdResourceName());
                assertEquals(target + ":id/rail_favorite", scan.favoriteNode.getViewIdResourceName());
                assertTrue(EngagementLabels.shouldActivate(scan.favorite));
            } else {
                assertNull(scan.commentOpenNode);
                assertNull(scan.favoriteNode);
            }
        } finally {
            scan.recycleOwned();
            for (AccessibilityNodeInfo node : nodes) {
                ContentScanner.recycle(node);
            }
            ContentScanner.recycle(root);
        }
    }

    private static AccessibilityNodeInfo addKuaishouControl(
            AccessibilityNodeInfo root, String description, String id, int x, int y) {
        String target = Platform.KUAISHOU.packageName;
        AccessibilityNodeInfo node = control(target, description, AccessibilityNodeInfo.ACTION_CLICK, null);
        node.setBoundsInScreen(new Rect(x - 80, y - 70, x + 80, y + 70));
        node.setViewIdResourceName(target + ":id/" + id);
        Shadows.shadowOf(root).addChild(node);
        return node;
    }

    @Test
    public void xiaohongshuSpokenLikeCountDoesNotProveToggleState() {
        assertSpokenToggle(Platform.REDNOTE, "点赞7367 点赞两次即可激活，", null, 1040,
                EngagementLabels.Kind.LIKE, EngagementLabels.State.UNKNOWN);
        assertSpokenToggle(Platform.REDNOTE, "点赞7367 点按两次即可激活", "已点赞", 1040,
                EngagementLabels.Kind.LIKE, EngagementLabels.State.ON);
        assertSpokenToggle(Platform.REDNOTE, "作者分享笔记，点赞7367 点按两次即可激活", null, 1040,
                EngagementLabels.Kind.NONE, EngagementLabels.State.UNKNOWN);
    }

    private static void assertSpokenToggle(Platform platform, String label, String state, int centerY,
                                           EngagementLabels.Kind expectedKind, EngagementLabels.State expectedState) {
        String target = platform.packageName;
        AccessibilityNodeInfo root = AccessibilityNodeInfo.obtain();
        root.setPackageName(target);
        root.setBoundsInScreen(new Rect(0, 0, 1000, 2000));
        root.setVisibleToUser(true);
        AccessibilityNodeInfo node = control(target, label, AccessibilityNodeInfo.ACTION_CLICK, null);
        node.setBoundsInScreen(new Rect(830, centerY - 80, 990, centerY + 80));
        node.setStateDescription(state);
        Shadows.shadowOf(root).addChild(node);
        EngagementActions.Scan scan = EngagementActions.scan(root, target, "41.5.0 (41500001)",
                new AccessibilityReadBudget());
        try {
            EngagementLabels.Control found = expectedKind == EngagementLabels.Kind.LIKE ? scan.like : scan.favorite;
            assertEquals(expectedKind, found.kind);
            assertEquals(expectedState, found.state);
            assertEquals(expectedState == EngagementLabels.State.OFF, EngagementLabels.shouldActivate(found));
        } finally {
            scan.recycleOwned();
            ContentScanner.recycle(node);
            ContentScanner.recycle(root);
        }
    }

    @Test
    public void douyinRailRefusesOtherBuildsAndDuplicatedControls() {
        assertDouyinRail("41.4.0 (41409900)", false, false);
        assertDouyinRail("41.4.0 (410401)", true, false);
    }

    private static void assertDouyinRail(String version, boolean duplicate, boolean matched) {
        String target = Platform.DOUYIN.packageName;
        AccessibilityNodeInfo root = AccessibilityNodeInfo.obtain();
        root.setPackageName(target);
        root.setBoundsInScreen(new Rect(0, 0, 1000, 2000));
        root.setVisibleToUser(true);
        List<AccessibilityNodeInfo> nodes = new ArrayList<>();
        String[] ids = {"user_avatar", "gt3", "e54", "d_b", "zso"};
        int[] center = {860, 1040, 1200, 1360, 1540};
        for (int index = 0; index < ids.length; index++) {
            nodes.add(addRailControl(root, target, ids[index], center[index]));
        }
        if (duplicate) {
            nodes.add(addRailControl(root, target, "e54", 1200));
        }
        EngagementActions.Scan scan = EngagementActions.scan(root, target, version, new AccessibilityReadBudget());
        try {
            assertEquals(matched, scan.versionedDouyinRail);
            assertEquals(matched, scan.versionedCommentEntry);
            assertEquals(matched, scan.commentOpenNode != null);
            assertFalse(EngagementLabels.shouldActivate(scan.like));
            assertFalse(EngagementLabels.shouldActivate(scan.favorite));
            if (matched) {
                assertEquals(EngagementLabels.Kind.LIKE, scan.like.kind);
                assertEquals(EngagementLabels.Kind.FAVORITE, scan.favorite.kind);
                assertEquals(target + ":id/e54", scan.commentOpenNode.getViewIdResourceName());
            }
        } finally {
            scan.recycleOwned();
            for (AccessibilityNodeInfo node : nodes) {
                ContentScanner.recycle(node);
            }
            ContentScanner.recycle(root);
        }
    }

    private static AccessibilityNodeInfo addRailControl(
            AccessibilityNodeInfo root, String target, String id, int y) {
        AccessibilityNodeInfo node = control(target, null, AccessibilityNodeInfo.ACTION_CLICK, null);
        node.setBoundsInScreen(new Rect(830, y - 80, 990, y + 80));
        node.setViewIdResourceName(target + ":id/" + id);
        Shadows.shadowOf(root).addChild(node);
        return node;
    }

    private static AccessibilityNodeInfo control(String target, String description, int action, String actionLabel) {
        AccessibilityNodeInfo node = AccessibilityNodeInfo.obtain();
        node.setPackageName(target);
        node.setBoundsInScreen(new Rect(0, 0, 1080, 1920));
        node.setVisibleToUser(true);
        node.setEnabled(true);
        node.setContentDescription(description);
        node.addAction(new AccessibilityNodeInfo.AccessibilityAction(action, actionLabel));
        return node;
    }
}

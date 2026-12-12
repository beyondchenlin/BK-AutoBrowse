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

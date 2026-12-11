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
import org.robolectric.annotation.Config;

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

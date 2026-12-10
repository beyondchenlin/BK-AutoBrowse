package com.example.videobrowseassistant;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Locks Xiaohongshu publish-sheet handling: only 取消 closes it; album / camera / write-text
 * are never dismiss targets.
 */
public class PublishSheetPolicyTest {
    @Test
    public void detectsPublishSheetWhenCancelAndComposeEntriesPresent() {
        assertTrue(PlatformPopupPolicy.looksLikePublishSheet(true, true));
        assertFalse(PlatformPopupPolicy.looksLikePublishSheet(true, false));
        assertFalse(PlatformPopupPolicy.looksLikePublishSheet(false, true));
    }

    @Test
    public void publishEntryLabelsAreNeverDismissControls() {
        assertTrue(PlatformPopupPolicy.isPublishEntryLabel("从相册选择"));
        assertTrue(PlatformPopupPolicy.isPublishEntryLabel("相机"));
        assertTrue(PlatformPopupPolicy.isPublishEntryLabel("拍摄与直播"));
        assertTrue(PlatformPopupPolicy.isPublishEntryLabel("写文字"));
        assertFalse(PlatformPopupPolicy.isDismissLabel("从相册选择"));
        assertFalse(PlatformPopupPolicy.isDismissLabel("相机"));
        assertFalse(PlatformPopupPolicy.isDismissLabel("写文字"));
        assertFalse(PlatformPopupPolicy.shouldClickDismiss(
                true, true, true, "从相册选择", null, true));
        assertFalse(PlatformPopupPolicy.shouldClickDismiss(
                true, true, true, "相机", null, true));
        assertFalse(PlatformPopupPolicy.shouldClickDismiss(
                true, true, true, "写文字", null, true));
    }

    @Test
    public void publishSheetOnlyClicksCancel() {
        assertTrue(PlatformPopupPolicy.isCancelDismissLabel("取消"));
        assertTrue(PlatformPopupPolicy.isCancelDismissLabel("Cancel"));
        assertFalse(PlatformPopupPolicy.isCancelDismissLabel("关闭"));
        assertFalse(PlatformPopupPolicy.isCancelDismissLabel("我知道了"));
        assertTrue(PlatformPopupPolicy.shouldClickDismiss(
                true, true, true, "取消", null, true));
        assertFalse(PlatformPopupPolicy.shouldClickDismiss(
                true, true, true, "关闭", null, true));
        assertFalse(PlatformPopupPolicy.shouldClickDismiss(
                true, true, true, "我知道了", null, true));
        // Ordinary popups still accept the wider dismiss list.
        assertTrue(PlatformPopupPolicy.shouldClickDismiss(
                true, true, true, "关闭", null, false));
        assertTrue(PlatformPopupPolicy.shouldClickDismiss(
                true, true, true, "我知道了", null, false));
    }

    @Test
    public void afterCancelDismissSwipePathRemainsUnblockedByListGate() {
        // Closing the publish sheet must not leave the list gate blocking feed swipe forever.
        assertFalse(ListSwipeGatePolicy.blocksSwipeAfterFailedOpen());
        assertTrue(ListSwipeGatePolicy.choose(
                FeedLayoutPolicy.Kind.CARD_GRID, -1,
                ListSwipeGatePolicy.MAX_UNCOUNTED_LIST_SCROLLS)
                == ListSwipeGatePolicy.Action.FALL_THROUGH);
    }
}

package com.example.videobrowseassistant;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Locks AutoJs6-style dismiss-by-label rules: only listed close texts, never exit/send controls.
 */
public class PlatformPopupPolicyTest {
    @Test
    public void matchesListedChineseDismissLabelsExactly() {
        assertTrue(PlatformPopupPolicy.isDismissLabel("我知道了"));
        assertTrue(PlatformPopupPolicy.isDismissLabel("知道了"));
        assertTrue(PlatformPopupPolicy.isDismissLabel("以后再说"));
        assertTrue(PlatformPopupPolicy.isDismissLabel("下次再说"));
        assertTrue(PlatformPopupPolicy.isDismissLabel("暂不"));
        assertTrue(PlatformPopupPolicy.isDismissLabel("暂不更新"));
        assertTrue(PlatformPopupPolicy.isDismissLabel("关闭"));
        assertTrue(PlatformPopupPolicy.isDismissLabel("跳过"));
        assertTrue(PlatformPopupPolicy.isDismissLabel("取消"));
        assertTrue(PlatformPopupPolicy.isDismissLabel("  关闭  "));
    }

    @Test
    public void matchesDouyinStyleDismissLabels() {
        assertTrue(PlatformPopupPolicy.isDismissLabel("忽略"));
        assertTrue(PlatformPopupPolicy.isDismissLabel("暂不开启"));
        assertTrue(PlatformPopupPolicy.isDismissLabel("暂不升级"));
        assertTrue(PlatformPopupPolicy.isDismissLabel("下次提醒我"));
        assertFalse(PlatformPopupPolicy.isDismissLabel("允许"));
        assertFalse(PlatformPopupPolicy.isDismissLabel("同意"));
    }

    @Test
    public void clickableAncestorIsUsedOnlyWhenItIsNotTheWholeScreen() {
        assertTrue(PlatformPopupPolicy.ancestorCanReceiveDismissClick(
                true, true, true, 400, 120, 1080, 1920));
        assertFalse(PlatformPopupPolicy.ancestorCanReceiveDismissClick(
                true, true, true, 1080, 1920, 1080, 1920));
        assertFalse(PlatformPopupPolicy.ancestorCanReceiveDismissClick(
                true, true, false, 400, 120, 1080, 1920));
    }

    @Test
    public void scansTargetAndSmallForeignDialogButNotOwnOverlay() {
        assertTrue(PlatformPopupPolicy.mayScanWindowForDismiss(
                "com.ss.android.ugc.aweme", "com.ss.android.ugc.aweme",
                "com.bk.autobrowse.debug", 1080, 1920, 1080, 1920));
        assertTrue(PlatformPopupPolicy.mayScanWindowForDismiss(
                "com.android.permissioncontroller", "com.ss.android.ugc.aweme",
                "com.bk.autobrowse.debug", 800, 900, 1080, 1920));
        assertFalse(PlatformPopupPolicy.mayScanWindowForDismiss(
                "com.bk.autobrowse.debug", "com.ss.android.ugc.aweme",
                "com.bk.autobrowse.debug", 1080, 1920, 1080, 1920));
        assertFalse(PlatformPopupPolicy.mayScanWindowForDismiss(
                "com.android.launcher", "com.ss.android.ugc.aweme",
                "com.bk.autobrowse.debug", 1080, 1920, 1080, 1920));
    }

    @Test
    public void rejectsPartialOrUnsafeLabels() {
        assertFalse(PlatformPopupPolicy.isDismissLabel("关闭应用"));
        assertFalse(PlatformPopupPolicy.isDismissLabel("关闭评论"));
        assertFalse(PlatformPopupPolicy.isDismissLabel("发送"));
        assertFalse(PlatformPopupPolicy.isDismissLabel("发布"));
        assertFalse(PlatformPopupPolicy.isDismissLabel("退出"));
        assertFalse(PlatformPopupPolicy.isDismissLabel("立即更新"));
        assertFalse(PlatformPopupPolicy.isDismissLabel("同意并继续"));
        assertFalse(PlatformPopupPolicy.isDismissLabel("我知道了吗"));
        assertFalse(PlatformPopupPolicy.isDismissLabel(""));
        assertFalse(PlatformPopupPolicy.isDismissLabel(null));
    }

    @Test
    public void requiresVisibleEnabledClickableBeforeClick() {
        assertTrue(PlatformPopupPolicy.shouldClickDismiss(
                true, true, true, "我知道了", null));
        assertTrue(PlatformPopupPolicy.shouldClickDismiss(
                true, true, true, null, "以后再说"));
        assertFalse(PlatformPopupPolicy.shouldClickDismiss(
                false, true, true, "关闭", null));
        assertFalse(PlatformPopupPolicy.shouldClickDismiss(
                true, false, true, "关闭", null));
        assertFalse(PlatformPopupPolicy.shouldClickDismiss(
                true, true, false, "关闭", null));
        assertFalse(PlatformPopupPolicy.shouldClickDismiss(
                true, true, true, "发送", null));
    }

    @Test
    public void capsDismissAttemptsPerVideo() {
        assertTrue(PlatformPopupPolicy.allowsDismissAttempt(0));
        assertTrue(PlatformPopupPolicy.allowsDismissAttempt(
                PlatformPopupPolicy.MAX_DISMISS_ATTEMPTS_PER_VIDEO - 1));
        assertFalse(PlatformPopupPolicy.allowsDismissAttempt(
                PlatformPopupPolicy.MAX_DISMISS_ATTEMPTS_PER_VIDEO));
        assertEquals(13, PlatformPopupPolicy.dismissLabelsForTest().size());
    }

    @Test
    public void rejectsPublishEntryLabelsAsDismiss() {
        assertFalse(PlatformPopupPolicy.isDismissLabel("从相册选择"));
        assertFalse(PlatformPopupPolicy.isDismissLabel("写文字"));
        assertTrue(PlatformPopupPolicy.isPublishEntryLabel("拍摄与直播"));
    }
}

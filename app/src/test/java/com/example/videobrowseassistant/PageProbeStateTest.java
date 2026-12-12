package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PageProbeStateTest {
    private static final String OWN = "com.bk.autobrowse.debug";
    private static final String TARGET = "com.ss.android.ugc.aweme";

    private static PageStructure sample(String target, boolean synthetic) {
        PageStructure.Builder builder = new PageStructure.Builder();
        builder.add("android.widget.TextView", 0, 0, false, false);
        return builder.build(target, "1.0 (1)", synthetic);
    }

    @Test
    public void disconnectedOrUnsupportedCannotArm() {
        PageProbeState state = new PageProbeState();
        assertFalse(state.arm(TARGET, OWN, 0));
        state.connect();
        assertFalse(state.arm("unknown.app", OWN, 0));
        assertTrue(state.arm(TARGET, OWN, 0));
    }

    @Test
    public void deferredWechatCannotArmButBilibiliCan() {
        PageProbeState state = new PageProbeState();
        state.connect();
        assertFalse(state.arm("com.tencent.mm", OWN, 0));
        assertTrue(state.arm("tv.danmaku.bili", OWN, 0));
        assertNull(state.take("com.tencent.mm", "AnyClass", 1));
        assertNotNull(state.take("tv.danmaku.bili", "AnyClass", 2));
    }

    @Test
    public void oneMatchingEventConsumesRequest() {
        PageProbeState state = new PageProbeState();
        state.connect();
        assertTrue(state.arm(TARGET, OWN, 10));
        assertFalse(state.arm(TARGET, OWN, 11));
        assertNull(state.take("com.tencent.mm", "AnyClass", 20));
        PageProbeState.Request request = state.take(TARGET, "AnyClass", 30);
        assertNotNull(request);
        assertNull(state.take(TARGET, "AnyClass", 31));
        state.finish(request, sample(TARGET, false), 40);
        assertEquals(PageProbeState.Status.CAPTURED, state.status(41));
        assertNull(state.take(TARGET, "AnyClass", 42));
    }

    @Test
    public void controlInspectionRequiresExplicitOptInAndIsLimitedToDouyin() {
        PageProbeState state = new PageProbeState();
        state.connect();
        assertFalse(state.arm(Platform.KUAISHOU.packageName, OWN, 0, true));
        assertEquals(BuildConfig.DEBUG, state.arm(TARGET, OWN, 0, true));
        if (BuildConfig.DEBUG) {
            PageProbeState.Request request = state.take(TARGET, "Player", 1);
            assertNotNull(request);
            assertTrue(request.inspectInteractionControls);
            assertNull(state.take(TARGET, "Player", 2));
            state.clear();
        }
        assertTrue(state.arm(TARGET, OWN, 3));
        assertFalse(state.take(TARGET, "Player", 4).inspectInteractionControls);
    }

    @Test
    public void expiredRequestCannotBeConsumedOrFinished() {
        PageProbeState state = new PageProbeState();
        state.connect();
        state.arm(TARGET, OWN, 100);
        assertNull(state.take(TARGET, "AnyClass", 100 + PageProbeState.REQUEST_MS));
        assertEquals(PageProbeState.Status.EXPIRED, state.status(100 + PageProbeState.REQUEST_MS));
        state.arm(TARGET, OWN, 200);
        PageProbeState.Request token = state.take(TARGET, "AnyClass", 300);
        state.finish(token, sample(TARGET, false), 200 + PageProbeState.REQUEST_MS);
        assertNull(state.result(200 + PageProbeState.REQUEST_MS));
    }

    @Test
    public void cancelledOrDisconnectedOldTokenCannotPublish() {
        PageProbeState state = new PageProbeState();
        state.connect();
        state.arm(TARGET, OWN, 100);
        PageProbeState.Request token = state.take(TARGET, "AnyClass", 200);
        state.clear();
        state.arm(TARGET, OWN, 300);
        state.finish(token, sample(TARGET, false), 301);
        assertEquals(PageProbeState.Status.ARMED, state.status(302));
        assertNull(state.result(302));
        state.disconnect();
        assertNull(state.take(TARGET, "AnyClass", 303));
        assertFalse(state.isConnected());
    }

    @Test
    public void selfTestRequiresOwnDemoActivityAndResultExpires() {
        PageProbeState state = new PageProbeState();
        state.connect();
        state.arm(OWN, OWN, 10);
        assertNull(state.take(OWN, "OtherActivity", 11));
        PageProbeState.Request token = state.take(OWN, PageProbeDemoActivity.class.getName(), 12);
        assertNotNull(token);
        state.finish(token, sample(OWN, true), 13);
        assertTrue(state.result(14).synthetic);
        assertNull(state.result(13 + PageProbeState.RESULT_MS));
    }

    @Test
    public void wrongResultPackageCannotBecomeEvidence() {
        PageProbeState state = new PageProbeState();
        state.connect();
        state.arm(TARGET, OWN, 0);
        PageProbeState.Request token = state.take(TARGET, "AnyClass", 5);
        state.finish(token, sample("com.tencent.mm", false), 6);
        assertEquals(PageProbeState.Status.REJECTED, state.status(7));
        assertNull(state.result(7));
    }
    @Test
    public void screenshotRequiresConnectedSupportedTargetAndOneExplicitRequest() {
        PageProbeState state = new PageProbeState();
        assertFalse(state.armScreenshot(TARGET, OWN, 0));
        state.connect();
        assertFalse(state.armScreenshot("unknown.app", OWN, 0));
        assertTrue(state.armScreenshot(TARGET, OWN, 10));
        assertFalse(state.armScreenshot(TARGET, OWN, 11));
        assertEquals(PageProbeState.ScreenshotStatus.ARMED, state.screenshotStatus(12));
        assertNull(state.takeScreenshot("com.tencent.mm", 13));
        PageProbeState.ScreenshotRequest token = state.takeScreenshot(TARGET, 14);
        assertNotNull(token);
        assertNull(state.takeScreenshot(TARGET, 15));
        byte[] bytes = new byte[]{1, 2, 3, 4};
        state.finishScreenshot(token, bytes, "", 16);
        assertEquals(PageProbeState.ScreenshotStatus.CAPTURED, state.screenshotStatus(17));
        byte[] first = state.screenshot(17);
        assertNotNull(first);
        assertEquals(4, first.length);
        first[0] = 99;
        assertEquals(1, state.screenshot(17)[0]);
    }

    @Test
    public void screenshotExpiresAndDisconnectClearsTemporaryImage() {
        PageProbeState state = new PageProbeState();
        state.connect();
        assertTrue(state.armScreenshot(TARGET, OWN, 100));
        PageProbeState.ScreenshotRequest token = state.takeScreenshot(TARGET, 101);
        state.finishScreenshot(token, new byte[]{1, 2}, "", 102);
        assertEquals(PageProbeState.ScreenshotStatus.EXPIRED,
                state.screenshotStatus(102 + PageProbeState.RESULT_MS));
        assertNull(state.screenshot(102 + PageProbeState.RESULT_MS));
        assertTrue(state.armScreenshot(TARGET, OWN, 1_000));
        token = state.takeScreenshot(TARGET, 1_001);
        state.finishScreenshot(token, new byte[]{3, 4}, "", 1_002);
        state.disconnect();
        assertEquals(PageProbeState.ScreenshotStatus.IDLE, state.screenshotStatus(1_003));
        assertNull(state.screenshot(1_003));
    }

    @Test
    public void cancelledScreenshotCannotPublishAndOversizedImageIsRejected() {
        PageProbeState state = new PageProbeState();
        state.connect();
        assertTrue(state.armScreenshot(TARGET, OWN, 100));
        PageProbeState.ScreenshotRequest old = state.takeScreenshot(TARGET, 101);
        state.cancelScreenshot();
        assertTrue(state.armScreenshot(TARGET, OWN, 102));
        state.finishScreenshot(old, new byte[]{1}, "", 103);
        assertEquals(PageProbeState.ScreenshotStatus.ARMED, state.screenshotStatus(104));
        PageProbeState.ScreenshotRequest current = state.takeScreenshot(TARGET, 105);
        byte[] oversized = new byte[PageProbeState.MAX_SCREENSHOT_BYTES + 1];
        state.finishScreenshot(current, oversized, "", 106);
        assertEquals(PageProbeState.ScreenshotStatus.REJECTED, state.screenshotStatus(107));
        assertNull(state.screenshot(107));
    }

    @Test
    public void ocrRequiresFreshScreenshotAndStoresRecognizedTextInMemory() {
        PageProbeState state = new PageProbeState();
        state.connect();
        assertFalse(state.beginOcr(1));
        assertTrue(state.armScreenshot(TARGET, OWN, 2));
        PageProbeState.ScreenshotRequest request = state.takeScreenshot(TARGET, 3);
        state.finishScreenshot(request, new byte[]{1, 2, 3}, "", 4);
        assertTrue(state.beginOcr(5));
        assertFalse(state.beginOcr(6));
        String text = "这是一个用于验证截图文字识别的中文页面";
        state.finishOcr(text, "");
        assertFalse(state.isOcrRunning());
        assertEquals(text, state.ocrText(7));
        assertEquals("", state.ocrError(7));
        state.cancelScreenshot();
        assertEquals("", state.ocrText(8));
    }

    @Test
    public void ocrFailureAndScreenshotExpiryClearRecognizedText() {
        PageProbeState state = new PageProbeState();
        state.connect();
        assertTrue(state.armScreenshot(TARGET, OWN, 100));
        PageProbeState.ScreenshotRequest request = state.takeScreenshot(TARGET, 101);
        state.finishScreenshot(request, new byte[]{1, 2, 3}, "", 102);
        assertTrue(state.beginOcr(103));
        state.finishOcr("", "本地文字识别失败。");
        assertEquals("", state.ocrText(104));
        assertEquals("本地文字识别失败。", state.ocrError(104));
        assertTrue(state.beginOcr(105));
        state.finishOcr("这是一段有效的中文识别结果", "");
        assertEquals("这是一段有效的中文识别结果", state.ocrText(106));
        assertEquals(PageProbeState.ScreenshotStatus.EXPIRED,
                state.screenshotStatus(102 + PageProbeState.RESULT_MS));
        assertEquals("", state.ocrText(102 + PageProbeState.RESULT_MS));
    }

}

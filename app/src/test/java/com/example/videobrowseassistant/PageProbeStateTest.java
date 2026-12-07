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
}

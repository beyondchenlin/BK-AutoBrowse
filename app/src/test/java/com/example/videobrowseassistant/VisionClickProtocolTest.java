package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

public class VisionClickProtocolTest {
    private static final int SCREEN_W = 1080;
    private static final int SCREEN_H = 2400;
    private static final int LEFT = 0;
    private static final int TOP = 80;
    private static final int RIGHT = 1080;
    private static final int BOTTOM = 2300;

    @Test
    public void normalizedAndScreenCoordinatesBothMapInsideTheTargetWindow() {
        VisionClickProtocol.ParseResult normalized = VisionClickProtocol.parse(
                "{\"protocol_version\":\"vision-click.v1\",\"click\":{\"space\":\"normalized\","
                        + "\"x\":0.50,\"y\":0.40}}",
                SCREEN_W, SCREEN_H, LEFT, TOP, RIGHT, BOTTOM);
        assertTrue(normalized.accepted());
        assertEquals(540f, normalized.point.x, 0.5f);
        assertEquals(960f, normalized.point.y, 0.5f);

        VisionClickProtocol.ParseResult pixels = VisionClickProtocol.parse(
                "{\"x\":420,\"y\":900,\"coordinate_space\":\"screen\"}",
                SCREEN_W, SCREEN_H, LEFT, TOP, RIGHT, BOTTOM);
        assertTrue(pixels.accepted());
        assertEquals(420f, pixels.point.x, 0.01f);
        assertEquals(900f, pixels.point.y, 0.01f);

        VisionClickProtocol.ParseResult flagged = VisionClickProtocol.parse(
                "{\"points\":[{\"x\":0.25,\"y\":0.30,\"normalized\":true,\"confidence\":0.8}]}",
                SCREEN_W, SCREEN_H, LEFT, TOP, RIGHT, BOTTOM);
        assertTrue(flagged.accepted());
        assertEquals(270f, flagged.point.x, 0.5f);
    }

    @Test
    public void invalidPayloadsFailClosedWithoutAPoint() {
        assertInvalid("not-json");
        assertInvalid("");
        assertInvalid(null);
        assertInvalid("{}");
        assertInvalid("{\"click\":null}");
        assertInvalid("{\"error\":{\"code\":\"NO\"},\"click\":{\"space\":\"normalized\",\"x\":0.5,\"y\":0.5}}");
        assertInvalid("{\"click\":{\"x\":0.5,\"y\":0.5}}");
        assertInvalid("{\"click\":{\"space\":\"normalized\",\"x\":0.5}}");
        assertInvalid("{\"click\":{\"space\":\"normalized\",\"x\":1.2,\"y\":0.2}}");
        assertInvalid("{\"click\":{\"space\":\"normalized\",\"x\":0,\"y\":0.2}}");
        assertInvalid("{\"click\":{\"space\":\"screen\",\"x\":0.5,\"y\":0.5}}");
        assertInvalid("{\"click\":{\"space\":\"normalized\",\"x\":0.5,\"y\":0.4,\"confidence\":0.1}}");
        assertInvalid("{\"points\":[{\"space\":\"normalized\",\"x\":0.2,\"y\":0.2},"
                + "{\"space\":\"normalized\",\"x\":0.8,\"y\":0.8}]}");
        assertInvalid("{\"click\":{\"space\":\"normalized\",\"x\":0.5,\"y\":0.4},"
                + "\"points\":[{\"space\":\"normalized\",\"x\":0.5,\"y\":0.4}]}");
        assertInvalid("{\"protocol_version\":\"comment-gateway.v1\",\"click\":"
                + "{\"space\":\"normalized\",\"x\":0.5,\"y\":0.4}}");
        VisionClickProtocol.ParseResult outside = VisionClickProtocol.parse(
                "{\"click\":{\"space\":\"screen\",\"x\":20,\"y\":20}}",
                SCREEN_W, SCREEN_H, 100, 200, 900, 2000);
        assertFalse(outside.accepted());
        assertNull(outside.point);
        assertEquals("outside-window", outside.error);
    }

    @Test
    public void requestStaysOffTheCommentEndpointAndDropsABadImage() throws Exception {
        String request = VisionClickProtocol.buildRequest(
                "req-vision-1", SCREEN_W, SCREEN_H, 720, 1600, "abcdefghijABCDEF",
                "前台超过 90 秒仍未完成上滑");
        assertFalse(request.isEmpty());
        JSONObject body = new JSONObject(request);
        assertEquals(VisionClickProtocol.VERSION, body.optString("protocol_version"));
        assertEquals("stuck_click_assist", body.optString("client_mode"));
        assertTrue(body.optString("instruction").contains("Do not choose between dual-app"));
        assertFalse(request.contains("comment-candidates"));
        assertFalse(request.contains("api_key"));
        assertEquals("", VisionClickProtocol.buildRequest(
                "req-vision-1", SCREEN_W, SCREEN_H, 720, 1600, "not base64!!", "stuck"));
        assertEquals("", VisionClickProtocol.buildRequest(
                "short", SCREEN_W, SCREEN_H, 720, 1600, "aaaa", "stuck"));
        assertEquals("https://ai.example.com/v1/vision-click",
                VisionClickProtocol.visionUrl("https://ai.example.com"));
    }

    @Test
    public void assistRunsOnlyWhenConfiguredForegroundAndNotAlreadyTried() {
        assertTrue(VisionClickPolicy.shouldAttempt(true, true, false, false, true, false));
        assertFalse(VisionClickPolicy.shouldAttempt(false, true, false, false, true, false));
        assertFalse(VisionClickPolicy.shouldAttempt(true, false, false, false, true, false));
        assertFalse(VisionClickPolicy.shouldAttempt(true, true, true, false, true, false));
        assertFalse(VisionClickPolicy.shouldAttempt(true, true, false, true, true, false));
        assertFalse(VisionClickPolicy.shouldAttempt(true, true, false, false, false, false));
        assertFalse(VisionClickPolicy.shouldAttempt(true, true, false, false, true, true));
        assertTrue(VisionClickPolicy.keepWaitingForUser(false, false));
        assertTrue(VisionClickPolicy.keepWaitingForUser(true, true));
        assertFalse(VisionClickPolicy.keepWaitingForUser(true, false));
    }


    @Test
    public void bottomChromeTapsFailClosed() {
        VisionClickProtocol.ParseResult bottom = VisionClickProtocol.parse(
                "{\"click\":{\"space\":\"normalized\",\"x\":0.50,\"y\":0.92}}",
                SCREEN_W, SCREEN_H, LEFT, TOP, RIGHT, BOTTOM);
        assertFalse(bottom.accepted());
        assertNull(bottom.point);
        assertEquals("bottom-chrome", bottom.error);
    }

    private static void assertInvalid(String response) {
        VisionClickProtocol.ParseResult result = VisionClickProtocol.parse(
                response, SCREEN_W, SCREEN_H, LEFT, TOP, RIGHT, BOTTOM);
        assertFalse(result.accepted());
        assertNull(result.point);
        assertFalse(result.error.isEmpty());
    }
}

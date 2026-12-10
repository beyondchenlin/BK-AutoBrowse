package com.example.videobrowseassistant;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

/**
 * Request and response for one stuck-state vision click.
 * Existing comment-candidate requests stay on {@link ModelGatewayProtocol}.
 *
 * <p>Invalid, ambiguous, or out-of-window coordinates fail closed: {@link ParseResult#point}
 * is null and nothing should be tapped. The protocol never chooses a dual-app side.</p>
 */
final class VisionClickProtocol {
    static final String VERSION = "vision-click.v1";
    static final String PATH = "/v1/vision-click";
    static final int MAX_IMAGE_CHARS = 800_000;
    private static final float MIN_CONFIDENCE = 0.25f;

    static final class Point {
        final float x;
        final float y;

        Point(float x, float y) {
            this.x = x;
            this.y = y;
        }
    }

    static final class ParseResult {
        final Point point;
        final String error;

        ParseResult(Point point, String error) {
            this.point = point;
            this.error = error == null ? "" : error;
        }

        boolean accepted() {
            return point != null && error.isEmpty();
        }

        static ParseResult invalid(String error) {
            return new ParseResult(null, error == null || error.isEmpty() ? "invalid" : error);
        }
    }

    private VisionClickProtocol() {
    }

    static String visionUrl(String endpoint) {
        if (endpoint == null || endpoint.isEmpty()) {
            return "";
        }
        return endpoint + PATH;
    }

    /**
     * @return request JSON, or {@code ""} when the image or screen is unusable (caller must not POST)
     */
    static String buildRequest(String requestId, int screenWidth, int screenHeight,
                               int imageWidth, int imageHeight, String imageBase64, String stuckReason) {
        String image = imageBase64 == null ? "" : imageBase64.trim();
        if (image.length() < 16 || image.length() > MAX_IMAGE_CHARS || !isBase64(image)) {
            return "";
        }
        if (screenWidth < 100 || screenHeight < 100 || imageWidth < 16 || imageHeight < 16) {
            return "";
        }
        String id = InteractionSession.normalize(requestId, 64);
        if (id.length() < 6) {
            return "";
        }
        String reason = InteractionSession.normalize(stuckReason, 80);
        try {
            JSONObject screen = new JSONObject()
                    .put("width", screenWidth)
                    .put("height", screenHeight);
            JSONObject imageJson = new JSONObject()
                    .put("mime", "image/jpeg")
                    .put("width", imageWidth)
                    .put("height", imageHeight)
                    .put("base64", image);
            return new JSONObject()
                    .put("protocol_version", VERSION)
                    .put("request_id", id)
                    .put("client_mode", "stuck_click_assist")
                    .put("screen", screen)
                    .put("image", imageJson)
                    .put("stuck_reason", reason)
                    .put("instruction", "Return one normalized click inside the current app. "
                            + "Do not choose between dual-app or clone icons.")
                    .toString();
        } catch (JSONException exception) {
            return "";
        }
    }

    /**
     * Accepts normalized or device-pixel coordinates. The point is in device pixels and must
     * lie inside the target window. Two points, a missing space, or a low confidence fail closed.
     */
    static ParseResult parse(String response, int screenWidth, int screenHeight,
                             int allowedLeft, int allowedTop, int allowedRight, int allowedBottom) {
        if (screenWidth < 100 || screenHeight < 100) {
            return ParseResult.invalid("screen");
        }
        if (allowedRight - allowedLeft < 50 || allowedBottom - allowedTop < 50) {
            return ParseResult.invalid("window");
        }
        if (response == null || response.trim().isEmpty()) {
            return ParseResult.invalid("empty");
        }
        JSONObject body;
        try {
            body = new JSONObject(response);
        } catch (JSONException exception) {
            return ParseResult.invalid("json");
        }
        if (body.has("error")) {
            return ParseResult.invalid("error");
        }
        String version = body.optString("protocol_version", "");
        if (!version.isEmpty() && !VERSION.equals(version)) {
            return ParseResult.invalid("protocol");
        }
        boolean hasPoints = body.has("points");
        boolean hasClick = body.has("click");
        if (hasPoints && hasClick) {
            return ParseResult.invalid("ambiguous");
        }
        JSONObject pointObject;
        if (hasPoints) {
            JSONArray points = body.optJSONArray("points");
            if (points == null || points.length() != 1) {
                return ParseResult.invalid("points");
            }
            pointObject = points.optJSONObject(0);
        } else if (hasClick) {
            if (body.isNull("click")) {
                return ParseResult.invalid("no-click");
            }
            pointObject = body.optJSONObject("click");
        } else if (body.has("x") || body.has("y")) {
            pointObject = body;
        } else {
            return ParseResult.invalid("no-click");
        }
        if (pointObject == null) {
            return ParseResult.invalid("no-click");
        }
        return convert(pointObject, screenWidth, screenHeight,
                allowedLeft, allowedTop, allowedRight, allowedBottom);
    }

    private static ParseResult convert(JSONObject pointObject, int screenWidth, int screenHeight,
                                       int allowedLeft, int allowedTop, int allowedRight,
                                       int allowedBottom) {
        if (!pointObject.has("x") || !pointObject.has("y")) {
            return ParseResult.invalid("coordinates");
        }
        if (pointObject.has("confidence") || pointObject.has("score")) {
            double confidence = pointObject.has("confidence")
                    ? pointObject.optDouble("confidence", Double.NaN)
                    : pointObject.optDouble("score", Double.NaN);
            if (Double.isNaN(confidence) || confidence < MIN_CONFIDENCE) {
                return ParseResult.invalid("confidence");
            }
        }
        String space = spaceOf(pointObject);
        if (space.isEmpty()) {
            return ParseResult.invalid("space");
        }
        double rawX = pointObject.optDouble("x", Double.NaN);
        double rawY = pointObject.optDouble("y", Double.NaN);
        if (Double.isNaN(rawX) || Double.isNaN(rawY)
                || Double.isInfinite(rawX) || Double.isInfinite(rawY)) {
            return ParseResult.invalid("coordinates");
        }
        float pixelX;
        float pixelY;
        if ("normalized".equals(space)) {
            if (rawX <= 0d || rawY <= 0d || rawX >= 1d || rawY >= 1d) {
                return ParseResult.invalid("range");
            }
            pixelX = (float) (rawX * screenWidth);
            pixelY = (float) (rawY * screenHeight);
        } else {
            if (rawX <= 1d || rawY <= 1d || rawX >= screenWidth || rawY >= screenHeight) {
                return ParseResult.invalid("range");
            }
            pixelX = (float) rawX;
            pixelY = (float) rawY;
        }
        int inset = 8;
        if (pixelX < allowedLeft + inset || pixelY < allowedTop + inset
                || pixelX > allowedRight - inset || pixelY > allowedBottom - inset) {
            return ParseResult.invalid("outside-window");
        }
        if (BottomChromePolicy.isForbiddenVisionTap(
                pixelX, pixelY, allowedLeft, allowedTop, allowedRight, allowedBottom)) {
            return ParseResult.invalid("bottom-chrome");
        }
        return new ParseResult(new Point(pixelX, pixelY), "");
    }

    private static String spaceOf(JSONObject pointObject) {
        String space = first(pointObject.optString("space", ""),
                pointObject.optString("coordinate_space", ""),
                pointObject.optString("coordinates", ""));
        space = space.trim().toLowerCase(Locale.ROOT);
        if ("normalized".equals(space) || "norm".equals(space)) {
            return "normalized";
        }
        if ("screen".equals(space) || "px".equals(space) || "pixel".equals(space)
                || "pixels".equals(space)) {
            return "screen";
        }
        if (pointObject.has("normalized") && pointObject.optBoolean("normalized", false)) {
            return "normalized";
        }
        return "";
    }

    private static String first(String... values) {
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) {
                return value.trim();
            }
        }
        return "";
    }

    private static boolean isBase64(String value) {
        for (int index = 0; index < value.length(); index++) {
            char c = value.charAt(index);
            boolean ok = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9') || c == '+' || c == '/' || c == '=';
            if (!ok) {
                return false;
            }
        }
        return true;
    }
}

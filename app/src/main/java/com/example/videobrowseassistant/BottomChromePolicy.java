package com.example.videobrowseassistant;

import java.util.Locale;

/**
 * Bottom navigation and the center publish / "+" control must never be treated as a feed card
 * or as an engagement target. Xiaohongshu's red "+" often exposes the accessibility label
 * {@code 发布}, which previously matched comment-send and opened the compose sheet.
 *
 * <p>Comment-composer send buttons such as {@code 发送} may sit near the bottom; those are not
 * forbidden. Only nav labels, publish-FAB labels, and the center FAB geometry are blocked for
 * engagement. No Android types.</p>
 */
final class BottomChromePolicy {
    /** Centers at or below this fraction of the screen height are in the bottom band. */
    static final int BOTTOM_BAND_TOP_PERCENT = 82;
    /** Geometric FAB / tab height cap relative to the screen. */
    static final int MAX_CHROME_HEIGHT_PERCENT = 14;
    /** Geometric FAB width cap relative to the screen. */
    static final int MAX_FAB_WIDTH_PERCENT = 28;

    private BottomChromePolicy() {
    }

    /**
     * True when this clickable must never be opened as a list / grid card.
     * Includes the whole bottom tab strip so oversized hit-targets cannot pass as content.
     */
    static boolean isForbiddenFeedCard(int left, int top, int right, int bottom,
                                       int screenWidth, int screenHeight, String label) {
        if (isForbiddenEngagementTarget(left, top, right, bottom, screenWidth, screenHeight, label)) {
            return true;
        }
        if (screenWidth < 200 || screenHeight < 400) {
            return false;
        }
        int height = Math.max(0, bottom - top);
        if (height <= 0) {
            return false;
        }
        // Entire control sits in the bottom strip: tab bar row, not a content card.
        return top * 100 >= screenHeight * 88
                && height * 100 <= screenHeight * MAX_CHROME_HEIGHT_PERCENT;
    }

    static boolean isForbiddenFeedCard(FeedLayoutPolicy.Bounds bounds, int screenWidth,
                                       int screenHeight, String label) {
        if (bounds == null || !bounds.valid()) {
            return false;
        }
        return isForbiddenFeedCard(bounds.left, bounds.top, bounds.right, bounds.bottom,
                screenWidth, screenHeight, label);
    }

    /**
     * True when like / favorite / comment-open / comment-send must not use this control.
     * Does not blanket-ban every bottom-strip control: a real {@code 发送} on the comment sheet
     * is allowed.
     */
    static boolean isForbiddenEngagementTarget(int left, int top, int right, int bottom,
                                               int screenWidth, int screenHeight, String label) {
        if (screenWidth < 200 || screenHeight < 400) {
            return false;
        }
        int width = Math.max(0, right - left);
        int height = Math.max(0, bottom - top);
        if (width <= 0 || height <= 0) {
            return false;
        }
        int centerX = left + width / 2;
        int centerY = top + height / 2;
        String normalized = normalizeLabel(label);

        if (isCommentSendSafeLabel(normalized)) {
            return false;
        }
        // Bare "发布" in the bottom band is the compose FAB on Xiaohongshu, not comment-send.
        if (centerY * 100 >= screenHeight * BOTTOM_BAND_TOP_PERCENT
                && isPublishFabLabel(normalized)) {
            return true;
        }
        if (centerY * 100 >= screenHeight * BOTTOM_BAND_TOP_PERCENT
                && isBottomNavLabel(normalized)) {
            return true;
        }
        // Center publish FAB by geometry even when the label is empty or just "+".
        if (centerY * 100 >= screenHeight * 88
                && centerX * 100 >= screenWidth * 35
                && centerX * 100 <= screenWidth * 65
                && height * 100 <= screenHeight * MAX_CHROME_HEIGHT_PERCENT
                && width * 100 <= screenWidth * MAX_FAB_WIDTH_PERCENT) {
            return true;
        }
        return false;
    }

    static boolean isForbiddenEngagementTarget(FeedLayoutPolicy.Bounds bounds, int screenWidth,
                                               int screenHeight, String label) {
        if (bounds == null || !bounds.valid()) {
            return false;
        }
        return isForbiddenEngagementTarget(bounds.left, bounds.top, bounds.right, bounds.bottom,
                screenWidth, screenHeight, label);
    }

    /**
     * Vision taps in the bottom chrome band are refused so a stuck-state model cannot open
     * publish / switch tabs.
     */
    static boolean isForbiddenVisionTap(float pixelX, float pixelY, int allowedLeft, int allowedTop,
                                        int allowedRight, int allowedBottom) {
        int height = allowedBottom - allowedTop;
        int width = allowedRight - allowedLeft;
        if (height < 50 || width < 50) {
            return false;
        }
        if (pixelX < allowedLeft || pixelX > allowedRight
                || pixelY < allowedTop || pixelY > allowedBottom) {
            return false;
        }
        return pixelY * 100f >= allowedTop * 100f + height * BOTTOM_BAND_TOP_PERCENT;
    }

    static boolean isPublishFabLabel(String normalized) {
        if (normalized == null || normalized.isEmpty()) {
            return false;
        }
        switch (normalized) {
            case "发布":
            case "发笔记":
            case "发布笔记":
            case "加号":
            case "+":
            case "＋":
            case "publish":
            case "post":
            case "create":
                return true;
            default:
                return false;
        }
    }

    static boolean isBottomNavLabel(String normalized) {
        if (normalized == null || normalized.isEmpty()) {
            return false;
        }
        switch (normalized) {
            case "首页":
            case "发现":
            case "市集":
            case "消息":
            case "我":
            case "购物":
            case "商城":
            case "朋友":
            case "关注":
            case "home":
            case "discover":
            case "market":
            case "shop":
            case "me":
            case "profile":
            case "messages":
            case "inbox":
            case "following":
            case "live":
            case "直播":
                return true;
            default:
                return false;
        }
    }

    /** Real comment-send labels that may sit in the bottom band when the composer is open. */
    static boolean isCommentSendSafeLabel(String normalized) {
        if (normalized == null || normalized.isEmpty()) {
            return false;
        }
        switch (normalized) {
            case "发送":
            case "发送评论":
            case "发布评论":
            case "send":
            case "send comment":
            case "post comment":
                return true;
            default:
                return false;
        }
    }

    static String normalizeLabel(String raw) {
        if (raw == null || raw.isEmpty() || raw.length() > 24) {
            return "";
        }
        return raw.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }
}

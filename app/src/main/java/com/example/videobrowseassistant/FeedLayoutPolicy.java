package com.example.videobrowseassistant;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Distinguishes a multi-card list (Bilibili / Xiaohongshu / Kuaishou columns) from a
 * full-screen vertical player. Class names such as RecyclerView are intentionally ignored:
 * a Douyin-style feed is also a list, but one item covers the screen.
 *
 * <p>No Android types. Callers pass visible clickable bounds only.</p>
 */
final class FeedLayoutPolicy {
    enum Kind {
        CARD_GRID,
        FULLSCREEN_PLAYER,
        UNKNOWN
    }

    static final class Bounds {
        final int left;
        final int top;
        final int right;
        final int bottom;

        Bounds(int left, int top, int right, int bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        int width() {
            return Math.max(0, right - left);
        }

        int height() {
            return Math.max(0, bottom - top);
        }

        int centerX() {
            return left + width() / 2;
        }

        int centerY() {
            return top + height() / 2;
        }

        long area() {
            return (long) width() * (long) height();
        }

        boolean valid() {
            return width() > 0 && height() > 0;
        }
    }

    static final class Card {
        final int sourceIndex;
        final Bounds bounds;
        final String label;

        Card(int sourceIndex, Bounds bounds, String label) {
            this.sourceIndex = sourceIndex;
            this.bounds = bounds;
            this.label = label == null ? "" : label;
        }
    }

    static final class Decision {
        final Kind kind;
        /** Index into the original card list, or {@code -1} when nothing should be opened. */
        final int openSourceIndex;
        final String openKey;
        final String reason;
        final boolean xhsColumnGrid;

        Decision(Kind kind, int openSourceIndex, String openKey, String reason) {
            this(kind, openSourceIndex, openKey, reason, false);
        }

        Decision(Kind kind, int openSourceIndex, String openKey, String reason, boolean xhsColumnGrid) {
            this.kind = kind == null ? Kind.UNKNOWN : kind;
            this.openSourceIndex = openSourceIndex;
            this.openKey = openKey == null ? "" : openKey;
            this.reason = reason == null ? "" : reason;
            this.xhsColumnGrid = xhsColumnGrid;
        }

        static Decision unknown(String reason) {
            return new Decision(Kind.UNKNOWN, -1, "", reason);
        }
    }

    private FeedLayoutPolicy() {
    }

    static Decision classify(int screenWidth, int screenHeight, List<Card> cards,
                             Set<String> openedKeys) {
        return classify("", screenWidth, screenHeight, cards, openedKeys);
    }

    static Decision classify(String packageName, int screenWidth, int screenHeight, List<Card> cards,
                             Set<String> openedKeys) {
        if (screenWidth < 200 || screenHeight < 400) {
            return Decision.unknown("screen too small");
        }
        boolean listReading = ListReadingPolicy.appliesTo(packageName);
        List<Card> content = contentCards(screenWidth, screenHeight, cards, listReading);
        if (content.isEmpty()) {
            return Decision.unknown("no content-sized cards");
        }
        boolean platformColumnGrid = listReading && isColumnGrid(content, screenWidth);
        boolean xhsColumnGrid = platformColumnGrid && Platform.REDNOTE.packageName.equals(packageName);
        if (platformColumnGrid) {
            content.removeIf(card -> !isColumnCard(card.bounds, screenWidth));
        } else {
            for (Card card : content) {
                if (isFullscreen(card.bounds, screenWidth, screenHeight)) {
                    return new Decision(Kind.FULLSCREEN_PLAYER, -1, "", "one card covers the screen");
                }
            }
            if (!isCardGrid(content, screenWidth, screenHeight)) {
                return Decision.unknown("cards are not a side-by-side or stacked grid");
            }
        }
        Set<String> opened = openedKeys == null ? Collections.<String>emptySet() : openedKeys;
        List<Card> ordered = new ArrayList<>(content);
        ordered.sort((left, right) -> {
            int byY = Integer.compare(left.bounds.centerY(), right.bounds.centerY());
            if (byY != 0) {
                return byY;
            }
            return Integer.compare(left.bounds.centerX(), right.bounds.centerX());
        });
        for (Card card : ordered) {
            String key = cardKey(card, screenWidth, screenHeight);
            if (!opened.contains(key)) {
                return new Decision(Kind.CARD_GRID, card.sourceIndex, key, "open next grid card", xhsColumnGrid);
            }
        }
        return new Decision(Kind.CARD_GRID, -1, "", "grid has no unopened card", xhsColumnGrid);
    }

    /**
     * Stable identity for a card. A real title survives returning to the list; otherwise the
     * key is a coarse position bucket so a few pixels of jitter do not look like a new video.
     */
    static String cardKey(Card card, int screenWidth, int screenHeight) {
        if (card == null || screenWidth <= 0 || screenHeight <= 0) {
            return "";
        }
        String label = card.label.length() <= 48 ? normalizeLabel(card.label)
                : card.label.toLowerCase(Locale.ROOT).trim();
        if (label.length() >= 4) {
            return "t:" + label;
        }
        Bounds bounds = card.bounds;
        if (bounds == null || !bounds.valid()) {
            return "";
        }
        int bucketX = bounds.centerX() * 10 / screenWidth;
        int bucketY = bounds.centerY() * 10 / screenHeight;
        return "p:" + bucketX + ":" + bucketY;
    }

    static String normalizeLabel(String raw) {
        if (raw == null || raw.length() > 48) {
            return "";
        }
        return raw.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    /** Small control in the top-left corner, the usual in-app back affordance. */
    static boolean isTopLeftBackChrome(Bounds bounds, int screenWidth, int screenHeight) {
        if (bounds == null || !bounds.valid() || screenWidth < 200 || screenHeight < 400) {
            return false;
        }
        if (bounds.width() * 100 > screenWidth * 18 || bounds.height() * 100 > screenHeight * 12) {
            return false;
        }
        if (bounds.width() * 100 < screenWidth * 4 || bounds.height() * 100 < screenHeight * 2) {
            return false;
        }
        return bounds.centerX() * 100 <= screenWidth * 16
                && bounds.centerY() * 100 <= screenHeight * 14;
    }

    private static List<Card> contentCards(int screenWidth, int screenHeight, List<Card> cards, boolean listReading) {
        List<Card> sized = new ArrayList<>();
        if (cards == null) {
            return sized;
        }
        for (Card card : cards) {
            if (card == null || card.bounds == null || !card.bounds.valid()) {
                continue;
            }
            // Bottom tabs and the center "+" / publish FAB are never feed cards.
            if (BottomChromePolicy.isForbiddenFeedCard(
                    card.bounds, screenWidth, screenHeight, card.label)) {
                continue;
            }
            // Publish-sheet rows (从相册选择 / 相机 / 写文字 / 取消) are never feed cards.
            // Geometry-gated: a row in the lower part of the screen. A note card higher up whose
            // title happens to be "直播" / "相册" / "文字" stays a normal card.
            if (PublishSheetListPathPolicy.isPublishSheetRow(
                    card.bounds, screenWidth, screenHeight, card.label)) {
                continue;
            }
            if (isContentSized(card.bounds, screenWidth, screenHeight)
                    || listReading && isColumnCard(card.bounds, screenWidth)
                    && card.bounds.height() * 100 >= screenHeight * 8) {
                sized.add(card);
            }
        }
        List<Card> kept = new ArrayList<>();
        for (Card card : sized) {
            int contained = 0;
            for (Card other : sized) {
                if (other != card && containsCard(card.bounds, other.bounds)) {
                    contained++;
                }
            }
            boolean covers = coversScreen(card.bounds, screenWidth, screenHeight);
            if (contained >= 2) {
                continue;
            }
            if (covers && contained >= 1) {
                continue;
            }
            kept.add(card);
        }
        return kept;
    }

    private static boolean isContentSized(Bounds bounds, int screenWidth, int screenHeight) {
        return bounds.width() * 100 >= screenWidth * 20
                && bounds.height() * 100 >= screenHeight * 12;
    }

    private static boolean isFullscreen(Bounds bounds, int screenWidth, int screenHeight) {
        return bounds.width() * 100 >= screenWidth * 72
                && bounds.height() * 100 >= screenHeight * 58;
    }

    private static boolean coversScreen(Bounds bounds, int screenWidth, int screenHeight) {
        return bounds.width() * 100 >= screenWidth * 85
                && bounds.height() * 100 >= screenHeight * 85;
    }

    private static boolean containsCard(Bounds outer, Bounds inner) {
        if (inner.left < outer.left || inner.top < outer.top
                || inner.right > outer.right || inner.bottom > outer.bottom) {
            return false;
        }
        long outerArea = outer.area();
        if (outerArea <= 0L) {
            return false;
        }
        return inner.area() * 100L < outerArea * 92L;
    }

    private static boolean isCardGrid(List<Card> cards, int screenWidth, int screenHeight) {
        if (cards.size() < 2) {
            return false;
        }
        for (int i = 0; i < cards.size(); i++) {
            for (int j = i + 1; j < cards.size(); j++) {
                if (sideBySide(cards.get(i).bounds, cards.get(j).bounds, screenWidth, screenHeight)
                        || stacked(cards.get(i).bounds, cards.get(j).bounds, screenWidth, screenHeight)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isColumnGrid(List<Card> cards, int screenWidth) {
        int midpoint = screenWidth / 2;
        for (Card left : cards) {
            if (!isColumnCard(left.bounds, screenWidth) || left.bounds.centerX() >= midpoint) {
                continue;
            }
            for (Card right : cards) {
                if (!isColumnCard(right.bounds, screenWidth) || right.bounds.centerX() <= midpoint) {
                    continue;
                }
                int shorter = Math.min(left.bounds.height(), right.bounds.height());
                if (left.bounds.right <= right.bounds.left + screenWidth * 3 / 100
                        && verticalOverlap(left.bounds, right.bounds) * 100 >= shorter * 25) {
                    return true;
                }
            }
        }
        return false;
    }

    static boolean isColumnCard(Bounds bounds, int screenWidth) {
        return bounds.width() * 100 >= screenWidth * 32 && bounds.width() * 100 <= screenWidth * 56;
    }

    private static boolean sideBySide(Bounds first, Bounds second, int screenWidth, int screenHeight) {
        if (first.area() * 100L > (long) screenWidth * screenHeight * 42L
                || second.area() * 100L > (long) screenWidth * screenHeight * 42L) {
            return false;
        }
        if (first.width() * 100 > screenWidth * 64 || second.width() * 100 > screenWidth * 64) {
            return false;
        }
        if (first.height() * 100 > screenHeight * 70 || second.height() * 100 > screenHeight * 70) {
            return false;
        }
        int dy = Math.abs(first.centerY() - second.centerY());
        int dx = Math.abs(first.centerX() - second.centerX());
        if (dy * 100 > screenHeight * 18 || dx * 100 < screenWidth * 20) {
            return false;
        }
        int maxHeight = Math.max(first.height(), second.height());
        int minHeight = Math.min(first.height(), second.height());
        return maxHeight <= 0 || minHeight * 100 >= maxHeight * 55;
    }

    private static boolean stacked(Bounds first, Bounds second, int screenWidth, int screenHeight) {
        if (first.width() * 100 < screenWidth * 68 || second.width() * 100 < screenWidth * 68) {
            return false;
        }
        if (first.height() * 100 > screenHeight * 48 || second.height() * 100 > screenHeight * 48) {
            return false;
        }
        if (first.area() * 100L > (long) screenWidth * screenHeight * 42L
                || second.area() * 100L > (long) screenWidth * screenHeight * 42L) {
            return false;
        }
        int dx = Math.abs(first.centerX() - second.centerX());
        if (dx * 100 > screenWidth * 12) {
            return false;
        }
        int overlap = verticalOverlap(first, second);
        int minHeight = Math.min(first.height(), second.height());
        return minHeight > 0 && overlap * 100 < minHeight * 30;
    }

    private static int verticalOverlap(Bounds first, Bounds second) {
        int top = Math.max(first.top, second.top);
        int bottom = Math.min(first.bottom, second.bottom);
        return Math.max(0, bottom - top);
    }
}

package com.example.videobrowseassistant;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Decides whether a system "choose which app to open" sheet is a same-app dual / clone pair,
 * and which side to tap. The model never makes this choice. No Android types.
 *
 * <p>Absence of the sheet, a single icon, or two different apps yields no click and must not
 * be recorded as a clone choice.</p>
 */
final class CloneChooserPolicy {
    enum Side {
        UNSET,
        LEFT,
        RIGHT
    }

    static final class Icon {
        final int left;
        final int top;
        final int right;
        final int bottom;
        final String label;

        Icon(int left, int top, int right, int bottom, String label) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.label = label == null ? "" : label;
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
    }

    static final class Decision {
        final boolean click;
        final Side side;
        /** Index into the icon list that was passed in, or {@code -1}. */
        final int iconIndex;

        Decision(boolean click, Side side, int iconIndex) {
            this.click = click;
            this.side = side == null ? Side.UNSET : side;
            this.iconIndex = iconIndex;
        }

        static Decision none() {
            return new Decision(false, Side.UNSET, -1);
        }
    }

    private CloneChooserPolicy() {
    }

    static boolean isChooserTitle(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        String compact = text.replaceAll("\\s+", "");
        if (compact.contains("选择要打开的应用")
                || compact.contains("选择要使用的应用")
                || compact.contains("请选择要打开")
                || compact.contains("打开方式")
                || compact.contains("选择打开方式")
                || compact.contains("使用以下方式打开")
                || compact.contains("请选择一个应用")
                || compact.contains("选择一个应用")) {
            return true;
        }
        String lower = compact.toLowerCase(Locale.ROOT);
        return lower.contains("chooseapptoopen")
                || lower.contains("openwith")
                || lower.contains("completeactionusing");
    }

    static String canonicalAppLabel(String raw) {
        if (raw == null) {
            return "";
        }
        String value = raw.trim().toLowerCase(Locale.ROOT)
                .replace('（', '(')
                .replace('）', ')');
        String[] markers = {
                "(分身)", "(双开)", "(克隆)", "(clone)", "(work)", "(dual)", "分身", "双开", "克隆"
        };
        for (String marker : markers) {
            value = value.replace(marker, "");
        }
        return value.replaceAll("\\s+", "");
    }

    static boolean sameAppLabels(String left, String right) {
        String a = canonicalAppLabel(left);
        String b = canonicalAppLabel(right);
        return !a.isEmpty() && a.equals(b);
    }

    static Side chooseSide(Side lastChosen, boolean preferLeftWhenUnset) {
        if (lastChosen == Side.LEFT) {
            return Side.RIGHT;
        }
        if (lastChosen == Side.RIGHT) {
            return Side.LEFT;
        }
        return preferLeftWhenUnset ? Side.LEFT : Side.RIGHT;
    }

    static Side opposite(Side side) {
        return chooseSide(side, true);
    }

    /**
     * @param visibleText concatenated visible text of one window
     * @param icons       clickable icon candidates from that same window; not the whole screen
     */
    static Decision evaluate(String windowPackage, String visibleText, String targetPackage,
                             String ownPackage, List<Icon> icons, int screenWidth, int screenHeight,
                             Side lastChosen, boolean preferLeftWhenUnset) {
        if (!isChooserTitle(visibleText) || icons == null) {
            return Decision.none();
        }
        if (windowPackage != null
                && (windowPackage.equals(targetPackage) || windowPackage.equals(ownPackage))) {
            return Decision.none();
        }
        if (screenWidth < 200 || screenHeight < 400) {
            return Decision.none();
        }
        List<Integer> sized = new ArrayList<>();
        for (int index = 0; index < icons.size(); index++) {
            Icon icon = icons.get(index);
            if (icon != null && iconSized(icon, screenWidth, screenHeight)) {
                sized.add(index);
            }
        }
        // Buttons such as "always" are not icon-sized. Three icon-sized targets are ambiguous.
        if (sized.size() != 2) {
            return Decision.none();
        }
        int firstIndex = sized.get(0);
        int secondIndex = sized.get(1);
        Icon first = icons.get(firstIndex);
        Icon second = icons.get(secondIndex);
        if (!iconGeometry(first, second, screenWidth, screenHeight)
                || !sameAppLabels(first.label, second.label)) {
            return Decision.none();
        }
        int leftIndex = first.centerX() <= second.centerX() ? firstIndex : secondIndex;
        int rightIndex = leftIndex == firstIndex ? secondIndex : firstIndex;
        Side side = chooseSide(lastChosen, preferLeftWhenUnset);
        if (side == Side.LEFT) {
            return new Decision(true, Side.LEFT, leftIndex);
        }
        if (side == Side.RIGHT) {
            return new Decision(true, Side.RIGHT, rightIndex);
        }
        return Decision.none();
    }

    /** Sorts a copy by center X. Useful for tests; evaluate does its own left/right pick. */
    static List<Icon> leftToRight(List<Icon> icons) {
        List<Icon> copy = new ArrayList<>();
        if (icons != null) {
            copy.addAll(icons);
        }
        copy.sort((left, right) -> Integer.compare(left.centerX(), right.centerX()));
        return Collections.unmodifiableList(copy);
    }

    private static boolean iconGeometry(Icon first, Icon second, int screenWidth, int screenHeight) {
        if (!iconSized(first, screenWidth, screenHeight) || !iconSized(second, screenWidth, screenHeight)) {
            return false;
        }
        int maxW = Math.max(first.width(), second.width());
        int minW = Math.min(first.width(), second.width());
        int maxH = Math.max(first.height(), second.height());
        int minH = Math.min(first.height(), second.height());
        if (maxW <= 0 || maxH <= 0 || minW * 100 < maxW * 65 || minH * 100 < maxH * 65) {
            return false;
        }
        int dy = Math.abs(first.centerY() - second.centerY());
        int dx = Math.abs(first.centerX() - second.centerX());
        if (dy * 100 > screenHeight * 18 || dx * 100 < screenWidth * 12) {
            return false;
        }
        boolean overlapX = first.right > second.left && second.right > first.left;
        return !overlapX;
    }

    private static boolean iconSized(Icon icon, int screenWidth, int screenHeight) {
        if (icon.width() <= 0 || icon.height() <= 0) {
            return false;
        }
        if (icon.width() * 100 < screenWidth * 12 || icon.width() * 100 > screenWidth * 42) {
            return false;
        }
        return icon.height() * 100 >= screenHeight * 6
                && icon.height() * 100 <= screenHeight * 28;
    }
}

package com.example.videobrowseassistant;

/**
 * Preference key and encoding for the last dual-app side that was actually tapped.
 * An empty value means no choice has been recorded; callers must not invent one.
 */
final class CloneChooserMemory {
    private static final String PREFIX = "clone_chooser_last_side.";

    private CloneChooserMemory() {
    }

    static String preferenceKey(String packageName) {
        if (packageName == null || packageName.isEmpty() || packageName.length() > 120
                || packageName.indexOf('/') >= 0 || packageName.indexOf(' ') >= 0) {
            return "";
        }
        return PREFIX + packageName;
    }

    static String encode(CloneChooserPolicy.Side side) {
        if (side == CloneChooserPolicy.Side.LEFT) {
            return "left";
        }
        if (side == CloneChooserPolicy.Side.RIGHT) {
            return "right";
        }
        return "";
    }

    static CloneChooserPolicy.Side decode(String stored) {
        if ("left".equals(stored)) {
            return CloneChooserPolicy.Side.LEFT;
        }
        if ("right".equals(stored)) {
            return CloneChooserPolicy.Side.RIGHT;
        }
        return CloneChooserPolicy.Side.UNSET;
    }
}

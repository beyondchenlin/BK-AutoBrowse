package com.example.videobrowseassistant;

/** A completed gesture is not proof that the current content changed. */
final class PageTransition {
    private PageTransition() {
    }

    static boolean isConfirmed(String before, String after) {
        return before != null && !before.trim().isEmpty()
                && after != null && !after.trim().isEmpty() && !before.equals(after);
    }
}

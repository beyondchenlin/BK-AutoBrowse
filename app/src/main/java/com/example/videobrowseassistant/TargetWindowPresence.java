package com.example.videobrowseassistant;

import java.util.List;

/**
 * Pure decision logic for "is the target app still on screen?" based on the interactive window
 * list ({@code AccessibilityService.getWindows()}).
 *
 * <p>The active window / active root can belong to the input method or a system overlay while the
 * target app is still visible underneath (for example after auto comment-send opens the comment
 * input). Such overlays must not be treated as the user leaving the target app. The target is
 * considered present while any {@code TYPE_APPLICATION} window belongs to the target package, and
 * considered left only when the window list no longer contains one.</p>
 */
final class TargetWindowPresence {
    /** Same value as {@code AccessibilityWindowInfo.TYPE_APPLICATION}. */
    static final int TYPE_APPLICATION = android.view.accessibility.AccessibilityWindowInfo
            .TYPE_APPLICATION;

    /** Minimal description of one interactive window, independent of Android framework objects. */
    static final class WindowDescriptor {
        final String packageName;
        final int type;
        final int width;
        final int height;

        WindowDescriptor(String packageName, int type, int width, int height) {
            this.packageName = packageName == null ? "" : packageName;
            this.type = type;
            this.width = width;
            this.height = height;
        }
    }

    private TargetWindowPresence() {
    }

    /** True when at least one application window of {@code targetPackage} is in the list. */
    static boolean containsTargetApplicationWindow(String targetPackage,
                                                   List<WindowDescriptor> windows) {
        return indexOfLargestTargetApplicationWindow(targetPackage, windows) >= 0;
    }

    /**
     * Index of the largest application window belonging to the target package, or {@code -1}.
     * Input-method, system and overlay windows are never selected, even if they report the
     * target package.
     */
    static int indexOfLargestTargetApplicationWindow(String targetPackage,
                                                     List<WindowDescriptor> windows) {
        if (targetPackage == null || targetPackage.isEmpty() || windows == null) {
            return -1;
        }
        int best = -1;
        long bestArea = -1L;
        for (int index = 0; index < windows.size(); index++) {
            WindowDescriptor window = windows.get(index);
            if (window == null || window.type != TYPE_APPLICATION
                    || !targetPackage.equals(window.packageName)) {
                continue;
            }
            long area = (long) Math.max(0, window.width) * (long) Math.max(0, window.height);
            if (area > bestArea) {
                bestArea = area;
                best = index;
            }
        }
        return best;
    }

    /**
     * Decides whether the target app is still on screen.
     *
     * @param activeRootIsTarget whether {@code getRootInActiveWindow()} belongs to the target
     * @param windowListAvailable whether the interactive window list could be read and is non-empty
     * @param windows descriptors of the interactive windows (ignored if unavailable)
     */
    static boolean isTargetPresent(String targetPackage, boolean activeRootIsTarget,
                                   boolean windowListAvailable, List<WindowDescriptor> windows) {
        if (activeRootIsTarget) {
            return true;
        }
        if (!windowListAvailable) {
            // Without a window list we cannot prove the target is still visible underneath.
            return false;
        }
        return containsTargetApplicationWindow(targetPackage, windows);
    }
}

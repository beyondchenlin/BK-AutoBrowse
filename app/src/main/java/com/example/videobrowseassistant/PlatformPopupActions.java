package com.example.videobrowseassistant;

import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Walks the accessibility tree for a safe platform-popup dismiss button and clicks it.
 * Recycles every node it allocates except the caller's root.
 *
 * <p>When a Xiaohongshu-style publish sheet is present, only {@code 取消} is clicked — never
 * album / camera / write-text entries.</p>
 */
final class PlatformPopupActions {
    static final class Result {
        final boolean clicked;
        final String label;

        Result(boolean clicked, String label) {
            this.clicked = clicked;
            this.label = label == null ? "" : label;
        }

        static final Result NONE = new Result(false, "");
    }

    private PlatformPopupActions() {
    }

    /**
     * Finds the first visible, enabled, clickable dismiss-labeled control under {@code root}
     * that belongs to {@code expectedPackage}, clicks it, and returns whether the click was
     * accepted. Does not tap blank areas of the screen when no button matches.
     */
    static Result dismissIfPresent(AccessibilityNodeInfo root, String expectedPackage) {
        AccessibilityNodeInfo button = findDismissButton(root, expectedPackage);
        if (button == null) {
            return Result.NONE;
        }
        try {
            String label = firstNonEmpty(
                    PlatformPopupPolicy.normalizeLabel(button.getText()),
                    PlatformPopupPolicy.normalizeLabel(button.getContentDescription()));
            boolean clicked = EngagementActions.click(button);
            return new Result(clicked, label);
        } finally {
            ContentScanner.recycle(button);
        }
    }

    /**
     * Returns the dismiss button node (caller must recycle), or {@code null}.
     */
    static AccessibilityNodeInfo findDismissButton(AccessibilityNodeInfo root,
                                                   String expectedPackage) {
        if (root == null || expectedPackage == null || expectedPackage.isEmpty()) {
            return null;
        }
        boolean publishSheet = detectPublishSheet(root, expectedPackage);
        Deque<AccessibilityNodeInfo> pending = new ArrayDeque<>();
        pending.add(AccessibilityNodeInfo.obtain(root));
        int visited = 0;
        while (!pending.isEmpty() && visited < PageStructure.MAX_NODES) {
            AccessibilityNodeInfo node = pending.removeFirst();
            visited++;
            if (node.getPackageName() == null
                    || !expectedPackage.equals(node.getPackageName().toString())) {
                ContentScanner.recycle(node);
                continue;
            }
            if (PlatformPopupPolicy.shouldClickDismiss(
                    node.isVisibleToUser(),
                    node.isEnabled(),
                    node.isClickable(),
                    node.getText(),
                    node.getContentDescription(),
                    publishSheet)) {
                while (!pending.isEmpty()) {
                    ContentScanner.recycle(pending.removeFirst());
                }
                return node;
            }
            int children = Math.min(node.getChildCount(), PageStructure.MAX_CHILDREN);
            for (int index = 0; index < children; index++) {
                AccessibilityNodeInfo child = node.getChild(index);
                if (child != null) {
                    pending.addLast(child);
                }
            }
            ContentScanner.recycle(node);
        }
        while (!pending.isEmpty()) {
            ContentScanner.recycle(pending.removeFirst());
        }
        return null;
    }

    /** Scans visible labels to decide whether the Xiaohongshu publish sheet is on screen. */
    static boolean detectPublishSheet(AccessibilityNodeInfo root, String expectedPackage) {
        if (root == null || expectedPackage == null || expectedPackage.isEmpty()) {
            return false;
        }
        boolean hasCancel = false;
        boolean hasEntry = false;
        Deque<AccessibilityNodeInfo> pending = new ArrayDeque<>();
        pending.add(AccessibilityNodeInfo.obtain(root));
        int visited = 0;
        while (!pending.isEmpty() && visited < PageStructure.MAX_NODES) {
            AccessibilityNodeInfo node = pending.removeFirst();
            visited++;
            try {
                if (node.getPackageName() == null
                        || !expectedPackage.equals(node.getPackageName().toString())
                        || !node.isVisibleToUser()) {
                    continue;
                }
                if (PlatformPopupPolicy.isCancelDismissLabel(node.getText())
                        || PlatformPopupPolicy.isCancelDismissLabel(node.getContentDescription())) {
                    hasCancel = true;
                }
                if (PlatformPopupPolicy.isPublishEntryLabel(node.getText())
                        || PlatformPopupPolicy.isPublishEntryLabel(node.getContentDescription())) {
                    hasEntry = true;
                }
                if (PlatformPopupPolicy.looksLikePublishSheet(hasCancel, hasEntry)) {
                    while (!pending.isEmpty()) {
                        ContentScanner.recycle(pending.removeFirst());
                    }
                    return true;
                }
                int children = Math.min(node.getChildCount(), PageStructure.MAX_CHILDREN);
                for (int index = 0; index < children; index++) {
                    AccessibilityNodeInfo child = node.getChild(index);
                    if (child != null) {
                        pending.addLast(child);
                    }
                }
            } finally {
                ContentScanner.recycle(node);
            }
        }
        while (!pending.isEmpty()) {
            ContentScanner.recycle(pending.removeFirst());
        }
        return PlatformPopupPolicy.looksLikePublishSheet(hasCancel, hasEntry);
    }

    private static String firstNonEmpty(String first, String second) {
        if (first != null && !first.isEmpty()) {
            return first;
        }
        return second == null ? "" : second;
    }
}

package com.example.videobrowseassistant;

import android.graphics.Rect;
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
    static Result dismissIfPresent(AccessibilityNodeInfo root, String expectedPackage, AccessibilityReadBudget budget) {
        AccessibilityNodeInfo button = findDismissButton(root, expectedPackage, budget);
        if (button == null) {
            return Result.NONE;
        }
        try {
            String label = firstNonEmpty(
                    PlatformPopupPolicy.normalizeLabel(button.getText()),
                    PlatformPopupPolicy.normalizeLabel(button.getContentDescription()));
            boolean clicked = budget.hasTime() && EngagementActions.click(button);
            return new Result(clicked, label);
        } finally {
            ContentScanner.recycle(button);
        }
    }

    /**
     * Returns the dismiss button node (caller must recycle), or {@code null}.
     */
    private static AccessibilityNodeInfo findDismissButton(AccessibilityNodeInfo root,
                                                           String expectedPackage, AccessibilityReadBudget budget) {
        if (root == null || expectedPackage == null || expectedPackage.isEmpty()) {
            return null;
        }
        boolean publishSheet = detectPublishSheet(root, expectedPackage, budget);
        Deque<AccessibilityNodeInfo> pending = new ArrayDeque<>();
        pending.add(AccessibilityNodeInfo.obtain(root));
        int visited = 0;
        while (!pending.isEmpty() && visited < PageStructure.MAX_NODES && budget.hasTime()) {
            AccessibilityNodeInfo node = pending.removeFirst();
            visited++;
            boolean foreignPackage = node.getPackageName() != null
                    && !expectedPackage.equals(node.getPackageName().toString());
            if (!foreignPackage) {
                AccessibilityNodeInfo clickable = clickableDismissTarget(node, root, publishSheet, budget);
                if (clickable != null) {
                    while (!pending.isEmpty()) {
                        ContentScanner.recycle(pending.removeFirst());
                    }
                    if (clickable != node) {
                        ContentScanner.recycle(node);
                    }
                    return clickable;
                }
            }
            int children = Math.min(node.getChildCount(), PageStructure.MAX_CHILDREN);
            for (int index = 0;
                 index < children && visited + pending.size() < PageStructure.MAX_NODES && budget.hasTime(); index++) {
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
    static boolean detectPublishSheet(AccessibilityNodeInfo root, String expectedPackage,
                                      AccessibilityReadBudget budget) {
        if (root == null || expectedPackage == null || expectedPackage.isEmpty()) {
            return false;
        }
        boolean hasCancel = false;
        boolean hasEntry = false;
        Deque<AccessibilityNodeInfo> pending = new ArrayDeque<>();
        pending.add(AccessibilityNodeInfo.obtain(root));
        int visited = 0;
        while (!pending.isEmpty() && visited < PageStructure.MAX_NODES && budget.hasTime()) {
            AccessibilityNodeInfo node = pending.removeFirst();
            visited++;
            try {
                boolean foreignPackage = node.getPackageName() != null
                        && !expectedPackage.equals(node.getPackageName().toString());
                if (foreignPackage || !node.isVisibleToUser()) {
                    int nested = Math.min(node.getChildCount(), PageStructure.MAX_CHILDREN);
                    for (int index = 0;
                         index < nested && visited + pending.size() < PageStructure.MAX_NODES
                                 && budget.hasTime(); index++) {
                        AccessibilityNodeInfo child = node.getChild(index);
                        if (child != null) {
                            pending.addLast(child);
                        }
                    }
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
                for (int index = 0;
                     index < children && visited + pending.size() < PageStructure.MAX_NODES
                             && budget.hasTime(); index++) {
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


    /**
     * The node itself when it is a clickable dismiss button, otherwise a clickable ancestor
     * of a dismiss label. Returns a node the caller must recycle, or {@code null}.
     */
    private static AccessibilityNodeInfo clickableDismissTarget(AccessibilityNodeInfo node,
                                                                AccessibilityNodeInfo root,
                                                                boolean publishSheet,
                                                                AccessibilityReadBudget budget) {
        if (PlatformPopupPolicy.shouldClickDismiss(
                node.isVisibleToUser(),
                node.isEnabled(),
                node.isClickable(),
                node.getText(),
                node.getContentDescription(),
                publishSheet)) {
            return node;
        }
        if (!node.isVisibleToUser()
                || !PlatformPopupPolicy.hasDismissLabel(
                node.getText(), node.getContentDescription(), publishSheet)) {
            return null;
        }
        Rect screen = new Rect();
        root.getBoundsInScreen(screen);
        AccessibilityNodeInfo current = node.getParent();
        for (int depth = 0; depth < 4 && current != null && budget.hasTime(); depth++) {
            Rect bounds = new Rect();
            current.getBoundsInScreen(bounds);
            if (PlatformPopupPolicy.ancestorCanReceiveDismissClick(
                    current.isVisibleToUser(),
                    current.isEnabled(),
                    current.isClickable(),
                    bounds.width(),
                    bounds.height(),
                    screen.width(),
                    screen.height())) {
                return current;
            }
            AccessibilityNodeInfo parent = current.getParent();
            ContentScanner.recycle(current);
            current = parent;
        }
        ContentScanner.recycle(current);
        return null;
    }

    private static String firstNonEmpty(String first, String second) {
        if (first != null && !first.isEmpty()) {
            return first;
        }
        return second == null ? "" : second;
    }
}

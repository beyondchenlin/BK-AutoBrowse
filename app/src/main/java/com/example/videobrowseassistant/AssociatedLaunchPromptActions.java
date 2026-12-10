package com.example.videobrowseassistant;

import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** Finds the allow button on an associated-start prompt for the platform being opened. */
final class AssociatedLaunchPromptActions {
    private static final int MAX_NODES = 80;

    private AssociatedLaunchPromptActions() {
    }

    static AccessibilityNodeInfo findAllowButton(List<AccessibilityWindowInfo> windows,
                                                 String targetPackage, String ownPackage,
                                                 String targetLabel) {
        if (windows == null || windows.isEmpty() || targetLabel == null || targetLabel.isEmpty()) {
            return null;
        }
        for (AccessibilityWindowInfo window : windows) {
            if (window == null) {
                continue;
            }
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null) {
                continue;
            }
            String windowPackage = root.getPackageName() == null
                    ? "" : root.getPackageName().toString();
            AccessibilityNodeInfo button = null;
            if (!windowPackage.equals(targetPackage) && !windowPackage.equals(ownPackage)) {
                button = inspect(root, targetLabel);
            }
            ContentScanner.recycle(root);
            if (button != null) {
                return button;
            }
        }
        return null;
    }

    private static AccessibilityNodeInfo inspect(AccessibilityNodeInfo root, String targetLabel) {
        List<String> texts = new ArrayList<>();
        AccessibilityNodeInfo allow = null;
        Deque<AccessibilityNodeInfo> pending = new ArrayDeque<>();
        pending.add(AccessibilityNodeInfo.obtain(root));
        int visited = 0;
        while (!pending.isEmpty() && visited < MAX_NODES) {
            AccessibilityNodeInfo node = pending.removeFirst();
            visited++;
            try {
                if (!node.isVisibleToUser()) {
                    continue;
                }
                String label = labelOf(node);
                if (!label.isEmpty() && texts.size() < 30) {
                    texts.add(label);
                }
                if (allow == null && node.isClickable()
                        && AssociatedLaunchPromptPolicy.isAllowOpenButton(label)) {
                    allow = AccessibilityNodeInfo.obtain(node);
                }
                int children = Math.min(node.getChildCount(), 12);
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
        StringBuilder visible = new StringBuilder();
        for (String text : texts) {
            visible.append(text).append('\n');
        }
        if (allow != null
                && AssociatedLaunchPromptPolicy.looksLikeOpenTargetPrompt(
                visible.toString(), targetLabel)) {
            return allow;
        }
        ContentScanner.recycle(allow);
        return null;
    }

    private static String labelOf(AccessibilityNodeInfo node) {
        CharSequence description = node.getContentDescription();
        if (description != null && description.length() > 0 && description.length() <= 80) {
            return description.toString();
        }
        CharSequence text = node.getText();
        if (text != null && text.length() > 0 && text.length() <= 80) {
            return text.toString();
        }
        return "";
    }
}

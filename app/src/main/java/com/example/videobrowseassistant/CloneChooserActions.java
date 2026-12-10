package com.example.videobrowseassistant;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Finds a system chooser window that shows two icons of the same app. The click target is an
 * accessibility node; the side is chosen by {@link CloneChooserPolicy}, not by a model.
 */
final class CloneChooserActions {
    private static final int MAX_NODES = 80;
    private static final int MAX_TEXTS = 24;
    private static final int MAX_ICONS = 16;

    static final class Target {
        final AccessibilityNodeInfo node;
        final CloneChooserPolicy.Side side;

        Target(AccessibilityNodeInfo node, CloneChooserPolicy.Side side) {
            this.node = node;
            this.side = side == null ? CloneChooserPolicy.Side.UNSET : side;
        }

        static final Target NONE = new Target(null, CloneChooserPolicy.Side.UNSET);

        boolean found() {
            return node != null && side != CloneChooserPolicy.Side.UNSET;
        }

        void recycle() {
            ContentScanner.recycle(node);
        }
    }

    private CloneChooserActions() {
    }

    static Target find(List<AccessibilityWindowInfo> windows, String targetPackage, String ownPackage,
                       CloneChooserPolicy.Side lastChosen, boolean preferLeftWhenUnset,
                       int screenWidth, int screenHeight) {
        if (windows == null || windows.isEmpty()) {
            return Target.NONE;
        }
        for (AccessibilityWindowInfo window : windows) {
            if (window == null) {
                continue;
            }
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null) {
                continue;
            }
            Target target = inspectWindow(root, targetPackage, ownPackage, lastChosen,
                    preferLeftWhenUnset, screenWidth, screenHeight);
            ContentScanner.recycle(root);
            if (target.found()) {
                return target;
            }
        }
        return Target.NONE;
    }

    private static Target inspectWindow(AccessibilityNodeInfo root, String targetPackage,
                                        String ownPackage, CloneChooserPolicy.Side lastChosen,
                                        boolean preferLeftWhenUnset, int screenWidth,
                                        int screenHeight) {
        String windowPackage = root.getPackageName() == null ? "" : root.getPackageName().toString();
        List<String> texts = new ArrayList<>();
        List<CloneChooserPolicy.Icon> icons = new ArrayList<>();
        List<AccessibilityNodeInfo> iconNodes = new ArrayList<>();
        Deque<AccessibilityNodeInfo> pending = new ArrayDeque<>();
        pending.add(AccessibilityNodeInfo.obtain(root));
        int visited = 0;
        Rect bounds = new Rect();
        while (!pending.isEmpty() && visited < MAX_NODES) {
            AccessibilityNodeInfo node = pending.removeFirst();
            visited++;
            try {
                if (!node.isVisibleToUser()) {
                    continue;
                }
                String label = labelOf(node);
                if (!label.isEmpty() && texts.size() < MAX_TEXTS) {
                    texts.add(label);
                }
                if (node.isClickable() && iconNodes.size() < MAX_ICONS) {
                    node.getBoundsInScreen(bounds);
                    String iconLabel = label.isEmpty() ? childLabel(node) : label;
                    if (!iconLabel.isEmpty()) {
                        icons.add(new CloneChooserPolicy.Icon(
                                bounds.left, bounds.top, bounds.right, bounds.bottom, iconLabel));
                        iconNodes.add(AccessibilityNodeInfo.obtain(node));
                    }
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
        CloneChooserPolicy.Decision decision = CloneChooserPolicy.evaluate(
                windowPackage, visible.toString(), targetPackage, ownPackage, icons,
                screenWidth, screenHeight, lastChosen, preferLeftWhenUnset);
        if (!decision.click || decision.iconIndex < 0 || decision.iconIndex >= iconNodes.size()) {
            recycleNodes(iconNodes);
            return Target.NONE;
        }
        AccessibilityNodeInfo chosen = iconNodes.get(decision.iconIndex);
        iconNodes.set(decision.iconIndex, null);
        recycleNodes(iconNodes);
        return new Target(chosen, decision.side);
    }

    private static void recycleNodes(List<AccessibilityNodeInfo> nodes) {
        for (AccessibilityNodeInfo node : nodes) {
            ContentScanner.recycle(node);
        }
        nodes.clear();
    }

    private static String childLabel(AccessibilityNodeInfo node) {
        int children = Math.min(node.getChildCount(), 4);
        for (int index = 0; index < children; index++) {
            AccessibilityNodeInfo child = node.getChild(index);
            if (child == null) {
                continue;
            }
            try {
                String label = labelOf(child);
                if (!label.isEmpty()) {
                    return label;
                }
            } finally {
                ContentScanner.recycle(child);
            }
        }
        return "";
    }

    private static String labelOf(AccessibilityNodeInfo node) {
        CharSequence description = node.getContentDescription();
        if (description != null && description.length() > 0 && description.length() <= 40) {
            return description.toString();
        }
        if (!node.isEditable()) {
            CharSequence text = node.getText();
            if (text != null && text.length() > 0 && text.length() <= 40) {
                return text.toString();
            }
        }
        return "";
    }
}

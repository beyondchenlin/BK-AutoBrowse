package com.example.videobrowseassistant;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Reads visible clickable bounds from a target window so {@link FeedLayoutPolicy} can tell a
 * card grid from a full-screen player. Does not decide by RecyclerView / ListView class name.
 */
final class FeedLayoutActions {
    private static final int MAX_NODES = 180;
    private static final int MAX_DEPTH = 12;

    static final class Snapshot {
        final int screenWidth;
        final int screenHeight;
        final List<FeedLayoutPolicy.Card> cards;
        final List<AccessibilityNodeInfo> nodes;
        final AccessibilityNodeInfo labeledBack;
        final AccessibilityNodeInfo topLeft;
        final boolean commentSheetOpen;

        Snapshot(int screenWidth, int screenHeight, List<FeedLayoutPolicy.Card> cards,
                 List<AccessibilityNodeInfo> nodes, AccessibilityNodeInfo labeledBack,
                 AccessibilityNodeInfo topLeft, boolean commentSheetOpen) {
            this.screenWidth = screenWidth;
            this.screenHeight = screenHeight;
            this.cards = cards;
            this.nodes = nodes;
            this.labeledBack = labeledBack;
            this.topLeft = topLeft;
            this.commentSheetOpen = commentSheetOpen;
        }

        static Snapshot empty() {
            return new Snapshot(0, 0, new ArrayList<>(), new ArrayList<>(), null, null, false);
        }

        void recycle() {
            for (AccessibilityNodeInfo node : nodes) {
                ContentScanner.recycle(node);
            }
            nodes.clear();
            ContentScanner.recycle(labeledBack);
            ContentScanner.recycle(topLeft);
        }
    }

    private FeedLayoutActions() {
    }

    static Snapshot collect(AccessibilityNodeInfo root, String expectedPackage, AccessibilityReadBudget budget) {
        if (root == null || expectedPackage == null || expectedPackage.isEmpty()) {
            return Snapshot.empty();
        }
        Rect screen = new Rect();
        root.getBoundsInScreen(screen);
        if (screen.width() < 200 || screen.height() < 400) {
            return Snapshot.empty();
        }
        List<FeedLayoutPolicy.Card> cards = new ArrayList<>();
        List<AccessibilityNodeInfo> nodes = new ArrayList<>();
        AccessibilityNodeInfo labeledBack = null;
        AccessibilityNodeInfo topLeft = null;
        boolean commentSheetOpen = false;
        Deque<AccessibilityNodeInfo> pending = new ArrayDeque<>();
        Deque<Integer> depths = new ArrayDeque<>();
        pending.add(AccessibilityNodeInfo.obtain(root));
        depths.add(0);
        int visited = 0;
        Rect bounds = new Rect();
        while (!pending.isEmpty() && visited < MAX_NODES && budget.hasTime()) {
            AccessibilityNodeInfo node = pending.removeFirst();
            int depth = depths.removeFirst();
            visited++;
            try {
                if (node.getPackageName() == null
                        || !expectedPackage.contentEquals(node.getPackageName())
                        || !node.isVisibleToUser()) {
                    continue;
                }
                if (node.isEditable() && node.isFocused() && !node.isPassword()) {
                    commentSheetOpen = true;
                }
                node.getBoundsInScreen(bounds);
                FeedLayoutPolicy.Bounds box = new FeedLayoutPolicy.Bounds(
                        bounds.left, bounds.top, bounds.right, bounds.bottom);
                String label = labelOf(node);
                if (labeledBack == null && node.isClickable()
                        && ListDetailNavigationPolicy.isBackLabel(label)) {
                    labeledBack = AccessibilityNodeInfo.obtain(node);
                }
                if (topLeft == null && node.isClickable()
                        && FeedLayoutPolicy.isTopLeftBackChrome(box, screen.width(), screen.height())
                        && !ListDetailNavigationPolicy.isBackLabel(label)) {
                    topLeft = AccessibilityNodeInfo.obtain(node);
                }
                boolean actionClick = node.isClickable()
                        || node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
                CharSequence className = node.getClassName();
                boolean xhsImageCard = Platform.REDNOTE.packageName.equals(expectedPackage)
                        && className != null && "android.widget.ImageView".contentEquals(className)
                        && !label.isEmpty() && FeedLayoutPolicy.isColumnCard(box, screen.width());
                if (node.isEnabled() && (actionClick || xhsImageCard) && box.valid()) {
                    int index = nodes.size();
                    nodes.add(AccessibilityNodeInfo.obtain(node));
                    cards.add(new FeedLayoutPolicy.Card(index, box, label));
                }
                if (depth >= MAX_DEPTH) {
                    continue;
                }
                int children = Math.min(node.getChildCount(), PageStructure.MAX_CHILDREN);
                for (int index = 0;
                     index < children && visited + pending.size() < MAX_NODES && budget.hasTime(); index++) {
                    AccessibilityNodeInfo child = node.getChild(index);
                    if (child != null) {
                        pending.addLast(child);
                        depths.addLast(depth + 1);
                    }
                }
            } finally {
                ContentScanner.recycle(node);
            }
        }
        while (!pending.isEmpty()) {
            ContentScanner.recycle(pending.removeFirst());
        }
        Snapshot snapshot = new Snapshot(screen.width(), screen.height(), cards, nodes,
                labeledBack, topLeft, commentSheetOpen);
        if (budget.hasTime()) {
            return snapshot;
        }
        snapshot.recycle();
        return Snapshot.empty();
    }

    static boolean clickCard(Snapshot snapshot, int sourceIndex) {
        if (snapshot == null || sourceIndex < 0 || sourceIndex >= snapshot.nodes.size()) {
            return false;
        }
        return EngagementActions.click(snapshot.nodes.get(sourceIndex));
    }

    static FeedLayoutPolicy.Bounds cardBounds(Snapshot snapshot, int sourceIndex) {
        return sourceIndex >= 0 && sourceIndex < snapshot.cards.size()
                ? snapshot.cards.get(sourceIndex).bounds : null;
    }

    static boolean clickBackControl(Snapshot snapshot, ListDetailNavigationPolicy.Action action) {
        if (snapshot == null || action == null) {
            return false;
        }
        if (action == ListDetailNavigationPolicy.Action.CLICK_LABELED_BACK) {
            return EngagementActions.click(snapshot.labeledBack);
        }
        if (action == ListDetailNavigationPolicy.Action.CLICK_TOP_LEFT) {
            return EngagementActions.click(snapshot.topLeft);
        }
        return false;
    }

    private static String labelOf(AccessibilityNodeInfo node) {
        CharSequence description = node.getContentDescription();
        if (description != null && description.length() > 0 && description.length() <= 48) {
            return description.toString();
        }
        if (!node.isEditable()) {
            CharSequence text = node.getText();
            if (text != null && text.length() > 0 && text.length() <= 48) {
                return text.toString();
            }
        }
        return "";
    }
}

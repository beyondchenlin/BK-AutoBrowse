package com.example.videobrowseassistant;

import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Finds and activates like / favorite / comment controls in the active accessibility tree.
 * Recycles every node it allocates except the caller's root.
 */
final class EngagementActions {
    static final class Scan {
        EngagementLabels.Control like =
                new EngagementLabels.Control(EngagementLabels.Kind.NONE, EngagementLabels.State.UNKNOWN);
        EngagementLabels.Control favorite =
                new EngagementLabels.Control(EngagementLabels.Kind.NONE, EngagementLabels.State.UNKNOWN);
        int likeMatches;
        int favoriteMatches;
        int commentOpenMatches;
        int commentSendMatches;
        int editableMatches;
        boolean folderPickerVisible;
        AccessibilityNodeInfo likeNode;
        AccessibilityNodeInfo favoriteNode;
        AccessibilityNodeInfo commentOpenNode;
        AccessibilityNodeInfo commentSendNode;
        AccessibilityNodeInfo editableNode;

        boolean containsDraft(String draft) {
            return editableNode != null && !editableNode.isShowingHintText()
                    && draft != null && !draft.isEmpty()
                    && editableNode.getText() != null && draft.contentEquals(editableNode.getText());
        }

        void recycleOwned() {
            ContentScanner.recycle(likeNode);
            ContentScanner.recycle(favoriteNode);
            ContentScanner.recycle(commentOpenNode);
            ContentScanner.recycle(commentSendNode);
            ContentScanner.recycle(editableNode);
            likeNode = null;
            favoriteNode = null;
            commentOpenNode = null;
            commentSendNode = null;
            editableNode = null;
        }
    }

    private EngagementActions() {
    }

    static Scan scan(AccessibilityNodeInfo root, String expectedPackage, AccessibilityReadBudget budget) {
        Scan scan = new Scan();
        if (root == null || expectedPackage == null || expectedPackage.isEmpty()) {
            return scan;
        }
        Rect screen = new Rect();
        root.getBoundsInScreen(screen);
        int screenWidth = screen.width();
        int screenHeight = screen.height();
        Rect bounds = new Rect();
        Deque<AccessibilityNodeInfo> pending = new ArrayDeque<>();
        // Root is owned by the caller; children we obtain must be recycled or kept in Scan.
        pending.add(AccessibilityNodeInfo.obtain(root));
        int visited = 0;
        while (!pending.isEmpty() && visited < PageStructure.MAX_NODES && budget.hasTime()) {
            AccessibilityNodeInfo node = pending.removeFirst();
            visited++;
            try {
                if (node.getPackageName() == null
                        || !expectedPackage.equals(node.getPackageName().toString())) {
                    continue;
                }
                if (!node.isVisibleToUser()) {
                    continue;
                }
                if (node.isEditable() && !node.isPassword()) {
                    scan.editableMatches++;
                    if (scan.editableMatches == 1) {
                        scan.editableNode = AccessibilityNodeInfo.obtain(node);
                    } else {
                        ContentScanner.recycle(scan.editableNode);
                        scan.editableNode = null;
                    }
                }
                CharSequence description = firstLabel(node);
                node.getBoundsInScreen(bounds);
                String labelText = description == null ? "" : description.toString();
                // Bottom nav / center publish "+" must never become like / favorite / send.
                if (BottomChromePolicy.isForbiddenEngagementTarget(
                        bounds.left, bounds.top, bounds.right, bounds.bottom,
                        screenWidth, screenHeight, labelText)) {
                    int chromeChildren = Math.min(node.getChildCount(), PageStructure.MAX_CHILDREN);
                    for (int index = 0;
                         index < chromeChildren && visited + pending.size() < PageStructure.MAX_NODES
                                 && budget.hasTime(); index++) {
                        AccessibilityNodeInfo child = node.getChild(index);
                        if (child != null) {
                            pending.addLast(child);
                        }
                    }
                    continue;
                }
                CharSequence state = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                        ? node.getStateDescription() : null;
                EngagementLabels.Control control = EngagementLabels.classify(description, state);
                if (control.kind == EngagementLabels.Kind.NONE && !node.isEditable()) {
                    control = EngagementLabels.classify(node.getText(), state);
                }
                if (control.state == EngagementLabels.State.UNKNOWN && node.isCheckable()
                        && (control.kind == EngagementLabels.Kind.LIKE
                        || control.kind == EngagementLabels.Kind.FAVORITE)) {
                    control = new EngagementLabels.Control(control.kind,
                            node.isChecked() ? EngagementLabels.State.ON
                                    : EngagementLabels.State.OFF);
                }
                if (control.kind == EngagementLabels.Kind.FOLDER_PICKER) {
                    scan.folderPickerVisible = true;
                } else if (control.kind == EngagementLabels.Kind.LIKE) {
                    scan.likeMatches++;
                    if (scan.likeMatches == 1) {
                        scan.like = control;
                        scan.likeNode = clickableAncestor(node, expectedPackage, budget);
                    } else {
                        scan.like = new EngagementLabels.Control(
                                EngagementLabels.Kind.NONE, EngagementLabels.State.UNKNOWN);
                        ContentScanner.recycle(scan.likeNode);
                        scan.likeNode = null;
                    }
                } else if (control.kind == EngagementLabels.Kind.FAVORITE) {
                    scan.favoriteMatches++;
                    if (scan.favoriteMatches == 1) {
                        scan.favorite = control;
                        scan.favoriteNode = clickableAncestor(node, expectedPackage, budget);
                    } else {
                        scan.favorite = new EngagementLabels.Control(
                                EngagementLabels.Kind.NONE, EngagementLabels.State.UNKNOWN);
                        ContentScanner.recycle(scan.favoriteNode);
                        scan.favoriteNode = null;
                    }
                } else if (control.kind == EngagementLabels.Kind.COMMENT_OPEN) {
                    scan.commentOpenMatches++;
                    if (scan.commentOpenMatches == 1) {
                        scan.commentOpenNode = clickableAncestor(node, expectedPackage, budget);
                    } else {
                        ContentScanner.recycle(scan.commentOpenNode);
                        scan.commentOpenNode = null;
                    }
                } else if (control.kind == EngagementLabels.Kind.COMMENT_SEND) {
                    scan.commentSendMatches++;
                    if (scan.commentSendMatches == 1) {
                        scan.commentSendNode = clickableAncestor(node, expectedPackage, budget);
                    } else {
                        ContentScanner.recycle(scan.commentSendNode);
                        scan.commentSendNode = null;
                    }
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
        return scan;
    }

    static boolean click(AccessibilityNodeInfo node) {
        return node != null && node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    static boolean fillEditable(AccessibilityNodeInfo editable, String draft) {
        if (editable == null || draft == null || draft.isEmpty()) {
            return false;
        }
        if (!editable.isFocused()) {
            editable.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
            editable.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
        Bundle arguments = new Bundle();
        arguments.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, draft);
        return editable.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments);
    }

    private static CharSequence firstLabel(AccessibilityNodeInfo node) {
        CharSequence description = node.getContentDescription();
        if (description != null && description.length() > 0 && description.length() <= 48) {
            return description;
        }
        CharSequence text = node.isEditable() ? null : node.getText();
        if (text != null && text.length() > 0 && text.length() <= 48) {
            return text;
        }
        return description;
    }

    private static AccessibilityNodeInfo clickableAncestor(
            AccessibilityNodeInfo node, String expectedPackage, AccessibilityReadBudget budget) {
        AccessibilityNodeInfo current = AccessibilityNodeInfo.obtain(node);
        for (int depth = 0; depth < 5 && current != null && budget.hasTime(); depth++) {
            if (!CommentWorkflow.isPackageRoot(current, expectedPackage)) {
                break;
            }
            if (current.isEnabled() && current.isVisibleToUser()
                    && (current.isClickable() || current.isCheckable())) {
                return current;
            }
            AccessibilityNodeInfo parent = current.getParent();
            ContentScanner.recycle(current);
            current = parent;
        }
        ContentScanner.recycle(current);
        return null;
    }
}

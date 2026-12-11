package com.example.videobrowseassistant;

import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.regex.Pattern;

/**
 * Finds and activates like / favorite / comment controls in the active accessibility tree.
 * Recycles every node it allocates except the caller's root.
 */
final class EngagementActions {
    private static final Pattern COUNT_ONLY = Pattern.compile("[0-9]+(?:[.,][0-9]+)*\\s*[万亿kmw]?");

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
        int visibleNodes;
        int clickableNodes;
        int countOnlyNodes;
        int clickableNodesWithId;
        int labeledClickNodes;
        boolean partial;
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

        String diagnosticCounts() {
            return (partial ? "部分读取 " : "读取 ") + visibleNodes + " 节点，可点击 " + clickableNodes
                    + "，纯数字 " + countOnlyNodes + "，有控件 ID " + clickableNodesWithId
                    + "，有点击动作标签 " + labeledClickNodes;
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
                scan.visibleNodes++;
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
                if (!node.isEditable() && !node.isPassword() && !BottomChromePolicy.isForbiddenEngagementTarget(
                        bounds.left, bounds.top, bounds.right, bounds.bottom,
                        screenWidth, screenHeight, labelText)) {
                    inspectControl(scan, node, description, expectedPackage, budget);
                }
                int childCount = node.getChildCount();
                int children = Math.min(childCount, PageStructure.MAX_CHILDREN);
                int index = 0;
                for (;
                     index < children && visited + pending.size() < PageStructure.MAX_NODES
                             && budget.hasTime(); index++) {
                    AccessibilityNodeInfo child = node.getChild(index);
                    if (child != null) {
                        pending.addLast(child);
                    }
                }
                scan.partial |= index < childCount;
            } finally {
                ContentScanner.recycle(node);
            }
        }
        scan.partial |= !pending.isEmpty();
        while (!pending.isEmpty()) {
            ContentScanner.recycle(pending.removeFirst());
        }
        return scan;
    }

    private static void inspectControl(Scan scan, AccessibilityNodeInfo node, CharSequence description,
                                       String expectedPackage, AccessibilityReadBudget budget) {
        AccessibilityNodeInfo.AccessibilityAction click = standardClick(node);
        CharSequence actionLabel = click == null ? null : click.getLabel();
        if (click != null || node.isClickable()) {
            scan.clickableNodes++;
            if (node.getViewIdResourceName() != null) {
                scan.clickableNodesWithId++;
            }
            if (COUNT_ONLY.matcher(EngagementLabels.canonical(description)).matches()) {
                scan.countOnlyNodes++;
            }
            if (!EngagementLabels.canonical(actionLabel).isEmpty()) {
                scan.labeledClickNodes++;
            }
        }
        CharSequence state = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ? node.getStateDescription() : null;
        EngagementLabels.Control control = EngagementLabels.classify(description, state);
        if (control.kind == EngagementLabels.Kind.NONE) {
            control = EngagementLabels.classify(node.getText(), state);
        }
        control = EngagementLabels.agree(control, EngagementLabels.classify(actionLabel, state));
        if (node.isCheckable() && (control.kind == EngagementLabels.Kind.LIKE
                || control.kind == EngagementLabels.Kind.FAVORITE)) {
            EngagementLabels.State checked = node.isChecked() ? EngagementLabels.State.ON : EngagementLabels.State.OFF;
            control = EngagementLabels.agree(control, new EngagementLabels.Control(control.kind, checked));
        }
        switch (control.kind) {
            case FOLDER_PICKER:
                scan.folderPickerVisible = true;
                break;
            case LIKE:
                scan.likeMatches++;
                ContentScanner.recycle(scan.likeNode);
                scan.like = scan.likeMatches == 1 ? control
                        : new EngagementLabels.Control(EngagementLabels.Kind.NONE, EngagementLabels.State.UNKNOWN);
                scan.likeNode = scan.likeMatches == 1 ? clickableAncestor(node, expectedPackage, budget) : null;
                break;
            case FAVORITE:
                scan.favoriteMatches++;
                ContentScanner.recycle(scan.favoriteNode);
                scan.favorite = scan.favoriteMatches == 1 ? control
                        : new EngagementLabels.Control(EngagementLabels.Kind.NONE, EngagementLabels.State.UNKNOWN);
                scan.favoriteNode = scan.favoriteMatches == 1 ? clickableAncestor(node, expectedPackage, budget) : null;
                break;
            case COMMENT_OPEN:
                scan.commentOpenMatches++;
                ContentScanner.recycle(scan.commentOpenNode);
                scan.commentOpenNode = scan.commentOpenMatches == 1
                        ? clickableAncestor(node, expectedPackage, budget) : null;
                break;
            case COMMENT_SEND:
                scan.commentSendMatches++;
                ContentScanner.recycle(scan.commentSendNode);
                scan.commentSendNode = scan.commentSendMatches == 1
                        ? clickableAncestor(node, expectedPackage, budget) : null;
                break;
            default:
                break;
        }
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
        CharSequence text = node.isEditable() || node.isPassword() ? null : node.getText();
        if (text != null && text.length() > 0 && text.length() <= 48) {
            return text;
        }
        return description;
    }

    private static AccessibilityNodeInfo.AccessibilityAction standardClick(AccessibilityNodeInfo node) {
        for (AccessibilityNodeInfo.AccessibilityAction action : node.getActionList()) {
            if (action.getId() == AccessibilityNodeInfo.ACTION_CLICK) {
                return action;
            }
        }
        return null;
    }

    private static AccessibilityNodeInfo clickableAncestor(
            AccessibilityNodeInfo node, String expectedPackage, AccessibilityReadBudget budget) {
        AccessibilityNodeInfo current = AccessibilityNodeInfo.obtain(node);
        for (int depth = 0; depth < 5 && current != null && budget.hasTime(); depth++) {
            if (!CommentWorkflow.isPackageRoot(current, expectedPackage)) {
                break;
            }
            if (current.isEnabled() && current.isVisibleToUser()
                    && (current.isClickable() || current.isCheckable() || standardClick(current) != null)) {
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

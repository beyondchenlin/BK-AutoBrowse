package com.example.videobrowseassistant;

import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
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
        int favoriteDirectMatches;
        int favoriteRailMatches;
        int commentOpenDirectMatches;
        int commentOpenRailMatches;
        int editableMatches;
        int visibleNodes;
        int clickableNodes;
        int countOnlyNodes;
        int clickableNodesWithId;
        int labeledClickNodes;
        int unreadableChildren;
        boolean nodeLimitReached;
        boolean partial;
        boolean folderPickerVisible;
        boolean sensitiveUi;
        boolean commentComposerConfirmed;
        boolean versionedDouyinRail;
        boolean versionedCommentEntry;
        boolean kuaishouFavoriteFromRail;
        boolean kuaishouCommentFromRail;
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
            String details = (partial ? "部分读取 " : "读取 ") + visibleNodes + " 节点，可点击 " + clickableNodes
                    + "，纯数字 " + countOnlyNodes + "，有控件 ID " + clickableNodesWithId
                    + "，有点击动作标签 " + labeledClickNodes;
            if (partial) {
                return details + "，子节点未返回 " + unreadableChildren
                        + " 个" + (nodeLimitReached ? "，已达节点读取上限" : "");
            }
            return details;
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
        return scan(root, expectedPackage, "", budget);
    }

    static Scan scan(AccessibilityNodeInfo root, String expectedPackage, String version,
                     AccessibilityReadBudget budget) {
        Scan scan = new Scan();
        if (root == null || expectedPackage == null || expectedPackage.isEmpty()) {
            return scan;
        }
        Rect screen = new Rect();
        root.getBoundsInScreen(screen);
        Douyin410401Rail rail = Douyin410401Rail.appliesTo(expectedPackage, version)
                ? new Douyin410401Rail(screen) : null;
        KuaishouFeedTargets kuaishou = Platform.KUAISHOU.packageName.equals(expectedPackage)
                ? new KuaishouFeedTargets(screen.width(), screen.height()) : null;
        try {
            inspectWindow(root, expectedPackage, budget, screen, scan, rail, kuaishou);
            if (rail != null && budget.hasTime()) {
                rail.apply(scan);
            }
            if (kuaishou != null && budget.hasTime()) {
                kuaishou.apply(scan);
            }
            return scan;
        } finally {
            if (rail != null) {
                rail.recycle();
            }
            if (kuaishou != null) {
                kuaishou.recycle();
            }
        }
    }

    private static void inspectWindow(AccessibilityNodeInfo root, String expectedPackage,
                                      AccessibilityReadBudget budget, Rect screen, Scan scan,
                                      Douyin410401Rail rail, KuaishouFeedTargets kuaishou) {
        int screenWidth = screen.width();
        int screenHeight = screen.height();
        Rect bounds = new Rect();
        int windowId = root.getWindowId();
        Deque<AccessibilityNodeInfo> pending = new ArrayDeque<>();
        // Root is owned by the caller; children we obtain must be recycled or kept in Scan.
        pending.add(AccessibilityNodeInfo.obtain(root));
        int visited = 0;
        int childQueries = 0;
        while (!pending.isEmpty() && visited < PageStructure.MAX_NODES && budget.hasTime()) {
            AccessibilityNodeInfo node = pending.removeFirst();
            visited++;
            try {
                if (node.getWindowId() != windowId || node.getPackageName() == null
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
                    String hint = EngagementLabels.canonical(node.getHintText());
                    scan.commentComposerConfirmed |= "写评论".equals(hint) || "发表评论".equals(hint)
                            || "添加评论".equals(hint);
                }
                CharSequence description = firstLabel(node);
                String label = EngagementLabels.canonical(description);
                scan.sensitiveUi |= node.isPassword() || "验证码".equals(label) || "手机号登录".equals(label)
                        || "立即登录".equals(label) || "发送私信".equals(label) || "立即支付".equals(label)
                        || "分享到".equals(label);
                scan.commentComposerConfirmed |= ListReadingPolicy.isCommentsHeading(label)
                        || "发送评论".equals(label) || "发布评论".equals(label);
                node.getBoundsInScreen(bounds);
                String labelText = description == null ? "" : description.toString();
                if (!node.isEditable() && !node.isPassword() && !BottomChromePolicy.isForbiddenEngagementTarget(
                        bounds.left, bounds.top, bounds.right, bounds.bottom,
                        screenWidth, screenHeight, labelText)) {
                    String labelPackage = EngagementLabels.supportsSpokenToggles(expectedPackage)
                            && isInVideoActionRail(screen, bounds) ? expectedPackage : "";
                    inspectControl(scan, node, description, bounds, labelPackage, rail, kuaishou);
                }
                int childCount = node.getChildCount();
                int index = 0;
                for (; index < childCount && childQueries < PageStructure.MAX_NODES - 1
                        && budget.hasTime(); index++) {
                    childQueries++;
                    AccessibilityNodeInfo child = node.getChild(index);
                    if (child != null) {
                        pending.addLast(child);
                    } else {
                        scan.unreadableChildren++;
                        scan.partial = true;
                    }
                }
                if (index < childCount) {
                    scan.partial = true;
                    scan.nodeLimitReached |= childQueries >= PageStructure.MAX_NODES - 1;
                }
            } finally {
                ContentScanner.recycle(node);
            }
        }
        scan.partial |= !pending.isEmpty();
        while (!pending.isEmpty()) {
            ContentScanner.recycle(pending.removeFirst());
        }
    }

    private static boolean isInVideoActionRail(Rect screen, Rect bounds) {
        int x = bounds.centerX() - screen.left;
        int y = bounds.centerY() - screen.top;
        return screen.width() >= 200 && screen.height() >= 400 && !bounds.isEmpty() && screen.contains(bounds)
                && x * 100 >= screen.width() * 78
                && y * 100 >= screen.height() * 24 && y * 100 <= screen.height() * 85
                && bounds.width() * 100 <= screen.width() * 27
                && bounds.height() * 100 <= screen.height() * 16;
    }

    private static void inspectControl(Scan scan, AccessibilityNodeInfo node, CharSequence description,
                                       Rect bounds, String labelPackage, Douyin410401Rail rail,
                                       KuaishouFeedTargets kuaishou) {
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
        CharSequence text = node.getText();
        if (TextUtils.isEmpty(state) && !labelPackage.isEmpty()) {
            state = text;
        }
        EngagementLabels.Control control = EngagementLabels.classifyForPackage(labelPackage, description, state);
        if (control.kind == EngagementLabels.Kind.NONE) {
            control = EngagementLabels.classifyForPackage(labelPackage, text, state);
        }
        EngagementLabels.Control clickControl = EngagementLabels.classifyForPackage(labelPackage, actionLabel, state);
        control = EngagementLabels.agree(control, clickControl);
        boolean clickMatches = click != null && (TextUtils.isEmpty(actionLabel) || clickControl.kind == control.kind);
        if (node.isCheckable() && (control.kind == EngagementLabels.Kind.LIKE
                || control.kind == EngagementLabels.Kind.FAVORITE)) {
            EngagementLabels.State checked = node.isChecked() ? EngagementLabels.State.ON : EngagementLabels.State.OFF;
            control = EngagementLabels.agree(control, new EngagementLabels.Control(control.kind, checked));
        }
        if (rail != null) {
            rail.observe(node, bounds, click, control);
        }
        if (kuaishou != null) {
            kuaishou.observe(node, control, bounds, clickMatches, !labelPackage.isEmpty());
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
                scan.likeNode = clickableCopy(node, clickMatches, scan.likeMatches);
                break;
            case FAVORITE:
                scan.favoriteMatches++;
                ContentScanner.recycle(scan.favoriteNode);
                scan.favorite = scan.favoriteMatches == 1 ? control
                        : new EngagementLabels.Control(EngagementLabels.Kind.NONE, EngagementLabels.State.UNKNOWN);
                scan.favoriteNode = clickableCopy(node, clickMatches, scan.favoriteMatches);
                break;
            case COMMENT_OPEN:
                scan.commentOpenMatches++;
                ContentScanner.recycle(scan.commentOpenNode);
                scan.commentOpenNode = clickableCopy(node, clickMatches, scan.commentOpenMatches);
                break;
            case COMMENT_SEND:
                scan.commentSendMatches++;
                ContentScanner.recycle(scan.commentSendNode);
                scan.commentSendNode = clickableCopy(node, clickMatches, scan.commentSendMatches);
                break;
            default:
                break;
        }
    }

    static boolean click(AccessibilityNodeInfo node) {
        return node != null && node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    static boolean fillEditable(AccessibilityNodeInfo editable, String draft) {
        if (editable == null || !editable.isVisibleToUser() || !editable.isEditable()
                || !editable.isEnabled() || editable.isPassword() || TextUtils.isEmpty(draft)
                || (!editable.isShowingHintText() && !TextUtils.isEmpty(editable.getText()))
                || !editable.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT)) {
            return false;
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

    private static AccessibilityNodeInfo clickableCopy(AccessibilityNodeInfo node, boolean clickMatches, int matches) {
        // A child label does not establish the purpose of a clickable parent or whole card.
        return matches == 1 && clickMatches && node.isEnabled() ? AccessibilityNodeInfo.obtain(node) : null;
    }
}

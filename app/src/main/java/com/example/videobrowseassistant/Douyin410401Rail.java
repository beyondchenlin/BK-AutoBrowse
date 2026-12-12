package com.example.videobrowseassistant;

import android.graphics.Rect;
import android.os.Build;
import android.text.TextUtils;
import android.view.accessibility.AccessibilityNodeInfo;

/** Matches the complete right-hand rail seen in the 410401 device sample. */
final class Douyin410401Rail {
    private static final String[] IDS = {"user_avatar", "gt3", "e54", "d_b", "zso"};
    private static final String PREFIX = "com.ss.android.ugc.aweme:id/";
    private final AccessibilityNodeInfo[] nodes = new AccessibilityNodeInfo[IDS.length];
    private final int[] centerY = new int[IDS.length];
    private final Rect window;
    private boolean invalid;

    Douyin410401Rail(Rect window) {
        this.window = new Rect(window);
    }

    static boolean appliesTo(String packageName, String version) {
        return BuildConfig.DEBUG && Platform.DOUYIN.packageName.equals(packageName)
                && "41.4.0 (410401)".equals(version);
    }

    void observe(AccessibilityNodeInfo node, Rect bounds,
                 AccessibilityNodeInfo.AccessibilityAction click, EngagementLabels.Control semantic) {
        String id = node.getViewIdResourceName();
        if (invalid || id == null || !id.startsWith(PREFIX)) {
            return;
        }
        for (int index = 0; index < IDS.length; index++) {
            if (!id.substring(PREFIX.length()).equals(IDS[index])) {
                continue;
            }
            EngagementLabels.Kind expected = index == 1 ? EngagementLabels.Kind.LIKE
                    : index == 2 ? EngagementLabels.Kind.COMMENT_OPEN
                    : index == 3 ? EngagementLabels.Kind.FAVORITE : EngagementLabels.Kind.NONE;
            if (nodes[index] != null || click == null || !node.isEnabled()
                    || semantic.kind != EngagementLabels.Kind.NONE && semantic.kind != expected
                    || !TextUtils.isEmpty(click.getLabel()) && semantic.kind == EngagementLabels.Kind.NONE
                    || !onRail(bounds)) {
                invalid = true;
                return;
            }
            nodes[index] = AccessibilityNodeInfo.obtain(node);
            centerY[index] = (bounds.centerY() - window.top) * 100 / window.height();
            return;
        }
    }

    void apply(EngagementActions.Scan scan) {
        if (invalid || scan.partial || scan.sensitiveUi || scan.editableMatches != 0 || scan.commentComposerConfirmed) {
            return;
        }
        for (int index = 0; index < nodes.length; index++) {
            if (nodes[index] == null || index > 0
                    && (centerY[index] - centerY[index - 1] < 4 || centerY[index] - centerY[index - 1] > 14)) {
                return;
            }
        }
        scan.versionedDouyinRail = true;
        if (scan.likeMatches == 0) {
            scan.like = toggleState(nodes[1], "点赞");
            scan.likeNode = AccessibilityNodeInfo.obtain(nodes[1]);
            scan.likeMatches = 1;
        }
        if (scan.commentOpenMatches == 0) {
            scan.commentOpenNode = AccessibilityNodeInfo.obtain(nodes[2]);
            scan.commentOpenMatches = 1;
            scan.versionedCommentEntry = true;
        }
        if (scan.favoriteMatches == 0) {
            scan.favorite = toggleState(nodes[3], "收藏");
            scan.favoriteNode = AccessibilityNodeInfo.obtain(nodes[3]);
            scan.favoriteMatches = 1;
        }
    }

    void recycle() {
        for (AccessibilityNodeInfo node : nodes) {
            ContentScanner.recycle(node);
        }
    }

    private boolean onRail(Rect bounds) {
        if (window.width() < 200 || window.height() < 400 || window.height() <= window.width()
                || bounds.isEmpty() || !window.contains(bounds)) {
            return false;
        }
        int x = (bounds.centerX() - window.left) * 100 / window.width();
        int y = (bounds.centerY() - window.top) * 100 / window.height();
        int width = bounds.width() * 100 / window.width();
        int height = bounds.height() * 100 / window.height();
        return x >= 83 && x <= 97 && y >= 25 && y <= 85 && width >= 7 && width <= 24 && height >= 3 && height <= 12;
    }

    private static EngagementLabels.Control toggleState(AccessibilityNodeInfo node, String action) {
        CharSequence state = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ? node.getStateDescription() : null;
        EngagementLabels.Control control = EngagementLabels.classifyForPackage(Platform.DOUYIN.packageName,
                action, state);
        if (!node.isCheckable()) {
            return control;
        }
        return EngagementLabels.agree(control, new EngagementLabels.Control(control.kind,
                node.isChecked() ? EngagementLabels.State.ON : EngagementLabels.State.OFF));
    }
}

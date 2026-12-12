package com.example.videobrowseassistant;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;

/** Resolves duplicate feed labels only when a unique direct action aligns with the like button. */
final class KuaishouFeedTargets {
    private static final class Candidate {
        final AccessibilityNodeInfo node;
        final EngagementLabels.Control control;
        final Rect bounds;
        final boolean inRail;

        Candidate(AccessibilityNodeInfo node, EngagementLabels.Control control, Rect bounds, boolean inRail) {
            this.node = AccessibilityNodeInfo.obtain(node);
            this.control = control;
            this.bounds = new Rect(bounds);
            this.inRail = inRail;
        }
    }

    private final List<Candidate> favorites = new ArrayList<>();
    private final List<Candidate> comments = new ArrayList<>();
    private final int width;
    private final int height;
    private Rect likeAnchor;
    private int likeAnchors;

    KuaishouFeedTargets(int width, int height) {
        this.width = width;
        this.height = height;
    }

    void observe(AccessibilityNodeInfo node, EngagementLabels.Control control, Rect bounds,
                 boolean canClick, boolean inRail) {
        if (!canClick || !node.isEnabled()) {
            return;
        }
        switch (control.kind) {
            case LIKE:
                if (inRail && control.state != EngagementLabels.State.CONFLICT) {
                    likeAnchor = ++likeAnchors == 1 ? new Rect(bounds) : null;
                }
                break;
            case FAVORITE:
                favorites.add(new Candidate(node, control, bounds, inRail));
                break;
            case COMMENT_OPEN:
                comments.add(new Candidate(node, control, bounds, inRail));
                break;
            default:
                break;
        }
    }

    void apply(EngagementActions.Scan scan) {
        scan.favoriteDirectMatches = favorites.size();
        scan.commentOpenDirectMatches = comments.size();
        if (likeAnchor == null || scan.partial || scan.sensitiveUi || scan.commentComposerConfirmed
                || scan.editableMatches != 0) {
            return;
        }
        if (scan.favoriteMatches > 1) {
            List<Candidate> aligned = alignedWithLike(favorites);
            scan.favoriteRailMatches = aligned.size();
            if (aligned.size() == 1) {
                Candidate target = aligned.get(0);
                scan.favorite = target.control;
                scan.favoriteNode = AccessibilityNodeInfo.obtain(target.node);
                scan.kuaishouFavoriteFromRail = true;
            }
        }
        if (scan.commentOpenMatches > 1) {
            List<Candidate> aligned = alignedWithLike(comments);
            scan.commentOpenRailMatches = aligned.size();
            if (aligned.size() == 1) {
                scan.commentOpenNode = AccessibilityNodeInfo.obtain(aligned.get(0).node);
                scan.kuaishouCommentFromRail = true;
            }
        }
    }

    private List<Candidate> alignedWithLike(List<Candidate> candidates) {
        List<Candidate> aligned = new ArrayList<>();
        for (Candidate candidate : candidates) {
            int dx = Math.abs(candidate.bounds.centerX() - likeAnchor.centerX());
            int dy = Math.abs(candidate.bounds.centerY() - likeAnchor.centerY());
            if (candidate.inRail && dx * 100 <= width * 8 && dy * 100 >= height * 3
                    && dy * 100 <= height * 36) {
                aligned.add(candidate);
            }
        }
        return aligned;
    }

    void recycle() {
        for (Candidate candidate : favorites) {
            ContentScanner.recycle(candidate.node);
        }
        for (Candidate candidate : comments) {
            ContentScanner.recycle(candidate.node);
        }
    }
}

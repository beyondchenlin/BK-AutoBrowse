package com.example.videobrowseassistant;

/**
 * Pure decision tree for one engagement step before the next swipe.
 * Android node walking lives in {@link EngagementActions}.
 */
final class EngagementPlanner {
    enum Step {
        /** Nothing left to do; caller should swipe. */
        PROCEED_SWIPE,
        CLICK_LIKE,
        SKIP_LIKE_ALREADY,
        SKIP_LIKE_MISSING,
        SKIP_LIKE_UNKNOWN,
        CLICK_FAVORITE,
        SKIP_FAVORITE_ALREADY,
        SKIP_FAVORITE_MISSING,
        SKIP_FAVORITE_UNKNOWN,
        SKIP_FAVORITE_FOLDER_AMBIGUOUS,
        CLICK_COMMENT_OPEN,
        CLICK_COMMENT_SEND,
        FILL_COMMENT,
        /** Editable not ready yet after open; wait and re-scan. */
        RETRY_COMMENT_FILL,
        /** Tap above the sheet to close it (never Back). */
        TAP_DISMISS_COMMENT,
        SKIP_COMMENT_MISSING,
        BLOCKED
    }

    enum Phase {
        LIKE,
        FAVORITE,
        COMMENT_OPEN,
        COMMENT_FILL,
        COMMENT_SEND,
        COMMENT_DISMISS,
        DONE
    }

    static final class Snapshot {
        final boolean sessionRunning;
        final boolean paused;
        final String targetPackage;
        final String ownPackage;
        final boolean likeEnabled;
        final boolean favoriteEnabled;
        final boolean commentEnabled;
        final int likeCount;
        final int favoriteCount;
        final int commentCount;
        final int maximumCount;
        final EngagementLabels.Control like;
        final EngagementLabels.Control favorite;
        final boolean hasCommentOpen;
        final boolean hasCommentSend;
        final boolean hasEditableInput;
        final boolean folderPickerVisible;
        final boolean draftReady;
        final Phase phase;
        /** True after this video opened / filled / sent a comment composer. */
        final boolean commentSurfaceTouched;
        final int fillAttempts;
        final int dismissAttempts;

        Snapshot(boolean sessionRunning, boolean paused, String targetPackage, String ownPackage,
                boolean likeEnabled, boolean favoriteEnabled, boolean commentEnabled,
                int likeCount, int favoriteCount, int commentCount, int maximumCount,
                EngagementLabels.Control like, EngagementLabels.Control favorite,
                boolean hasCommentOpen, boolean hasCommentSend, boolean hasEditableInput,
                boolean folderPickerVisible, boolean draftReady, Phase phase) {
            this(sessionRunning, paused, targetPackage, ownPackage, likeEnabled, favoriteEnabled,
                    commentEnabled, likeCount, favoriteCount, commentCount, maximumCount,
                    like, favorite, hasCommentOpen, hasCommentSend, hasEditableInput,
                    folderPickerVisible, draftReady, phase, false, 0, 0);
        }

        Snapshot(boolean sessionRunning, boolean paused, String targetPackage, String ownPackage,
                boolean likeEnabled, boolean favoriteEnabled, boolean commentEnabled,
                int likeCount, int favoriteCount, int commentCount, int maximumCount,
                EngagementLabels.Control like, EngagementLabels.Control favorite,
                boolean hasCommentOpen, boolean hasCommentSend, boolean hasEditableInput,
                boolean folderPickerVisible, boolean draftReady, Phase phase,
                boolean commentSurfaceTouched, int fillAttempts, int dismissAttempts) {
            this.sessionRunning = sessionRunning;
            this.paused = paused;
            this.targetPackage = targetPackage;
            this.ownPackage = ownPackage;
            this.likeEnabled = likeEnabled;
            this.favoriteEnabled = favoriteEnabled;
            this.commentEnabled = commentEnabled;
            this.likeCount = likeCount;
            this.favoriteCount = favoriteCount;
            this.commentCount = commentCount;
            this.maximumCount = maximumCount;
            this.like = like == null ? new EngagementLabels.Control(
                    EngagementLabels.Kind.NONE, EngagementLabels.State.UNKNOWN) : like;
            this.favorite = favorite == null ? new EngagementLabels.Control(
                    EngagementLabels.Kind.NONE, EngagementLabels.State.UNKNOWN) : favorite;
            this.hasCommentOpen = hasCommentOpen;
            this.hasCommentSend = hasCommentSend;
            this.hasEditableInput = hasEditableInput;
            this.folderPickerVisible = folderPickerVisible;
            this.draftReady = draftReady;
            this.phase = phase == null ? Phase.LIKE : phase;
            this.commentSurfaceTouched = commentSurfaceTouched;
            this.fillAttempts = Math.max(0, fillAttempts);
            this.dismissAttempts = Math.max(0, dismissAttempts);
        }
    }

    private EngagementPlanner() {
    }

    static Step decide(Snapshot snap) {
        return decide(snap, snap == null ? Phase.DONE : snap.phase);
    }

    static Step decide(Snapshot snap, Phase phase) {
        if (snap == null || !snap.sessionRunning || snap.paused) {
            return Step.BLOCKED;
        }
        while (true) {
            switch (phase) {
                case LIKE:
                    if (!snap.likeEnabled || !EngagementPolicy.allowsAutomatedAction(
                            snap.targetPackage, snap.ownPackage, EngagementPolicy.Action.LIKE,
                            true, snap.likeCount, snap.maximumCount)) {
                        phase = Phase.FAVORITE;
                        continue;
                    }
                    if (EngagementLabels.alreadyActive(snap.like)) {
                        return Step.SKIP_LIKE_ALREADY;
                    }
                    if (snap.like.kind == EngagementLabels.Kind.LIKE) {
                        return EngagementLabels.shouldActivate(snap.like)
                                ? Step.CLICK_LIKE : Step.SKIP_LIKE_UNKNOWN;
                    }
                    return Step.SKIP_LIKE_MISSING;

                case FAVORITE:
                    if (!snap.favoriteEnabled || !EngagementPolicy.allowsAutomatedAction(
                            snap.targetPackage, snap.ownPackage, EngagementPolicy.Action.FAVORITE,
                            true, snap.favoriteCount, snap.maximumCount)) {
                        phase = Phase.COMMENT_OPEN;
                        continue;
                    }
                    if (snap.folderPickerVisible) {
                        return Step.SKIP_FAVORITE_FOLDER_AMBIGUOUS;
                    }
                    if (EngagementLabels.alreadyActive(snap.favorite)) {
                        return Step.SKIP_FAVORITE_ALREADY;
                    }
                    if (snap.favorite.kind == EngagementLabels.Kind.FAVORITE) {
                        return EngagementLabels.shouldActivate(snap.favorite)
                                ? Step.CLICK_FAVORITE : Step.SKIP_FAVORITE_UNKNOWN;
                    }
                    return Step.SKIP_FAVORITE_MISSING;

                case COMMENT_OPEN:
                    if (!snap.commentEnabled || !EngagementPolicy.allowsAutomatedAction(
                            snap.targetPackage, snap.ownPackage, EngagementPolicy.Action.COMMENT_SEND,
                            true, snap.commentCount, snap.maximumCount)) {
                        phase = Phase.COMMENT_DISMISS;
                        continue;
                    }
                    if (snap.hasCommentOpen) {
                        return Step.CLICK_COMMENT_OPEN;
                    }
                    return Step.SKIP_COMMENT_MISSING;

                case COMMENT_FILL:
                    if (!snap.commentEnabled || !snap.draftReady) {
                        phase = Phase.COMMENT_DISMISS;
                        continue;
                    }
                    if (snap.hasEditableInput) {
                        return Step.FILL_COMMENT;
                    }
                    if (CommentPanelPolicy.shouldRetryFill(false, snap.fillAttempts)) {
                        return Step.RETRY_COMMENT_FILL;
                    }
                    return Step.SKIP_COMMENT_MISSING;

                case COMMENT_SEND:
                    if (!snap.commentEnabled || !EngagementPolicy.allowsAutomatedAction(
                            snap.targetPackage, snap.ownPackage, EngagementPolicy.Action.COMMENT_SEND,
                            true, snap.commentCount, snap.maximumCount)) {
                        phase = Phase.COMMENT_DISMISS;
                        continue;
                    }
                    if (snap.hasCommentSend && snap.hasEditableInput) {
                        return Step.CLICK_COMMENT_SEND;
                    }
                    return Step.SKIP_COMMENT_MISSING;

                case COMMENT_DISMISS:
                    if (CommentPanelPolicy.shouldTapDismiss(snap.folderPickerVisible,
                            snap.commentSurfaceTouched, snap.hasEditableInput, snap.hasCommentSend,
                            snap.dismissAttempts)) {
                        return Step.TAP_DISMISS_COMMENT;
                    }
                    return Step.PROCEED_SWIPE;

                case DONE:
                default:
                    return Step.PROCEED_SWIPE;
            }
        }
    }

    static Phase advanceAfterUnperformedStep(Step step) {
        switch (step) {
            case CLICK_LIKE:
            case SKIP_LIKE_ALREADY:
            case SKIP_LIKE_MISSING:
            case SKIP_LIKE_UNKNOWN:
                return Phase.FAVORITE;
            case CLICK_FAVORITE:
            case SKIP_FAVORITE_ALREADY:
            case SKIP_FAVORITE_MISSING:
            case SKIP_FAVORITE_UNKNOWN:
                return Phase.COMMENT_OPEN;
            case SKIP_FAVORITE_FOLDER_AMBIGUOUS:
            case CLICK_COMMENT_OPEN:
            case FILL_COMMENT:
            case CLICK_COMMENT_SEND:
            case SKIP_COMMENT_MISSING:
                return Phase.COMMENT_DISMISS;
            default:
                return Phase.DONE;
        }
    }

    /** Next phase after a step that does not click (skip / already). */
    static Phase advanceAfterSkip(Phase phase) {
        if (phase == null) {
            return Phase.DONE;
        }
        switch (phase) {
            case LIKE:
                return Phase.FAVORITE;
            case FAVORITE:
                return Phase.COMMENT_OPEN;
            case COMMENT_OPEN:
            case COMMENT_FILL:
            case COMMENT_SEND:
                return Phase.COMMENT_DISMISS;
            case COMMENT_DISMISS:
            case DONE:
            default:
                return Phase.DONE;
        }
    }

    /** Next phase after a successful click/fill. */
    static Phase advanceAfterAction(Phase phase, Step step) {
        if (step == Step.CLICK_LIKE) {
            return Phase.FAVORITE;
        }
        if (step == Step.CLICK_FAVORITE) {
            return Phase.COMMENT_OPEN;
        }
        if (step == Step.CLICK_COMMENT_OPEN) {
            return Phase.COMMENT_FILL;
        }
        if (step == Step.FILL_COMMENT) {
            return Phase.COMMENT_SEND;
        }
        if (step == Step.CLICK_COMMENT_SEND) {
            return Phase.COMMENT_DISMISS;
        }
        if (step == Step.TAP_DISMISS_COMMENT || step == Step.RETRY_COMMENT_FILL) {
            return phase == null ? Phase.COMMENT_DISMISS : phase;
        }
        return advanceAfterSkip(phase);
    }
}

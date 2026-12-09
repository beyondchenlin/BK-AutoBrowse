package com.example.videobrowseassistant;

/** Deterministic page-state decisions. Unknown pages never authorize a gesture. */
final class PageStateClassifier {
    enum State {
        VIDEO_FEED,
        COMMENT_PANEL,
        PROFILE,
        LOGIN,
        SECURITY_CHALLENGE,
        NETWORK_ERROR,
        DIALOG,
        LOADING,
        OUTSIDE_TARGET,
        UNKNOWN
    }

    enum Recovery {
        CONTINUE,
        CLOSE_COMMENT_PANEL_ONCE,
        WAIT_AND_RECHECK,
        STOP
    }

    static final class Signals {
        final boolean packageMatches;
        final boolean focusedApplicationWindow;
        final boolean partial;
        final boolean hasDialog;
        final boolean login;
        final boolean securityChallenge;
        final boolean networkError;
        final boolean loading;
        final boolean profile;
        final boolean commentControl;
        final boolean playbackControl;
        final boolean socialControl;
        final int editableNodes;
        final int scrollableNodes;
        final int inspectedNodes;
        final String contentId;

        Signals(boolean packageMatches, boolean focusedApplicationWindow, boolean partial,
                boolean hasDialog, boolean login, boolean securityChallenge, boolean networkError,
                boolean loading, boolean profile, boolean commentControl, boolean playbackControl,
                boolean socialControl, int editableNodes, int scrollableNodes, String contentId) {
            this(packageMatches, focusedApplicationWindow, partial, hasDialog, login,
                    securityChallenge, networkError, loading, profile, commentControl,
                    playbackControl, socialControl, editableNodes, scrollableNodes, contentId, 0);
        }

        Signals(boolean packageMatches, boolean focusedApplicationWindow, boolean partial,
                boolean hasDialog, boolean login, boolean securityChallenge, boolean networkError,
                boolean loading, boolean profile, boolean commentControl, boolean playbackControl,
                boolean socialControl, int editableNodes, int scrollableNodes, String contentId,
                int inspectedNodes) {
            this.packageMatches = packageMatches;
            this.focusedApplicationWindow = focusedApplicationWindow;
            this.partial = partial;
            this.hasDialog = hasDialog;
            this.login = login;
            this.securityChallenge = securityChallenge;
            this.networkError = networkError;
            this.loading = loading;
            this.profile = profile;
            this.commentControl = commentControl;
            this.playbackControl = playbackControl;
            this.socialControl = socialControl;
            this.editableNodes = Math.max(0, editableNodes);
            this.scrollableNodes = Math.max(0, scrollableNodes);
            this.inspectedNodes = Math.max(0, inspectedNodes);
            this.contentId = contentId == null ? "" : contentId;
        }

        String describe() {
            return "package=" + packageMatches
                    + ",focusedWindow=" + focusedApplicationWindow
                    + ",partial=" + partial
                    + ",dialog=" + hasDialog
                    + ",login=" + login
                    + ",security=" + securityChallenge
                    + ",network=" + networkError
                    + ",loading=" + loading
                    + ",profile=" + profile
                    + ",commentControl=" + commentControl
                    + ",playbackControl=" + playbackControl
                    + ",socialControl=" + socialControl
                    + ",editable=" + editableNodes
                    + ",scrollable=" + scrollableNodes
                    + ",identity=" + !contentId.isEmpty()
                    + ",nodes=" + inspectedNodes;
        }
    }

    static final class Result {
        final State state;
        final Recovery recovery;
        final String contentId;
        final String diagnostic;

        Result(State state, Recovery recovery, String contentId) {
            this(state, recovery, contentId, "");
        }

        Result(State state, Recovery recovery, String contentId, String diagnostic) {
            this.state = state;
            this.recovery = recovery;
            this.contentId = contentId == null ? "" : contentId;
            this.diagnostic = diagnostic == null ? "" : diagnostic;
        }

        boolean isVideoFeed() {
            return state == State.VIDEO_FEED;
        }

        /** Stable identity is optional for browse continue; required only for transition proof. */
        boolean hasStableContentId() {
            return isVideoFeed() && !contentId.isEmpty();
        }
    }

    private PageStateClassifier() {
    }

    static Result unknown(String reason) {
        return new Result(State.UNKNOWN, Recovery.STOP, "", reason);
    }

    static Result waiting(String reason) {
        return new Result(State.LOADING, Recovery.WAIT_AND_RECHECK, "", reason);
    }

    static Result classify(Signals signals) {
        if (signals == null) {
            return new Result(State.OUTSIDE_TARGET, Recovery.STOP, "", "no active accessibility root");
        }
        String diagnostic = signals.describe();
        if (!signals.packageMatches) {
            return new Result(State.OUTSIDE_TARGET, Recovery.STOP, "", "target package mismatch; " + diagnostic);
        }
        if (!signals.focusedApplicationWindow) {
            return new Result(State.OUTSIDE_TARGET, Recovery.STOP, "",
                    "application window not active/focused; " + diagnostic);
        }
        if (signals.securityChallenge) {
            return result(State.SECURITY_CHALLENGE, diagnostic);
        }
        if (signals.login) {
            return result(State.LOGIN, diagnostic);
        }
        if (signals.networkError) {
            return result(State.NETWORK_ERROR, diagnostic);
        }
        if (signals.hasDialog) {
            return result(State.DIALOG, diagnostic);
        }
        if (signals.profile) {
            return result(State.PROFILE, diagnostic);
        }
        if (signals.loading) {
            return result(State.LOADING, diagnostic);
        }
        if (signals.commentControl && signals.editableNodes > 0) {
            return result(State.COMMENT_PANEL, diagnostic);
        }
        // ClipPilot auto-swipe does not require a content identity. Keep feed-chrome guards so
        // login/security/profile/dialog pages still stop, but allow real feeds whose tree lacks
        // title text or exact dual action labels.
        boolean feedChrome = signals.commentControl || signals.socialControl || signals.playbackControl;
        if (signals.editableNodes > 0 || signals.scrollableNodes == 0 || !feedChrome) {
            String reason = signals.editableNodes > 0 ? "unexpected editable control"
                    : signals.scrollableNodes == 0 ? "no scrollable content container"
                    : "feed action controls not exposed";
            return new Result(State.UNKNOWN, Recovery.STOP, "", reason + "; " + diagnostic);
        }
        return new Result(State.VIDEO_FEED, Recovery.CONTINUE, signals.contentId, diagnostic);
    }

    private static Result result(State state, String diagnostic) {
        Recovery recovery;
        switch (state) {
            case VIDEO_FEED:
                recovery = Recovery.CONTINUE;
                break;
            case COMMENT_PANEL:
                recovery = Recovery.CLOSE_COMMENT_PANEL_ONCE;
                break;
            case LOADING:
            case NETWORK_ERROR:
                recovery = Recovery.WAIT_AND_RECHECK;
                break;
            default:
                recovery = Recovery.STOP;
                break;
        }
        return new Result(state, recovery, "", diagnostic);
    }
}

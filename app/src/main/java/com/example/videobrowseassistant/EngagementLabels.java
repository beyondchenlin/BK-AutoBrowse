package com.example.videobrowseassistant;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure label / state classification for engagement controls. No Android types. */
final class EngagementLabels {
    private static final Pattern COUNTED_CONTROL = Pattern.compile(
            "^(点赞|未点赞|已点赞|取消点赞|收藏|未收藏|已收藏|取消收藏|评论|查看评论|打开评论)"
                    + "[,，:：\\s]*[0-9]+(?:[.,][0-9]+)*\\s*[万亿kmw]?\\s*(?:次|条)?"
                    + "(?:[,，\\s]+(未点赞|已点赞|未收藏|已收藏))?$");
    private static final String SPOKEN_STATE = "(未点赞|已点赞|未收藏|已收藏|未选中|已选中|选中)";
    private static final String SEPARATOR = "[\\s,，、:：。]*";
    private static final Pattern SPOKEN_TOGGLE = Pattern.compile(
            "^(?:" + SPOKEN_STATE + SEPARATOR + ")?(喜欢|点赞|收藏)"
                    + "(?:" + SEPARATOR + "[0-9]+(?:[.,][0-9]+)*\\s*[万亿]?)?"
                    + "(?:" + SEPARATOR + SPOKEN_STATE + ")?(?:" + SEPARATOR + "按钮)?"
                    + "(?:" + SEPARATOR + "点[按赞]两次(?:可以|即可)激活)?" + SEPARATOR + "$");

    enum Kind {
        NONE,
        LIKE,
        FAVORITE,
        COMMENT_OPEN,
        COMMENT_SEND,
        FOLDER_PICKER
    }

    enum State {
        UNKNOWN,
        OFF,
        ON,
        CONFLICT
    }

    static final class Control {
        final Kind kind;
        final State state;

        Control(Kind kind, State state) {
            this.kind = kind == null ? Kind.NONE : kind;
            this.state = state == null ? State.UNKNOWN : state;
        }
    }

    private EngagementLabels() {
    }

    static Control classifyForPackage(String packageName, CharSequence actionLabel, CharSequence stateLabel) {
        if (supportsSpokenToggles(packageName)) {
            Matcher spoken = SPOKEN_TOGGLE.matcher(canonical(actionLabel));
            if (spoken.matches()
                    && (!"喜欢".equals(spoken.group(2)) || Platform.DOUYIN.packageName.equals(packageName))) {
                Kind kind = "收藏".equals(spoken.group(2)) ? Kind.FAVORITE : Kind.LIKE;
                Control prefix = new Control(kind, spokenState(kind, spoken.group(1)));
                Control suffix = new Control(kind, spokenState(kind, spoken.group(3)));
                Control state = new Control(kind, spokenState(kind, canonical(stateLabel)));
                return agree(agree(prefix, suffix), state);
            }
        }
        return classify(actionLabel, stateLabel);
    }

    static boolean supportsSpokenToggles(String packageName) {
        return Platform.DOUYIN.packageName.equals(packageName) || Platform.KUAISHOU.packageName.equals(packageName)
                || Platform.REDNOTE.packageName.equals(packageName);
    }

    private static State spokenState(Kind kind, String state) {
        if ("未选中".equals(state)) {
            return State.OFF;
        }
        if ("已选中".equals(state) || "选中".equals(state)) {
            return State.ON;
        }
        State matching = kind == Kind.LIKE ? likeState(state) : favoriteState(state);
        State other = kind == Kind.LIKE ? favoriteState(state) : likeState(state);
        return other == State.UNKNOWN ? matching : State.CONFLICT;
    }

    static Control classify(CharSequence actionDescription, CharSequence stateDescription) {
        String action = canonical(actionDescription);
        String state = canonical(stateDescription);
        if (action.isEmpty()) {
            return new Control(Kind.NONE, State.UNKNOWN);
        }
        Matcher counted = COUNTED_CONTROL.matcher(action);
        if (counted.matches()) {
            action = counted.group(1);
            String inlineState = counted.group(2);
            if (inlineState != null) {
                if (!state.isEmpty() && !state.equals(inlineState)) {
                    return new Control(classify(action, null).kind, State.CONFLICT);
                }
                state = inlineState;
            }
        }
        if (isFolderPicker(action)) {
            return new Control(Kind.FOLDER_PICKER, State.UNKNOWN);
        }
        if (isCommentSend(action)) {
            return new Control(Kind.COMMENT_SEND, State.UNKNOWN);
        }
        if (isCommentOpen(action)) {
            return new Control(Kind.COMMENT_OPEN, State.UNKNOWN);
        }
        if (isLikedAction(action)) {
            return new Control(Kind.LIKE, combine(State.ON, likeState(state)));
        }
        if (isUnlikedAction(action)) {
            return new Control(Kind.LIKE, combine(State.OFF, likeState(state)));
        }
        if (isLikeAction(action)) {
            return new Control(Kind.LIKE, likeState(state));
        }
        if (isFavoritedAction(action)) {
            return new Control(Kind.FAVORITE, combine(State.ON, favoriteState(state)));
        }
        if (isUnfavoritedAction(action)) {
            return new Control(Kind.FAVORITE, combine(State.OFF, favoriteState(state)));
        }
        if (isFavoriteAction(action)) {
            return new Control(Kind.FAVORITE, favoriteState(state));
        }
        return new Control(Kind.NONE, State.UNKNOWN);
    }

    /** True when this control should be clicked to turn the action on (not already on). */
    static boolean shouldActivate(Control control) {
        if (control == null || control.kind == Kind.NONE || control.kind == Kind.FOLDER_PICKER) {
            return false;
        }
        if (control.kind == Kind.COMMENT_OPEN || control.kind == Kind.COMMENT_SEND) {
            return true;
        }
        return control.state == State.OFF;
    }

    static boolean alreadyActive(Control control) {
        return control != null
                && (control.kind == Kind.LIKE || control.kind == Kind.FAVORITE)
                && control.state == State.ON;
    }

    static Control agree(Control first, Control second) {
        if (first.kind == Kind.NONE) {
            return second;
        }
        if (second.kind == Kind.NONE) {
            return first;
        }
        if (first.kind != second.kind) {
            return new Control(Kind.NONE, State.CONFLICT);
        }
        if (first.state == State.UNKNOWN) {
            return second;
        }
        return new Control(first.kind, combine(first.state, second.state));
    }

    private static State combine(State fromAction, State fromState) {
        if (fromState == State.UNKNOWN || fromAction == fromState) {
            return fromAction;
        }
        return State.CONFLICT;
    }

    private static State likeState(String state) {
        if ("已点赞".equals(state) || "liked".equals(state)) {
            return State.ON;
        }
        if ("未点赞".equals(state) || "not liked".equals(state)) {
            return State.OFF;
        }
        return State.UNKNOWN;
    }

    private static State favoriteState(String state) {
        if ("已收藏".equals(state) || "saved".equals(state)) {
            return State.ON;
        }
        if ("未收藏".equals(state) || "not saved".equals(state)) {
            return State.OFF;
        }
        return State.UNKNOWN;
    }

    private static boolean isLikeAction(String action) {
        return "点赞".equals(action) || "like".equals(action);
    }

    private static boolean isLikedAction(String action) {
        return "已点赞".equals(action) || "取消点赞".equals(action)
                || "liked".equals(action) || "unlike".equals(action);
    }

    private static boolean isUnlikedAction(String action) {
        return "未点赞".equals(action) || "not liked".equals(action);
    }

    private static boolean isFavoriteAction(String action) {
        return "收藏".equals(action) || "favorite".equals(action) || "save".equals(action);
    }

    private static boolean isFavoritedAction(String action) {
        return "已收藏".equals(action) || "取消收藏".equals(action) || "saved".equals(action)
                || "remove from favorites".equals(action) || "remove from saved".equals(action);
    }

    private static boolean isUnfavoritedAction(String action) {
        return "未收藏".equals(action) || "not saved".equals(action);
    }

    private static boolean isCommentOpen(String action) {
        return "评论".equals(action) || "查看评论".equals(action) || "打开评论".equals(action)
                || "写评论".equals(action) || "comments".equals(action)
                || "view comments".equals(action) || "add comment".equals(action);
    }

    private static boolean isCommentSend(String action) {
        return "发送".equals(action) || "发送评论".equals(action)
                || "发布评论".equals(action) || "send".equals(action)
                || "send comment".equals(action) || "post comment".equals(action);
    }

    private static boolean isFolderPicker(String action) {
        return action.contains("收藏夹") || action.contains("collection")
                || action.contains("choose folder") || action.contains("select folder")
                || action.contains("add to favorites") || "选择收藏夹".equals(action)
                || "添加到收藏夹".equals(action);
    }

    static String canonical(CharSequence text) {
        if (text == null || text.length() == 0 || text.length() > 48) {
            return "";
        }
        return text.toString().trim().toLowerCase(Locale.ROOT);
    }
}

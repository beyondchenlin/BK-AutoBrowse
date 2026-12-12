package com.example.videobrowseassistant;

import android.content.SharedPreferences;

/**
 * User toggles and per-session counters for automated like / favorite / comment-send.
 * Automated comment sending requires a separate opt-in.
 */
final class EngagementSession {
    static final String KEY_AUTO_LIKE_ENABLED = "auto_like_enabled";
    static final String KEY_AUTO_FAVORITE_ENABLED = "auto_favorite_enabled";
    // Require fresh opt-in after upgrading from builds that defaulted to sending comments.
    static final String KEY_AUTO_COMMENT_ENABLED = "auto_comment_opt_in";
    static final String KEY_LIKE_COUNT = "session_auto_like_count";
    static final String KEY_FAVORITE_COUNT = "session_auto_favorite_count";
    static final String KEY_COMMENT_COUNT = "session_auto_comment_count";

    /** Soft per-session cap so one run cannot spam endlessly. */
    static final int MAX_ACTIONS_PER_SESSION = 40;

    /** Short safe drafts used when no prepared comment draft exists. */
    static final String[] DEFAULT_COMMENT_DRAFTS = new String[]{
            "学到了，谢谢分享。",
            "说得很清楚，收藏了。",
            "很有收获，感谢分享。"
    };

    private EngagementSession() {
    }

    static boolean isLikeEnabled(SharedPreferences preferences) {
        return preferences != null && preferences.getBoolean(KEY_AUTO_LIKE_ENABLED, true);
    }

    static boolean isFavoriteEnabled(SharedPreferences preferences) {
        return preferences != null && preferences.getBoolean(KEY_AUTO_FAVORITE_ENABLED, true);
    }

    static boolean isCommentEnabled(SharedPreferences preferences) {
        return preferences != null && preferences.getBoolean(KEY_AUTO_COMMENT_ENABLED, false);
    }

    static int likeCount(SharedPreferences preferences) {
        return preferences == null ? 0 : Math.max(0, preferences.getInt(KEY_LIKE_COUNT, 0));
    }

    static int favoriteCount(SharedPreferences preferences) {
        return preferences == null ? 0 : Math.max(0, preferences.getInt(KEY_FAVORITE_COUNT, 0));
    }

    static int commentCount(SharedPreferences preferences) {
        return preferences == null ? 0 : Math.max(0, preferences.getInt(KEY_COMMENT_COUNT, 0));
    }

    static void incrementLike(SharedPreferences preferences) {
        if (preferences != null) {
            preferences.edit().putInt(KEY_LIKE_COUNT, likeCount(preferences) + 1).apply();
        }
    }

    static void incrementFavorite(SharedPreferences preferences) {
        if (preferences != null) {
            preferences.edit().putInt(KEY_FAVORITE_COUNT, favoriteCount(preferences) + 1).apply();
        }
    }

    static void incrementComment(SharedPreferences preferences) {
        if (preferences != null) {
            preferences.edit().putInt(KEY_COMMENT_COUNT, commentCount(preferences) + 1).apply();
        }
    }

    static void clearSessionCounts(SharedPreferences.Editor editor) {
        if (editor != null) {
            editor.remove(KEY_LIKE_COUNT).remove(KEY_FAVORITE_COUNT).remove(KEY_COMMENT_COUNT);
        }
    }

    static String resolveCommentDraft(SharedPreferences preferences, long nowMs, int swipeOrdinal) {
        String prepared = InteractionSession.freshDraft(preferences, nowMs);
        if (!prepared.isEmpty()) {
            return prepared;
        }
        String[] drafts = DEFAULT_COMMENT_DRAFTS;
        int index = swipeOrdinal < 0 ? 0 : swipeOrdinal % drafts.length;
        return drafts[index];
    }
}

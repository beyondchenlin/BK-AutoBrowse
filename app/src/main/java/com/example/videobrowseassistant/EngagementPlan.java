package com.example.videobrowseassistant;

import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.TreeSet;

/**
 * Random per-session engagement plan: how many likes / favorites / comments happen in one
 * user-started session, and on which session-wide video ordinals (0 .. totalVideos-1).
 *
 * <p>Like and favorite targets are 10%..20% of the planned videos (50 videos -> 5..10).
 * The comment target is 1 or 2 for the whole session (hard cap 3), never per platform.
 * Each action's ordinals are spread with one pick per equal segment, so they do not pile up
 * at the start. The plan is written once when the session starts and kept in preferences, so an
 * exception revisit or a rebuilt runner keeps the same targets and ordinals.</p>
 */
final class EngagementPlan {
    static final String KEY_PLAN_STARTED_AT = "session_engagement_plan_started_at";
    static final String KEY_TOTAL_VIDEOS = "session_engagement_plan_total_videos";
    static final String KEY_LIKE_TARGET = "session_engagement_like_target";
    static final String KEY_FAVORITE_TARGET = "session_engagement_favorite_target";
    static final String KEY_COMMENT_TARGET = "session_engagement_comment_target";
    static final String KEY_LIKE_ORDINALS = "session_engagement_like_ordinals";
    static final String KEY_FAVORITE_ORDINALS = "session_engagement_favorite_ordinals";
    static final String KEY_COMMENT_ORDINALS = "session_engagement_comment_ordinals";
    /** Session-wide counted videos completed so far (all platforms, including parked progress). */
    static final String KEY_COMPLETED_VIDEOS = "session_engagement_completed_videos";

    static final int LIKE_FAVORITE_MIN_PERCENT = 10;
    static final int LIKE_FAVORITE_MAX_PERCENT = 20;
    static final int COMMENT_MIN = 1;
    static final int COMMENT_MAX = 2;
    static final int COMMENT_HARD_CAP = 3;

    private EngagementPlan() {
    }

    /** Immutable generated plan. */
    static final class Plan {
        final int totalVideos;
        final int likeTarget;
        final int favoriteTarget;
        final int commentTarget;
        final List<Integer> likeOrdinals;
        final List<Integer> favoriteOrdinals;
        final List<Integer> commentOrdinals;

        Plan(int totalVideos, List<Integer> likeOrdinals, List<Integer> favoriteOrdinals,
             List<Integer> commentOrdinals) {
            this.totalVideos = Math.max(0, totalVideos);
            this.likeOrdinals = Collections.unmodifiableList(new ArrayList<>(likeOrdinals));
            this.favoriteOrdinals = Collections.unmodifiableList(new ArrayList<>(favoriteOrdinals));
            this.commentOrdinals = Collections.unmodifiableList(new ArrayList<>(commentOrdinals));
            this.likeTarget = this.likeOrdinals.size();
            this.favoriteTarget = this.favoriteOrdinals.size();
            this.commentTarget = this.commentOrdinals.size();
        }
    }

    // ---- Pure generation ---------------------------------------------------------------------

    /** Planned videos of the session: frozen per-platform quotas, else queue length x quota. */
    static int totalVideos(ResearchPlan plan, List<String> queue, int quota) {
        if (plan != null) {
            return Math.max(0, plan.total());
        }
        int size = queue == null ? 0 : queue.size();
        return Math.max(0, size * Math.max(0, quota));
    }

    /** At least one when a single action fits within 20 percent of the planned batch. */
    static int likeFavoriteMinimum(int totalVideos) {
        int total = Math.max(0, totalVideos);
        int minimum = total * LIKE_FAVORITE_MIN_PERCENT / 100;
        return total * LIKE_FAVORITE_MAX_PERCENT >= 100 ? Math.max(1, minimum) : minimum;
    }

    /** ceil(total * 20%), never above total. */
    static int likeFavoriteMaximum(int totalVideos) {
        int total = Math.max(0, totalVideos);
        int high = (total * LIKE_FAVORITE_MAX_PERCENT + 99) / 100;
        return Math.min(total, high);
    }

    static int randomLikeFavoriteTarget(int totalVideos, Random random) {
        int low = likeFavoriteMinimum(totalVideos);
        int high = likeFavoriteMaximum(totalVideos);
        if (high <= low) {
            return low;
        }
        return low + random.nextInt(high - low + 1);
    }

    /** Whole-session comments: 1 or 2, hard cap 3, never more than the planned videos. */
    static int randomCommentTarget(int totalVideos, Random random) {
        int total = Math.max(0, totalVideos);
        if (total <= 0) {
            return 0;
        }
        int target = COMMENT_MIN + random.nextInt(COMMENT_MAX - COMMENT_MIN + 1);
        return Math.min(total, Math.min(COMMENT_HARD_CAP, target));
    }

    /**
     * Picks {@code count} distinct ordinals in [0, totalVideos), spread by splitting the range into
     * {@code count} near-equal segments and choosing one random ordinal inside each segment.
     */
    static List<Integer> spreadOrdinals(int totalVideos, int count, Random random) {
        TreeSet<Integer> picked = new TreeSet<>();
        int total = Math.max(0, totalVideos);
        int wanted = Math.max(0, Math.min(count, total));
        if (wanted == 0) {
            return new ArrayList<>();
        }
        for (int segment = 0; segment < wanted; segment++) {
            int start = (int) ((long) segment * total / wanted);
            int end = (int) ((long) (segment + 1) * total / wanted);
            if (end <= start) {
                end = start + 1;
            }
            picked.add(start + random.nextInt(end - start));
        }
        return new ArrayList<>(picked);
    }

    static Plan generate(int totalVideos, Random random) {
        int total = Math.max(0, totalVideos);
        Random rng = random == null ? new Random() : random;
        List<Integer> likes = spreadOrdinals(total, randomLikeFavoriteTarget(total, rng), rng);
        List<Integer> favorites = spreadOrdinals(total, randomLikeFavoriteTarget(total, rng), rng);
        List<Integer> comments = spreadOrdinals(total, randomCommentTarget(total, rng), rng);
        return new Plan(total, likes, favorites, comments);
    }

    // ---- Persistence -------------------------------------------------------------------------

    /** Called from the single session-start writer: draws a fresh plan for this session. */
    static void startSession(SharedPreferences.Editor editor, long startedAt, int totalVideos,
                             Random random) {
        if (editor == null) {
            return;
        }
        Plan plan = generate(totalVideos, random);
        editor.putLong(KEY_PLAN_STARTED_AT, startedAt)
                .putInt(KEY_TOTAL_VIDEOS, plan.totalVideos)
                .putInt(KEY_LIKE_TARGET, plan.likeTarget)
                .putInt(KEY_FAVORITE_TARGET, plan.favoriteTarget)
                .putInt(KEY_COMMENT_TARGET, plan.commentTarget)
                .putString(KEY_LIKE_ORDINALS, encode(plan.likeOrdinals))
                .putString(KEY_FAVORITE_ORDINALS, encode(plan.favoriteOrdinals))
                .putString(KEY_COMMENT_ORDINALS, encode(plan.commentOrdinals))
                .remove(KEY_COMPLETED_VIDEOS);
    }

    static void clearSession(SharedPreferences.Editor editor) {
        if (editor == null) {
            return;
        }
        editor.remove(KEY_PLAN_STARTED_AT)
                .remove(KEY_TOTAL_VIDEOS)
                .remove(KEY_LIKE_TARGET)
                .remove(KEY_FAVORITE_TARGET)
                .remove(KEY_COMMENT_TARGET)
                .remove(KEY_LIKE_ORDINALS)
                .remove(KEY_FAVORITE_ORDINALS)
                .remove(KEY_COMMENT_ORDINALS)
                .remove(KEY_COMPLETED_VIDEOS);
    }

    /** True when a plan was drawn for the session that started at {@code startedAt}. */
    static boolean hasPlanFor(SharedPreferences preferences, long startedAt) {
        return preferences != null && startedAt > 0L && preferences.contains(KEY_PLAN_STARTED_AT)
                && preferences.getLong(KEY_PLAN_STARTED_AT, 0L) == startedAt;
    }

    /**
     * Loads the saved plan of the running session. A running session without a saved plan (for
     * example started by an older build) gets one drawn now and saved, so it stays stable.
     */
    static Plan loadOrCreate(SharedPreferences preferences) {
        if (preferences == null) {
            return new Plan(0, Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        }
        long startedAt = SessionStore.startedAt(preferences);
        if (SessionStore.isRunning(preferences) && !hasPlanFor(preferences, startedAt)) {
            List<String> queue = SessionTaskQueue.parse(
                    preferences.getString(SessionKeys.SESSION_QUEUE, ""));
            ResearchPlan frozen = SessionStore.frozenPlan(preferences, queue);
            int quota = preferences.getInt(SessionKeys.SESSION_TASK_QUOTA,
                    SessionKeys.DEFAULT_VIDEOS_PER_APP);
            int total = totalVideos(frozen, queue, quota);
            SharedPreferences.Editor editor = preferences.edit();
            startSession(editor, startedAt, total, new Random());
            editor.apply();
        }
        return new Plan(
                Math.max(0, preferences.getInt(KEY_TOTAL_VIDEOS, 0)),
                decode(preferences.getString(KEY_LIKE_ORDINALS, "")),
                decode(preferences.getString(KEY_FAVORITE_ORDINALS, "")),
                decode(preferences.getString(KEY_COMMENT_ORDINALS, "")));
    }

    // ---- Session-wide video ordinal ----------------------------------------------------------

    static int completedVideos(SharedPreferences preferences) {
        return preferences == null ? 0 : Math.max(0, preferences.getInt(KEY_COMPLETED_VIDEOS, 0));
    }

    /** The ordinal of the video currently on screen: how many counted videos were swiped away. */
    static int currentVideoOrdinal(SharedPreferences preferences) {
        return completedVideos(preferences);
    }

    /** Call once per completed swipe that counts as a video (same rule as the stats counter). */
    static void recordVideoCompleted(SharedPreferences preferences) {
        if (preferences != null) {
            preferences.edit().putInt(KEY_COMPLETED_VIDEOS, completedVideos(preferences) + 1).apply();
        }
    }

    // ---- Decisions ---------------------------------------------------------------------------

    static boolean likeScheduled(Plan plan, int ordinal) {
        return plan != null && plan.likeOrdinals.contains(ordinal);
    }

    static boolean favoriteScheduled(Plan plan, int ordinal) {
        return plan != null && plan.favoriteOrdinals.contains(ordinal);
    }

    static boolean commentScheduled(Plan plan, int ordinal) {
        return plan != null && plan.commentOrdinals.contains(ordinal);
    }

    static String describe(Plan plan, boolean commentEnabled) {
        if (plan == null) {
            return "";
        }
        return "本轮计划 " + plan.totalVideos + " 条：随机点赞 " + plan.likeTarget
                + " 次" + humanOrdinals(plan.likeOrdinals) + "，收藏 " + plan.favoriteTarget
                + " 次" + humanOrdinals(plan.favoriteOrdinals)
                + (commentEnabled ? "，评论 " + plan.commentTarget + " 次" + humanOrdinals(plan.commentOrdinals)
                        : "，评论 0 次") + "。";
    }

    private static String humanOrdinals(List<Integer> ordinals) {
        if (ordinals.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder("（第 ");
        for (int i = 0; i < ordinals.size(); i++) {
            if (i > 0) {
                builder.append('、');
            }
            builder.append(ordinals.get(i) + 1);
        }
        return builder.append(" 条）").toString();
    }

    static String encode(List<Integer> ordinals) {
        StringBuilder builder = new StringBuilder();
        for (Integer ordinal : ordinals) {
            if (builder.length() > 0) {
                builder.append(',');
            }
            builder.append(ordinal);
        }
        return builder.toString();
    }

    static List<Integer> decode(String raw) {
        TreeSet<Integer> ordinals = new TreeSet<>();
        if (raw != null && !raw.trim().isEmpty()) {
            for (String part : raw.split(",")) {
                try {
                    int value = Integer.parseInt(part.trim());
                    if (value >= 0) {
                        ordinals.add(value);
                    }
                } catch (NumberFormatException ignored) {
                    // Skip malformed entries; a corrupt ordinal must not crash the session.
                }
            }
        }
        return new ArrayList<>(ordinals);
    }
}

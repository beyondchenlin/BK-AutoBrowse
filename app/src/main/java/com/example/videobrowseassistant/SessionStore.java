package com.example.videobrowseassistant;

import android.content.SharedPreferences;

import java.util.List;
import java.util.Random;

/**
 * The only writer for session lifecycle state. Every start and every stop path (activity button,
 * notification action, service completion/timeout/interruption, stale-session normalization)
 * goes through {@link #start} and {@link #stop}, so the set of keys that is written or cleared
 * can no longer drift between components.
 */
final class SessionStore {
    static final long UNLIMITED_TIME = -1L;

    private SessionStore() {
    }

    /** Persists the next-session configuration and the frozen snapshot, then marks it running. */
    static void start(SharedPreferences preferences, List<String> queue, int quota, long startedAt,
                      ContentTargeting.Config targeting, String summary) {
        startSnapshot(preferences, queue, quota, null, startedAt, targeting, summary);
    }

    static void start(SharedPreferences preferences, ResearchPlan plan, long startedAt,
                      ContentTargeting.Config targeting, String summary) {
        if (plan == null || plan.order().isEmpty() || !plan.withinBudget()) {
            return;
        }
        startSnapshot(preferences, plan.order(), plan.quota(plan.order().get(0)),
                plan, startedAt, targeting, summary);
    }

    private static void startSnapshot(SharedPreferences preferences, List<String> queue, int quota,
                                      ResearchPlan plan, long startedAt,
                                      ContentTargeting.Config targeting, String summary) {
        if (preferences == null || queue == null || queue.isEmpty() || startedAt <= 0L) {
            return;
        }
        int safeQuota = SessionTaskQueue.clampQuota(quota,
                SessionTaskQueue.MIN_TASK_QUOTA, SessionTaskQueue.MAX_TASK_QUOTA);
        String serializedQueue = SessionTaskQueue.serialize(queue);
        SharedPreferences.Editor editor = preferences.edit()
                .putString(SessionKeys.SELECTED_PACKAGES, serializedQueue)
                .putString(SessionKeys.SESSION_QUEUE, serializedQueue)
                .putString(SessionKeys.TARGET_PACKAGE, queue.get(0))
                .putInt(SessionKeys.TASK_VIDEO_COUNT, safeQuota)
                .putInt(SessionKeys.SESSION_TASK_QUOTA, safeQuota)
                .putInt(SessionKeys.SESSION_GESTURE_ATTEMPTS, 0)
                .putInt(SessionKeys.ACTIVE_TASK_INDEX, 0)
                .putInt(SessionKeys.ACTIVE_TASK_VIDEO_COUNT, 0)
                .putInt(SessionKeys.COMPLETED_TASK_COUNT, 0)
                .putInt(SessionKeys.SKIPPED_TASK_COUNT, 0)
                .putString(SessionKeys.SESSION_PENDING_REVISITS, "")
                .putString(SessionKeys.SESSION_REVISIT_USED, "")
                .putString(SessionKeys.SESSION_SETTLED_INDICES, "")
                .putString(SessionKeys.SESSION_SUMMARY, summary == null ? "" : summary)
                .putLong(SessionKeys.SESSION_STARTED_AT, startedAt)
                .putBoolean(SessionKeys.SESSION_TIME_LIMITED,
                        preferences.getBoolean(SessionKeys.LIMIT_SESSION_TIME, false))
                .putBoolean(SessionKeys.SESSION_RUNNING, true);
        if (plan == null) {
            editor.remove(SessionKeys.SESSION_RESEARCH_PLAN);
        } else {
            editor.putString(SessionKeys.SESSION_RESEARCH_PLAN, plan.encode());
        }
        InteractionSession.clearEphemeral(editor);
        EngagementSession.clearSessionCounts(editor);
        EngagementPlan.startSession(editor, startedAt,
                EngagementPlan.totalVideos(plan, queue, safeQuota), new Random());
        ContentTargeting.snapshotSession(editor, targeting, safeQuota);
        editor.apply();
        TaskStatsStore.startBatch(preferences, startedAt, queue.size());
    }

    /**
     * Ends the current session once and records it in the lifetime statistics.
     *
     * @return {@code true} when a running session or an unfinished batch was actually closed.
     */
    static boolean stop(SharedPreferences preferences, String summary, boolean normallyCompleted,
                        long now) {
        if (preferences == null) {
            return false;
        }
        boolean wasRunning = preferences.getBoolean(SessionKeys.SESSION_RUNNING, false);
        String safeSummary = summary == null ? "" : summary;
        // Statistics read the per-session counters, so they must be finished before clearing.
        boolean batchFinished = TaskStatsStore.finishActiveBatch(preferences, normallyCompleted,
                safeSummary, now);
        SharedPreferences.Editor editor = preferences.edit()
                .putBoolean(SessionKeys.SESSION_RUNNING, false)
                .remove(SessionKeys.SESSION_STARTED_AT)
                .remove(SessionKeys.SESSION_TIME_LIMITED)
                .remove(SessionKeys.SESSION_QUEUE)
                .remove(SessionKeys.SESSION_TASK_QUOTA)
                .remove(SessionKeys.SESSION_RESEARCH_PLAN)
                .remove(SessionKeys.SESSION_GESTURE_ATTEMPTS)
                .remove(SessionKeys.ACTIVE_TASK_INDEX)
                .remove(SessionKeys.ACTIVE_TASK_VIDEO_COUNT)
                .remove(SessionKeys.COMPLETED_TASK_COUNT)
                .remove(SessionKeys.SKIPPED_TASK_COUNT)
                .remove(SessionKeys.SESSION_PENDING_REVISITS)
                .remove(SessionKeys.SESSION_REVISIT_USED)
                .remove(SessionKeys.SESSION_SETTLED_INDICES);
        InteractionSession.clearEphemeral(editor);
        EngagementSession.clearSessionCounts(editor);
        EngagementPlan.clearSession(editor);
        ContentTargeting.clearSession(editor);
        if (!safeSummary.isEmpty()) {
            editor.putString(SessionKeys.SESSION_SUMMARY, safeSummary);
        }
        editor.apply();
        return wasRunning || batchFinished;
    }

    /** Charge every attempted gesture before dispatch, including failures, across the whole session. */
    static boolean reserveGestureAttempt(SharedPreferences preferences, long expectedStart) {
        if (!isRunning(preferences) || expectedStart <= 0L || startedAt(preferences) != expectedStart) {
            return false;
        }
        Object raw = preferences.getAll().get(SessionKeys.SESSION_GESTURE_ATTEMPTS);
        if (!(raw instanceof Integer)) {
            return false;
        }
        int attempts = (Integer) raw;
        return attempts >= 0 && attempts < SessionKeys.MAX_GESTURE_ATTEMPTS
                && preferences.edit().putInt(SessionKeys.SESSION_GESTURE_ATTEMPTS, attempts + 1).commit();
    }

    static boolean isRunning(SharedPreferences preferences) {
        return preferences != null && preferences.getBoolean(SessionKeys.SESSION_RUNNING, false);
    }

    static long startedAt(SharedPreferences preferences) {
        return preferences == null ? 0L : preferences.getLong(SessionKeys.SESSION_STARTED_AT, 0L);
    }

    /** A running session without a valid start time is treated as expired. */
    static boolean isExpired(SharedPreferences preferences, long now) {
        return remainingMs(startedAt(preferences), now, hasTimeLimit(preferences)) == 0L;
    }

    static boolean hasTimeLimit(SharedPreferences preferences) {
        // Snapshots saved before the setting existed always had the 30-minute limit.
        return preferences == null || preferences.getBoolean(SessionKeys.SESSION_TIME_LIMITED, true);
    }

    /** Returns zero for an expired or invalid session, or UNLIMITED_TIME when no timer applies. */
    static long remainingMs(long startedAt, long now, boolean timeLimited) {
        if (startedAt <= 0L || now < startedAt) {
            return 0L;
        }
        return timeLimited ? Math.max(0L, SessionKeys.OPTIONAL_SESSION_LIMIT_MS - (now - startedAt))
                : UNLIMITED_TIME;
    }

    /** Read-only view of the running session for UI summaries. */
    static Progress progress(SharedPreferences preferences) {
        if (preferences == null) {
            return Progress.EMPTY;
        }
        List<String> queue = SessionTaskQueue.parse(
                preferences.getString(SessionKeys.SESSION_QUEUE, ""));
        if (queue.isEmpty()) {
            return Progress.EMPTY;
        }
        int index = Math.max(0, Math.min(queue.size() - 1,
                preferences.getInt(SessionKeys.ACTIVE_TASK_INDEX, 0)));
        ResearchPlan frozen = frozenPlan(preferences, queue);
        if (preferences.contains(SessionKeys.SESSION_RESEARCH_PLAN) && frozen == null) {
            return Progress.EMPTY;
        }
        int quota = frozen == null ? Math.max(1, preferences.getInt(SessionKeys.SESSION_TASK_QUOTA,
                SessionKeys.DEFAULT_VIDEOS_PER_APP)) : frozen.quota(queue.get(index));
        int videos = Math.max(0, Math.min(quota,
                preferences.getInt(SessionKeys.ACTIVE_TASK_VIDEO_COUNT, 0)));
        return new Progress(queue, index, videos, quota, frozen);
    }

    /** A corrupt or mismatched snapshot must not silently fall back to a different task. */
    static ResearchPlan frozenPlan(SharedPreferences preferences, List<String> queue) {
        Object value = preferences.getAll().get(SessionKeys.SESSION_RESEARCH_PLAN);
        if (!(value instanceof String)) {
            return null;
        }
        ResearchPlan plan = ResearchPlan.decode((String) value);
        return !plan.order().isEmpty() && plan.order().equals(queue) && plan.withinBudget()
                ? plan : null;
    }

    static final class Progress {
        static final Progress EMPTY = new Progress(java.util.Collections.emptyList(), 0, 0, 0, null);

        final List<String> queue;
        final int activeIndex;
        final int activeVideos;
        final int quota;
        private final ResearchPlan frozen;

        Progress(List<String> queue, int activeIndex, int activeVideos, int quota, ResearchPlan frozen) {
            this.queue = queue;
            this.activeIndex = activeIndex;
            this.activeVideos = activeVideos;
            this.quota = quota;
            this.frozen = frozen;
        }

        int quotaFor(String packageName) {
            return queue.contains(packageName) ? (frozen == null ? quota : frozen.quota(packageName)) : 0;
        }

        int total() {
            return frozen == null ? queue.size() * quota : frozen.total();
        }

        boolean isEmpty() {
            return queue.isEmpty();
        }

        String activePackage() {
            return queue.isEmpty() ? "" : queue.get(activeIndex);
        }
    }
}

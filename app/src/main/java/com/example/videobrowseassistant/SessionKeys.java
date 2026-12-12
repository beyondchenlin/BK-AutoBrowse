package com.example.videobrowseassistant;

/**
 * Single source for the SharedPreferences file name and the session/configuration keys that are
 * shared by the activity, the accessibility service, the notification receiver and the stores.
 *
 * <p>Feature-specific keys (content targeting, comment assist, model gateway, lifetime stats)
 * stay next to their feature classes; this class only owns the keys that cross components.</p>
 */
final class SessionKeys {
    static final String ACCESSIBILITY_CONSENT = "browse_accessibility_consent";
    static final String PREFS = "session_preferences";

    // User configuration for the next session.
    static final String SELECTED_PACKAGES = "selected_packages";
    static final String TASK_VIDEO_COUNT = "task_video_count";
    static final String AUTO_START = "auto_start";
    static final String KEEP_SCREEN_ON = "keep_screen_on";
    static final String LIMIT_SESSION_TIME = "limit_session_time";
    /** Legacy single-target selection (0.2.x); read once for migration and kept in sync. */
    static final String TARGET_PACKAGE = "target_package";

    // Frozen snapshot and progress of the running session.
    static final String SESSION_RUNNING = "session_running";
    static final String SESSION_STARTED_AT = "session_started_at";
    static final String SESSION_TIME_LIMITED = "session_time_limited";
    static final String SESSION_QUEUE = "session_queue";
    static final String SESSION_TASK_QUOTA = "session_task_quota";
    static final String SESSION_RESEARCH_PLAN = "session_research_plan_v1";
    static final String SESSION_GESTURE_ATTEMPTS = "session_gesture_attempts";
    static final String ACTIVE_TASK_INDEX = "active_task_index";
    static final String ACTIVE_TASK_VIDEO_COUNT = "active_task_video_count";
    static final String COMPLETED_TASK_COUNT = "completed_task_count";
    static final String SKIPPED_TASK_COUNT = "skipped_task_count";
    static final String SESSION_SUMMARY = "session_summary";
    /** Queued platforms waiting for one revisit after an anomaly: "index:videos,index:videos". */
    static final String SESSION_PENDING_REVISITS = "session_pending_revisits";
    /** Queue indices that already consumed their single revisit chance. */
    static final String SESSION_REVISIT_USED = "session_revisit_used";
    /** Queue indices that completed or were finally skipped. */
    static final String SESSION_SETTLED_INDICES = "session_settled_indices";

    static final int DEFAULT_VIDEOS_PER_APP = 5;
    static final int MAX_GESTURE_ATTEMPTS = 100;
    static final long OPTIONAL_SESSION_LIMIT_MS = 30L * 60L * 1000L;
    /** Target in foreground with no completed swipe for this long counts as stuck. */
    static final long NO_PROGRESS_TIMEOUT_MS = 90L * 1000L;
    /** Consecutive gesture cancel/dispatch failures before treating the platform as stuck. */
    static final int MAX_CONSECUTIVE_GESTURE_FAILURES = 3;

    private SessionKeys() {
    }
}

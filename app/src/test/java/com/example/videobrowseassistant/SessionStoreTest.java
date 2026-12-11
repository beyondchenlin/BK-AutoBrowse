package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

public class SessionStoreTest {
    private static final String DOUYIN = "com.ss.android.ugc.aweme";
    private static final String BILI = "tv.danmaku.bili";

    @Test
    public void startPersistsFrozenSnapshotAndOpensStatsBatch() {
        InMemoryPreferences preferences = new InMemoryPreferences();
        preferences.edit().putBoolean(InteractionSession.KEY_COMMENT_PAUSED, true).apply();

        SessionStore.start(preferences, Arrays.asList(DOUYIN, BILI), 150, 1_000L,
                ContentTargeting.Config.disabled(), "正在启动");

        assertTrue(SessionStore.isRunning(preferences));
        assertEquals(1_000L, SessionStore.startedAt(preferences));
        assertEquals(DOUYIN + "," + BILI, preferences.getString(SessionKeys.SESSION_QUEUE, ""));
        assertEquals(SessionTaskQueue.MAX_TASK_QUOTA, preferences.getInt(SessionKeys.SESSION_TASK_QUOTA, 0));
        assertEquals(DOUYIN, preferences.getString(SessionKeys.TARGET_PACKAGE, ""));
        assertFalse("previous pause state must not leak into a new session",
                InteractionSession.isPaused(preferences));
        assertTrue(preferences.contains("stats_active_started_at"));
    }

    @Test
    public void attemptedGestureBudgetIsPersistentAndBoundToTheActiveSession() {
        InMemoryPreferences preferences = new InMemoryPreferences();
        assertFalse(SessionStore.reserveGestureAttempt(preferences, 1_000L));
        SessionStore.start(preferences, Arrays.asList(DOUYIN, BILI), 2, 1_000L,
                ContentTargeting.Config.disabled(), "");
        assertFalse(SessionStore.reserveGestureAttempt(preferences, 2_000L));
        for (int i = 0; i < SessionKeys.MAX_GESTURE_ATTEMPTS; i++) {
            assertTrue(SessionStore.reserveGestureAttempt(preferences, 1_000L));
        }
        assertFalse(SessionStore.reserveGestureAttempt(preferences, 1_000L));
        assertEquals(SessionKeys.MAX_GESTURE_ATTEMPTS,
                preferences.getInt(SessionKeys.SESSION_GESTURE_ATTEMPTS, -1));
        SessionStore.stop(preferences, "结束", false, 2_000L);
        assertFalse(preferences.contains(SessionKeys.SESSION_GESTURE_ATTEMPTS));
        SessionStore.start(preferences, Arrays.asList(DOUYIN), 2, 3_000L,
                ContentTargeting.Config.disabled(), "");
        assertFalse(SessionStore.reserveGestureAttempt(preferences, 1_000L));
        assertTrue(SessionStore.reserveGestureAttempt(preferences, 3_000L));
    }

    @Test
    public void corruptOrMissingAttemptCounterDoesNotAuthorizeGesture() {
        InMemoryPreferences preferences = new InMemoryPreferences();
        SessionStore.start(preferences, Arrays.asList(DOUYIN), 2, 1_000L,
                ContentTargeting.Config.disabled(), "");
        preferences.edit().putString(SessionKeys.SESSION_GESTURE_ATTEMPTS, "bad").apply();
        assertFalse(SessionStore.reserveGestureAttempt(preferences, 1_000L));
        preferences.edit().remove(SessionKeys.SESSION_GESTURE_ATTEMPTS).apply();
        assertFalse(SessionStore.reserveGestureAttempt(preferences, 1_000L));
        preferences.edit().putInt(SessionKeys.SESSION_GESTURE_ATTEMPTS, -1).apply();
        assertFalse(SessionStore.reserveGestureAttempt(preferences, 1_000L));
    }

    @Test
    public void stopClearsEverySessionKeyAndRecordsTheBatchOnce() {
        InMemoryPreferences preferences = new InMemoryPreferences();
        SessionStore.start(preferences, Arrays.asList(DOUYIN), 3, 1_000L,
                new ContentTargeting.Config(true, "学习", ""), "正在启动");
        preferences.edit().putInt(SessionKeys.ACTIVE_TASK_INDEX, 0)
                .putInt(SessionKeys.ACTIVE_TASK_VIDEO_COUNT, 2)
                .putInt(SessionKeys.COMPLETED_TASK_COUNT, 1)
                .putString(InteractionSession.KEY_COMMENT_DRAFT, "草稿")
                .apply();

        assertTrue(SessionStore.stop(preferences, "已由用户停止", false, 2_000L));

        assertFalse(SessionStore.isRunning(preferences));
        for (String key : new String[]{SessionKeys.SESSION_STARTED_AT, SessionKeys.SESSION_QUEUE,
                SessionKeys.SESSION_TIME_LIMITED,
                SessionKeys.SESSION_TASK_QUOTA, SessionKeys.ACTIVE_TASK_INDEX,
                SessionKeys.ACTIVE_TASK_VIDEO_COUNT, SessionKeys.COMPLETED_TASK_COUNT,
                SessionKeys.SKIPPED_TASK_COUNT, SessionKeys.SESSION_PENDING_REVISITS,
                SessionKeys.SESSION_REVISIT_USED, SessionKeys.SESSION_SETTLED_INDICES,
                InteractionSession.KEY_COMMENT_DRAFT, ContentTargeting.KEY_SESSION_ENABLED}) {
            assertFalse(key + " should be cleared", preferences.contains(key));
        }
        assertEquals("已由用户停止", preferences.getString(SessionKeys.SESSION_SUMMARY, ""));
        assertEquals(1, TaskStatsStore.snapshot(preferences).totalBatches);

        assertFalse("a second stop is a no-op", SessionStore.stop(preferences, "重复", false, 3_000L));
        assertEquals(1, TaskStatsStore.snapshot(preferences).totalBatches);
    }

    @Test
    public void absenceOfAValidStartStillExpiresAndLegacyBatchesRemainTimed() {
        InMemoryPreferences preferences = new InMemoryPreferences();
        assertTrue(SessionStore.isExpired(preferences, 10_000L));
        preferences.edit().putLong(SessionKeys.SESSION_STARTED_AT, 1_000L).apply();
        assertTrue(SessionStore.hasTimeLimit(preferences));
        long deadline = 1_000L + SessionKeys.OPTIONAL_SESSION_LIMIT_MS;
        assertFalse(SessionStore.isExpired(preferences, deadline - 1L));
        assertTrue(SessionStore.isExpired(preferences, deadline));
        assertEquals(0L, SessionStore.remainingMs(5_000L, 1_000L, false));
    }

    @Test
    public void newBatchesDefaultToUnlimitedAndFreezeTheSettingAtStart() {
        InMemoryPreferences preferences = new InMemoryPreferences();
        long start = 1_000L;
        long deadline = start + SessionKeys.OPTIONAL_SESSION_LIMIT_MS;
        SessionStore.start(preferences, Arrays.asList(DOUYIN), 2, start,
                ContentTargeting.Config.disabled(), "");
        preferences.edit().putBoolean(SessionKeys.LIMIT_SESSION_TIME, true).apply();
        assertFalse(SessionStore.hasTimeLimit(preferences));
        assertFalse(SessionStore.isExpired(preferences, deadline + 1L));
        assertEquals(SessionStore.UNLIMITED_TIME, SessionRunner.restore(preferences).remainingMs(deadline));

        SessionStore.stop(preferences, "结束", false, deadline);
        SessionStore.start(preferences, Arrays.asList(DOUYIN), 2, deadline,
                ContentTargeting.Config.disabled(), "");
        preferences.edit().putBoolean(SessionKeys.LIMIT_SESSION_TIME, false).apply();
        assertTrue(SessionStore.hasTimeLimit(preferences));
        assertEquals(SessionKeys.OPTIONAL_SESSION_LIMIT_MS,
                SessionRunner.restore(preferences).remainingMs(deadline));
        assertTrue(SessionStore.isExpired(preferences, deadline + SessionKeys.OPTIONAL_SESSION_LIMIT_MS));
    }

    @Test
    public void progressIsClampedForTheUi() {
        InMemoryPreferences preferences = new InMemoryPreferences();
        assertTrue(SessionStore.progress(preferences).isEmpty());
        SessionStore.start(preferences, Arrays.asList(DOUYIN, BILI), 4, 1_000L,
                ContentTargeting.Config.disabled(), "");
        preferences.edit().putInt(SessionKeys.ACTIVE_TASK_INDEX, 9)
                .putInt(SessionKeys.ACTIVE_TASK_VIDEO_COUNT, 99).apply();

        SessionStore.Progress progress = SessionStore.progress(preferences);
        assertEquals(1, progress.activeIndex);
        assertEquals(BILI, progress.activePackage());
        assertEquals(4, progress.activeVideos);
        assertEquals(4, progress.quota);
    }
}

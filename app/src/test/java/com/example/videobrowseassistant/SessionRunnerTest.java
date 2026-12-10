package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class SessionRunnerTest {
    private static final List<String> QUEUE = Arrays.asList("com.ss.android.ugc.aweme", "tv.danmaku.bili");

    private static SessionRunner plain(int quota) {
        return new SessionRunner(QUEUE, 1_000L, quota, 0, 0, 0, 0,
                ContentTargeting.Config.disabled(), 0);
    }

    private static SessionRunner targeted(int quota, int maxScans) {
        return new SessionRunner(QUEUE, 1_000L, quota, 0, 0, 0, 0,
                new ContentTargeting.Config(true, "学习计划", "广告"), maxScans);
    }

    @Test
    public void plainBrowsingCompletesEachPlatformAndFinishesNormally() {
        SessionRunner runner = plain(2);
        assertFalse(runner.needsContentDecision());
        assertEquals(SessionRunner.SwipeOutcome.CONTINUE, runner.onSwipeCompleted(false, false));
        assertEquals(SessionRunner.SwipeOutcome.PLATFORM_COMPLETED, runner.onSwipeCompleted(false, false));
        assertTrue(runner.advance(false));
        assertEquals("tv.danmaku.bili", runner.targetPackage());
        assertEquals(0, runner.activeVideos());
        runner.onSwipeCompleted(false, false);
        assertEquals(SessionRunner.SwipeOutcome.PLATFORM_COMPLETED, runner.onSwipeCompleted(false, false));
        assertFalse(runner.advance(false));
        assertTrue(runner.finishedNormally());
        assertEquals(2, runner.completedPlatforms());
    }

    @Test
    public void skippedPlatformMeansTheBatchIsNotNormallyCompleted() {
        SessionRunner runner = plain(2);
        assertTrue(runner.advance(true));
        assertFalse(runner.advance(false));
        assertFalse(runner.finishedNormally());
        assertEquals(1, runner.skippedPlatforms());
        assertEquals(1, runner.completedPlatforms());
    }

    @Test
    public void targetingCountsOnlyMatchesAndNeedsADecisionPerVideo() {
        SessionRunner runner = targeted(2, 10);
        assertTrue(runner.needsContentDecision());

        assertEquals(SessionRunner.ContentOutcome.SWIPE,
                runner.onContentAnalyzed("这条视频聊城市散步和天气记录"));
        assertFalse(runner.pendingSwipeCountsAsMatch());
        assertFalse(runner.needsContentDecision());
        assertEquals(SessionRunner.SwipeOutcome.CONTINUE, runner.onSwipeCompleted(false, false));
        assertEquals("a miss does not count toward the quota", 0, runner.activeVideos());
        assertTrue("after a swipe the next video needs a new decision", runner.needsContentDecision());

        runner.onContentAnalyzed("今天分享学习计划如何拆成小目标");
        assertTrue(runner.pendingSwipeCountsAsMatch());
        runner.onSwipeCompleted(true, false);
        assertEquals(1, runner.activeVideos());
        assertEquals(2, runner.scans());
    }

    @Test
    public void pauseBeforeAConfirmedTransitionDoesNotConsumeTheContentMatch() {
        SessionRunner runner = targeted(3, 10);
        String page = "今天分享学习计划如何拆成小目标";
        runner.onContentAnalyzed(page);
        assertTrue(runner.pendingSwipeCountsAsMatch());
        runner.resetVideoDecision();
        runner.onContentAnalyzed(page);
        assertTrue(runner.pendingSwipeCountsAsMatch());
        assertEquals(SessionRunner.SwipeOutcome.CONTINUE, runner.onSwipeCompleted(true, false));
        assertEquals(1, runner.activeVideos());
        runner.onContentAnalyzed(page);
        assertFalse(runner.pendingSwipeCountsAsMatch());
    }

    @Test
    public void duplicatePagesNeverCountAsMatches() {
        SessionRunner runner = targeted(3, 10);
        String page = "今天分享学习计划如何拆成小目标";
        runner.onContentAnalyzed(page);
        assertTrue(runner.pendingSwipeCountsAsMatch());
        runner.onSwipeCompleted(true, false);
        runner.onContentAnalyzed(page);
        assertFalse(runner.pendingSwipeCountsAsMatch());
        assertEquals(ContentTargeting.Decision.Kind.NO_MATCH, runner.lastDecision().kind);
    }

    @Test
    public void scanBudgetSkipsThePlatformOnAMissAndAfterAFinalMatch() {
        SessionRunner missing = targeted(2, 2);
        missing.onContentAnalyzed("城市散步记录和天气分享第一条");
        missing.onSwipeCompleted(false, false);
        assertEquals(SessionRunner.ContentOutcome.SKIP_SCAN_LIMIT,
                missing.onContentAnalyzed("城市散步记录和天气分享第二条"));

        SessionRunner matching = targeted(2, 1);
        assertEquals(SessionRunner.ContentOutcome.SWIPE,
                matching.onContentAnalyzed("今天分享学习计划如何拆成小目标"));
        assertTrue(matching.scanLimitReachedAfterSwipe());
        assertEquals(SessionRunner.SwipeOutcome.PLATFORM_SCAN_LIMIT,
                matching.onSwipeCompleted(true, true));
    }

    @Test
    public void consecutiveMissesSkipThePlatform() {
        SessionRunner runner = targeted(2, 100);
        SessionRunner.ContentOutcome outcome = null;
        for (int index = 0; index < ContentTargeting.MAX_CONSECUTIVE_MISSES; index++) {
            outcome = runner.onContentAnalyzed("无关的城市散步记录和天气分享第" + index + "条");
            if (outcome == SessionRunner.ContentOutcome.SWIPE) {
                runner.onSwipeCompleted(false, false);
            }
        }
        assertEquals(SessionRunner.ContentOutcome.SKIP_MISS_LIMIT, outcome);
    }

    @Test
    public void advancingResetsPerPlatformTargetingCounters() {
        SessionRunner runner = targeted(2, 10);
        runner.onContentAnalyzed("城市散步记录和天气分享");
        assertEquals(1, runner.scans());
        assertTrue(runner.advance(true));
        assertEquals(0, runner.scans());
        assertTrue(runner.needsContentDecision());
    }

    @Test
    public void persistAndRestoreRoundTrip() {
        InMemoryPreferences preferences = new InMemoryPreferences();
        SessionStore.start(preferences, QUEUE, 3, 5_000L,
                new ContentTargeting.Config(true, "学习计划", ""), "");
        SessionRunner runner = SessionRunner.restore(preferences);
        assertNotNull(runner);
        assertTrue(runner.targetingEnabled());
        runner.onContentAnalyzed("今天分享学习计划如何拆成小目标");
        runner.onSwipeCompleted(true, false);
        runner.advance(false);
        SharedPreferencesEditorApplier.persist(runner, preferences);

        SessionRunner restored = SessionRunner.restore(preferences);
        assertNotNull(restored);
        assertEquals(1, restored.activeIndex());
        assertEquals("tv.danmaku.bili", restored.targetPackage());
        assertEquals(1, restored.completedPlatforms());
        assertEquals(5_000L, restored.startedAt());
        assertEquals("tv.danmaku.bili", preferences.getString(SessionKeys.TARGET_PACKAGE, ""));
    }

    @Test
    public void restoreRejectsInvalidSnapshots() {
        InMemoryPreferences preferences = new InMemoryPreferences();
        assertNull(SessionRunner.restore(preferences));
        preferences.edit().putLong(SessionKeys.SESSION_STARTED_AT, 1L)
                .putString(SessionKeys.SESSION_QUEUE, "a.b")
                .putInt(SessionKeys.ACTIVE_TASK_INDEX, 3).apply();
        assertNull(SessionRunner.restore(preferences));
    }

    @Test
    public void independentPlanFreezesDifferentQuotasAcrossTransitionsAndRestore() {
        InMemoryPreferences preferences = new InMemoryPreferences();
        String first = QUEUE.get(0);
        String second = QUEUE.get(1);
        ResearchPlan plan = ResearchPlan.empty().withSelected(first, true)
                .withSelected(second, true).withQuota(first, 2).withQuota(second, 5);
        SessionStore.start(preferences, plan, 5_000L,
                new ContentTargeting.Config(true, "学习计划", ""), "");
        assertTrue(SessionStore.isRunning(preferences));
        SessionRunner runner = SessionRunner.restore(preferences);
        assertNotNull(runner);
        assertEquals(2, runner.quota());
        assertEquals(ContentTargeting.maxScansForQuota(2), runner.maxScans());
        assertEquals(7, SessionStore.progress(preferences).total());
        assertEquals(5, SessionStore.progress(preferences).quotaFor(second));

        // Editing a later plan cannot mutate the active session.
        assertTrue(plan.withQuota(second, 20).save(preferences, "新计划"));
        assertEquals(SessionRunner.SwipeOutcome.CONTINUE, runner.onSwipeCompleted(true, false));
        assertEquals(SessionRunner.SwipeOutcome.PLATFORM_COMPLETED, runner.onSwipeCompleted(true, false));
        assertTrue(runner.advance(false));
        assertEquals(5, runner.quota());
        assertEquals(ContentTargeting.maxScansForQuota(5), runner.maxScans());
        SharedPreferencesEditorApplier.persist(runner, preferences);

        SessionRunner restored = SessionRunner.restore(preferences);
        assertNotNull(restored);
        assertEquals(second, restored.targetPackage());
        assertEquals(5, restored.quota());
        assertEquals(7, SessionStore.progress(preferences).total());
        assertEquals(2, SessionStore.progress(preferences).quotaFor(first));
        assertEquals(5, SessionStore.progress(preferences).quota);
        for (int i = 0; i < 4; i++) {
            assertEquals(SessionRunner.SwipeOutcome.CONTINUE, restored.onSwipeCompleted(true, false));
        }
        assertEquals(SessionRunner.SwipeOutcome.PLATFORM_COMPLETED, restored.onSwipeCompleted(true, false));
        assertFalse(restored.advance(false));
        assertTrue(SessionStore.stop(preferences, "结束", true, 6_000L));
        assertFalse(preferences.contains(SessionKeys.SESSION_RESEARCH_PLAN));
    }

    @Test
    public void invalidOrMismatchedFrozenPlanDoesNotRestoreLegacyQuota() {
        InMemoryPreferences preferences = new InMemoryPreferences();
        ResearchPlan plan = ResearchPlan.empty().withSelected(QUEUE.get(0), true)
                .withSelected(QUEUE.get(1), true);
        SessionStore.start(preferences, plan, 5_000L, ContentTargeting.Config.disabled(), "");
        assertNotNull(SessionRunner.restore(preferences));

        preferences.edit().putString(SessionKeys.SESSION_RESEARCH_PLAN, "invalid").apply();
        assertNull(SessionRunner.restore(preferences));
        assertTrue(SessionStore.progress(preferences).isEmpty());

        preferences.edit().putString(SessionKeys.SESSION_RESEARCH_PLAN,
                plan.withSelected(QUEUE.get(1), false).encode()).apply();
        assertNull(SessionRunner.restore(preferences));
        assertTrue(SessionStore.progress(preferences).isEmpty());
    }

    @Test
    public void invalidNewPlanDoesNotStartSession() {
        InMemoryPreferences preferences = new InMemoryPreferences();
        ResearchPlan plan = ResearchPlan.empty().withSelected(QUEUE.get(0), true)
                .withSelected(QUEUE.get(1), true).withQuota(QUEUE.get(0), 100)
                .withQuota(QUEUE.get(1), 100);
        SessionStore.start(preferences, plan, 5_000L, ContentTargeting.Config.disabled(), "");
        assertFalse(SessionStore.isRunning(preferences));
        assertNull(SessionRunner.restore(preferences));
    }


    @Test
    public void exceptionOnADefersThenRevisitsAfterBCompletesWithProgressKept() {
        List<String> queue = Arrays.asList("com.ss.android.ugc.aweme", "tv.danmaku.bili");
        SessionRunner runner = new SessionRunner(queue, 1_000L, 3, 0, 0, 0, 0,
                ContentTargeting.Config.disabled(), 0);
        assertEquals(SessionRunner.SwipeOutcome.CONTINUE, runner.onSwipeCompleted(false, false));
        assertEquals(1, runner.activeVideos());
        assertTrue(runner.onException("前台无进展"));
        assertEquals(SessionRunner.ExceptionDisposition.DEFERRED_SWITCH, runner.lastExceptionDisposition());
        assertEquals("tv.danmaku.bili", runner.targetPackage());
        assertEquals(0, runner.activeVideos());
        assertEquals(Collections.singletonList(0), runner.pendingRevisitIndices());
        assertEquals(0, runner.skippedPlatforms());

        runner.onSwipeCompleted(false, false);
        runner.onSwipeCompleted(false, false);
        assertEquals(SessionRunner.SwipeOutcome.PLATFORM_COMPLETED, runner.onSwipeCompleted(false, false));
        assertTrue(runner.advance(false));
        assertEquals("com.ss.android.ugc.aweme", runner.targetPackage());
        assertEquals(1, runner.activeVideos());
        assertTrue(runner.hasUsedRevisit(0));
        assertEquals(0, runner.pendingRevisitCount());
        assertEquals(SessionRunner.SwipeOutcome.CONTINUE, runner.onSwipeCompleted(false, false));
        assertEquals(SessionRunner.SwipeOutcome.PLATFORM_COMPLETED, runner.onSwipeCompleted(false, false));
        assertFalse(runner.advance(false));
        assertTrue(runner.finishedNormally());
        assertEquals(2, runner.completedPlatforms());
        assertEquals(0, runner.skippedPlatforms());
    }

    @Test
    public void revisitFailureFinallySkipsAndContinuesToC() {
        List<String> queue = Arrays.asList(
                "com.ss.android.ugc.aweme", "tv.danmaku.bili", "com.smile.gifmaker");
        SessionRunner runner = new SessionRunner(queue, 1_000L, 2, 0, 0, 0, 0,
                ContentTargeting.Config.disabled(), 0);
        assertTrue(runner.onException("无法打开"));
        assertEquals("tv.danmaku.bili", runner.targetPackage());
        // B completes → revisit A
        runner.onSwipeCompleted(false, false);
        assertEquals(SessionRunner.SwipeOutcome.PLATFORM_COMPLETED, runner.onSwipeCompleted(false, false));
        assertTrue(runner.advance(false));
        assertEquals("com.ss.android.ugc.aweme", runner.targetPackage());
        assertTrue(runner.hasUsedRevisit(0));
        assertTrue(runner.onException("回头后仍无进展"));
        assertEquals(SessionRunner.ExceptionDisposition.FINAL_SKIP_SWITCH,
                runner.lastExceptionDisposition());
        assertEquals("com.smile.gifmaker", runner.targetPackage());
        assertEquals(1, runner.skippedPlatforms());
        assertTrue(runner.isSettled(0));
        runner.onSwipeCompleted(false, false);
        assertEquals(SessionRunner.SwipeOutcome.PLATFORM_COMPLETED, runner.onSwipeCompleted(false, false));
        assertFalse(runner.advance(false));
        assertFalse(runner.finishedNormally());
        assertEquals(2, runner.completedPlatforms());
        assertEquals(1, runner.skippedPlatforms());
    }

    @Test
    public void revisitLaunchRequestsClearTaskWhileFreshSwitchDoesNot() {
        List<String> queue = Arrays.asList("com.ss.android.ugc.aweme", "tv.danmaku.bili");
        SessionRunner runner = new SessionRunner(queue, 1_000L, 3, 0, 0, 0, 0,
                ContentTargeting.Config.disabled(), 0);
        assertFalse(runner.clearTaskOnNextLaunch());
        runner.onSwipeCompleted(false, false);
        assertTrue(runner.onException("卡住"));
        // Switched to B freshly — must not clear B's task stack.
        assertEquals("tv.danmaku.bili", runner.targetPackage());
        assertFalse(runner.clearTaskOnNextLaunch());
        assertFalse(runner.consumeClearTaskOnNextLaunch());

        runner.onSwipeCompleted(false, false);
        runner.onSwipeCompleted(false, false);
        assertEquals(SessionRunner.SwipeOutcome.PLATFORM_COMPLETED, runner.onSwipeCompleted(false, false));
        assertTrue(runner.advance(false));
        // Revisit A — clear task once, keep saved progress.
        assertEquals("com.ss.android.ugc.aweme", runner.targetPackage());
        assertEquals(1, runner.activeVideos());
        assertTrue(runner.clearTaskOnNextLaunch());
        assertTrue(runner.consumeClearTaskOnNextLaunch());
        assertFalse(runner.clearTaskOnNextLaunch());
    }

    @Test
    public void deferredReopenSelfRequestsClearTaskAndKeepsActiveVideos() {
        List<String> queue = Collections.singletonList("com.ss.android.ugc.aweme");
        SessionRunner runner = new SessionRunner(queue, 1_000L, 5, 0, 0, 0, 0,
                ContentTargeting.Config.disabled(), 0);
        runner.onSwipeCompleted(false, false);
        runner.onSwipeCompleted(false, false);
        assertEquals(2, runner.activeVideos());
        assertTrue(runner.onException("唯一平台卡死"));
        assertEquals(SessionRunner.ExceptionDisposition.DEFERRED_REOPEN_SELF,
                runner.lastExceptionDisposition());
        assertEquals(2, runner.activeVideos());
        assertTrue(runner.clearTaskOnNextLaunch());
        assertTrue(runner.consumeClearTaskOnNextLaunch());
        assertFalse(runner.clearTaskOnNextLaunch());
    }

    @Test
    public void singlePlatformExceptionReopensOnceThenFinishesOnSecondFailure() {
        List<String> queue = Collections.singletonList("com.ss.android.ugc.aweme");
        SessionRunner runner = new SessionRunner(queue, 1_000L, 3, 0, 0, 0, 0,
                ContentTargeting.Config.disabled(), 0);
        runner.onSwipeCompleted(false, false);
        assertEquals(1, runner.activeVideos());
        assertTrue(runner.onException("卡死"));
        assertEquals(SessionRunner.ExceptionDisposition.DEFERRED_REOPEN_SELF,
                runner.lastExceptionDisposition());
        assertEquals("com.ss.android.ugc.aweme", runner.targetPackage());
        assertEquals(1, runner.activeVideos());
        assertTrue(runner.hasUsedRevisit(0));
        assertFalse(runner.onException("再次卡死"));
        assertEquals(SessionRunner.ExceptionDisposition.FINAL_SKIP_FINISH,
                runner.lastExceptionDisposition());
        assertEquals(1, runner.skippedPlatforms());
        assertEquals(0, runner.completedPlatforms());
        assertFalse(runner.finishedNormally());
    }

    @Test
    public void contentScanLimitSkipDoesNotEnterPendingRevisit() {
        SessionRunner runner = targeted(2, 1);
        assertEquals(SessionRunner.ContentOutcome.SWIPE,
                runner.onContentAnalyzed("今天分享学习计划如何拆成小目标"));
        assertEquals(SessionRunner.SwipeOutcome.PLATFORM_SCAN_LIMIT,
                runner.onSwipeCompleted(true, true));
        assertTrue(runner.advance(true));
        assertEquals(0, runner.pendingRevisitCount());
        assertEquals("tv.danmaku.bili", runner.targetPackage());
        assertEquals(1, runner.skippedPlatforms());
        assertTrue(runner.isSettled(0));
        assertFalse(runner.hasUsedRevisit(0));
    }

    @Test
    public void pendingRevisitStatePersistsAndRestores() {
        InMemoryPreferences preferences = new InMemoryPreferences();
        List<String> queue = Arrays.asList("com.ss.android.ugc.aweme", "tv.danmaku.bili",
                "com.smile.gifmaker");
        SessionStore.start(preferences, queue, 4, 5_000L, ContentTargeting.Config.disabled(), "");
        SessionRunner runner = SessionRunner.restore(preferences);
        assertNotNull(runner);
        runner.onSwipeCompleted(false, false);
        runner.onSwipeCompleted(false, false);
        assertTrue(runner.onException("超时"));
        assertEquals("tv.danmaku.bili", runner.targetPackage());
        SharedPreferencesEditorApplier.persist(runner, preferences);

        SessionRunner restored = SessionRunner.restore(preferences);
        assertNotNull(restored);
        assertEquals("tv.danmaku.bili", restored.targetPackage());
        assertEquals(Collections.singletonList(0), restored.pendingRevisitIndices());
        assertEquals(0, restored.skippedPlatforms());
        // Finish B → should revisit A with saved progress 2
        restored.onSwipeCompleted(false, false);
        restored.onSwipeCompleted(false, false);
        restored.onSwipeCompleted(false, false);
        assertEquals(SessionRunner.SwipeOutcome.PLATFORM_COMPLETED,
                restored.onSwipeCompleted(false, false));
        assertTrue(restored.advance(false));
        assertEquals("com.ss.android.ugc.aweme", restored.targetPackage());
        assertEquals(2, restored.activeVideos());
        assertTrue(restored.hasUsedRevisit(0));
        SharedPreferencesEditorApplier.persist(restored, preferences);

        SessionRunner again = SessionRunner.restore(preferences);
        assertNotNull(again);
        assertEquals("com.ss.android.ugc.aweme", again.targetPackage());
        assertEquals(2, again.activeVideos());
        assertTrue(again.hasUsedRevisit(0));
        assertEquals(0, again.pendingRevisitCount());
    }

    @Test
    public void queueExhaustedStillRevisitsPendingEvenWithoutNormalCompletionBetween() {
        List<String> queue = Arrays.asList("com.ss.android.ugc.aweme", "tv.danmaku.bili");
        SessionRunner runner = new SessionRunner(queue, 1_000L, 2, 0, 0, 0, 0,
                ContentTargeting.Config.disabled(), 0);
        assertTrue(runner.onException("A异常"));
        assertEquals("tv.danmaku.bili", runner.targetPackage());
        assertTrue(runner.onException("B异常"));
        // Forward exhausted; earliest pending A is reopened.
        assertEquals(SessionRunner.ExceptionDisposition.DEFERRED_SWITCH,
                runner.lastExceptionDisposition());
        assertEquals("com.ss.android.ugc.aweme", runner.targetPackage());
        assertTrue(runner.hasUsedRevisit(0));
        assertEquals(Collections.singletonList(1), runner.pendingRevisitIndices());
    }

    /** Keeps the test focused on the runner: persist through one editor, like the service. */
    private static final class SharedPreferencesEditorApplier {
        static void persist(SessionRunner runner, InMemoryPreferences preferences) {
            android.content.SharedPreferences.Editor editor = preferences.edit();
            runner.persist(editor);
            editor.apply();
        }
    }
}

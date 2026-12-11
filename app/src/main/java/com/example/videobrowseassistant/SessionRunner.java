package com.example.videobrowseassistant;

import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

/**
 * Pure bookkeeping for one running multi-platform session: queue position, per-platform quota,
 * completed/skipped counts, content-targeting scan counters, and exception-revisit deferrals.
 *
 * <p>The accessibility service owns timers, gestures and app launches; it feeds events into this
 * class and acts on the returned outcome. Keeping the decisions here makes the state machine
 * testable without a device.</p>
 */
final class SessionRunner {
    /** What the service should do after a swipe gesture completed. */
    enum SwipeOutcome {
        /** Stay on the platform: schedule the next swipe, or the next content analysis. */
        CONTINUE,
        /** Quota reached: advance to the next platform as completed. */
        PLATFORM_COMPLETED,
        /** Content-targeting scan budget exhausted before the quota: advance as skipped. */
        PLATFORM_SCAN_LIMIT
    }

    /** What the service should do after the current page was classified. */
    enum ContentOutcome {
        /** Swipe after the usual random delay; {@link #pendingSwipeCountsAsMatch()} tells whether it counts. */
        SWIPE,
        /** The scan budget is exhausted for this platform. */
        SKIP_SCAN_LIMIT,
        /** Too many consecutive misses for this platform. */
        SKIP_MISS_LIMIT
    }

    /** How an anomaly on the active platform was handled. */
    enum ExceptionDisposition {
        /** Parked with progress; switched to another unfinished platform. */
        DEFERRED_SWITCH,
        /** Parked with progress; no other platform, so reopen this one once. */
        DEFERRED_REOPEN_SELF,
        /** Already used the one revisit; finally skipped and switched onward. */
        FINAL_SKIP_SWITCH,
        /** Already used the one revisit; finally skipped and the batch has nothing left. */
        FINAL_SKIP_FINISH
    }

    private static final class PendingRevisit {
        final int index;
        final int savedVideos;

        PendingRevisit(int index, int savedVideos) {
            this.index = index;
            this.savedVideos = Math.max(0, savedVideos);
        }
    }

    private final List<String> queue;
    private final long startedAt;
    private boolean timeLimited = true;
    private int quota;
    private ResearchPlan frozenPlan;
    private final boolean targetingEnabled;
    private final ContentTargeting.Config targetingConfig;
    private int maxScans;
    private final Set<String> seenFingerprints = new LinkedHashSet<>();

    private int activeIndex;
    private int activeVideos;
    private int completedPlatforms;
    private int skippedPlatforms;
    private int scans;
    private int noMatches;
    private int excluded;
    private int unknown;
    private int consecutiveMisses;
    private int totalScans;

    private boolean decisionHandled;
    private boolean pendingSwipeCountsAsMatch;
    private boolean scanLimitReachedAfterSwipe;
    private ContentTargeting.Decision lastDecision;
    private String pendingFingerprint = "";

    private final LinkedList<PendingRevisit> pendingRevisits = new LinkedList<>();
    private final LinkedHashSet<Integer> revisitUsed = new LinkedHashSet<>();
    private final LinkedHashSet<Integer> settledIndices = new LinkedHashSet<>();
    private String lastTransitionDiagnostic = "";
    private ExceptionDisposition lastExceptionDisposition;
    /**
     * When true, the next {@code launchTargetPackage} should add {@code FLAG_ACTIVITY_CLEAR_TASK}.
     * Set only by {@link #switchToRevisit}; cleared after consume or a fresh switch.
     */
    private boolean clearTaskOnNextLaunch;

    SessionRunner(List<String> queue, long startedAt, int quota, int activeIndex, int activeVideos,
                  int completedPlatforms, int skippedPlatforms, ContentTargeting.Config targeting,
                  int maxScans) {
        this.queue = Collections.unmodifiableList(new ArrayList<>(queue));
        this.startedAt = startedAt;
        this.quota = SessionTaskQueue.clampQuota(quota,
                SessionTaskQueue.MIN_TASK_QUOTA, SessionTaskQueue.MAX_TASK_QUOTA);
        this.activeIndex = activeIndex;
        this.activeVideos = Math.max(0, Math.min(this.quota, activeVideos));
        this.completedPlatforms = Math.max(0, completedPlatforms);
        this.skippedPlatforms = Math.max(0, skippedPlatforms);
        this.targetingConfig = targeting == null ? ContentTargeting.Config.disabled() : targeting;
        this.targetingEnabled = this.targetingConfig.isReady();
        this.maxScans = targetingEnabled ? Math.max(1, maxScans) : 0;
    }

    /** Rebuilds the runner from the persisted snapshot, or returns {@code null} when it is invalid. */
    static SessionRunner restore(SharedPreferences preferences) {
        if (preferences == null) {
            return null;
        }
        long startedAt = preferences.getLong(SessionKeys.SESSION_STARTED_AT, 0L);
        List<String> queue = SessionTaskQueue.parse(
                preferences.getString(SessionKeys.SESSION_QUEUE, ""));
        int index = preferences.getInt(SessionKeys.ACTIVE_TASK_INDEX, 0);
        if (startedAt <= 0L || queue.isEmpty() || index < 0 || index >= queue.size()) {
            return null;
        }
        ResearchPlan frozen = SessionStore.frozenPlan(preferences, queue);
        if (preferences.contains(SessionKeys.SESSION_RESEARCH_PLAN) && frozen == null) {
            return null;
        }
        int quota = frozen == null ? preferences.getInt(SessionKeys.SESSION_TASK_QUOTA,
                SessionKeys.DEFAULT_VIDEOS_PER_APP) : frozen.quota(queue.get(index));
        boolean targeting = ContentTargeting.isSessionEnabled(preferences);
        ContentTargeting.Config config = targeting
                ? ContentTargeting.sessionConfig(preferences) : ContentTargeting.Config.disabled();
        int maxScans = frozen == null ? preferences.getInt(ContentTargeting.KEY_SESSION_MAX_SCANS,
                ContentTargeting.maxScansForQuota(quota)) : ContentTargeting.maxScansForQuota(quota);
        SessionRunner runner = new SessionRunner(queue, startedAt, quota, index,
                preferences.getInt(SessionKeys.ACTIVE_TASK_VIDEO_COUNT, 0),
                preferences.getInt(SessionKeys.COMPLETED_TASK_COUNT, 0),
                preferences.getInt(SessionKeys.SKIPPED_TASK_COUNT, 0),
                config, maxScans);
        runner.frozenPlan = frozen;
        runner.timeLimited = SessionStore.hasTimeLimit(preferences);
        if (runner.targetingEnabled) {
            runner.scans = Math.max(0, preferences.getInt(ContentTargeting.KEY_ACTIVE_SCANS, 0));
            runner.noMatches = Math.max(0,
                    preferences.getInt(ContentTargeting.KEY_ACTIVE_NO_MATCHES, 0));
            runner.excluded = Math.max(0,
                    preferences.getInt(ContentTargeting.KEY_ACTIVE_EXCLUDED, 0));
            runner.unknown = Math.max(0,
                    preferences.getInt(ContentTargeting.KEY_ACTIVE_UNKNOWN, 0));
            runner.consecutiveMisses = Math.max(0,
                    preferences.getInt(ContentTargeting.KEY_ACTIVE_CONSECUTIVE_MISSES, 0));
            runner.totalScans = Math.max(0,
                    preferences.getInt(ContentTargeting.KEY_TOTAL_SCANS, 0));
        }
        if (!runner.restoreRevisitState(preferences)) {
            return null;
        }
        return runner;
    }

    private boolean restoreRevisitState(SharedPreferences preferences) {
        LinkedHashSet<Integer> settled = parseIndexSet(
                preferences.getString(SessionKeys.SESSION_SETTLED_INDICES, ""));
        LinkedHashSet<Integer> used = parseIndexSet(
                preferences.getString(SessionKeys.SESSION_REVISIT_USED, ""));
        LinkedList<PendingRevisit> pending = parsePending(
                preferences.getString(SessionKeys.SESSION_PENDING_REVISITS, ""));
        if (settled == null || used == null || pending == null) {
            return false;
        }
        // Legacy snapshots without settled keys: everything before the active index is settled.
        if (!preferences.contains(SessionKeys.SESSION_SETTLED_INDICES)
                && !preferences.contains(SessionKeys.SESSION_PENDING_REVISITS)
                && !preferences.contains(SessionKeys.SESSION_REVISIT_USED)) {
            for (int i = 0; i < activeIndex; i++) {
                settled.add(i);
            }
        }
        if (settled.contains(activeIndex)) {
            return false;
        }
        for (Integer settledIndex : settled) {
            if (settledIndex >= queue.size()) {
                return false;
            }
        }
        for (Integer usedIndex : used) {
            if (usedIndex >= queue.size()) {
                return false;
            }
        }
        for (PendingRevisit item : pending) {
            if (item.index >= queue.size() || settled.contains(item.index) || item.index == activeIndex) {
                return false;
            }
        }
        settledIndices.clear();
        settledIndices.addAll(settled);
        revisitUsed.clear();
        revisitUsed.addAll(used);
        pendingRevisits.clear();
        pendingRevisits.addAll(pending);
        return true;
    }

    // ---- Content targeting -------------------------------------------------------------------

    boolean targetingEnabled() {
        return targetingEnabled;
    }

    ContentTargeting.Config targetingConfig() {
        return targetingConfig;
    }

    /** True when the current video still has to be classified before it may be swiped. */
    boolean needsContentDecision() {
        return targetingEnabled && !decisionHandled;
    }

    /** Forgets the decision for the current video, e.g. after leaving the app or resuming. */
    void resetVideoDecision() {
        decisionHandled = false;
        pendingSwipeCountsAsMatch = false;
        scanLimitReachedAfterSwipe = false;
        pendingFingerprint = "";
    }

    boolean pendingSwipeCountsAsMatch() {
        return pendingSwipeCountsAsMatch;
    }

    boolean scanLimitReachedAfterSwipe() {
        return scanLimitReachedAfterSwipe;
    }

    ContentTargeting.Decision lastDecision() {
        return lastDecision;
    }

    /**
     * Classifies the current page text. A page whose fingerprint was already seen in this
     * session is never counted as a target hit.
     */
    ContentOutcome onContentAnalyzed(String visibleText) {
        ContentTargeting.Decision decision = ContentTargeting.decide(visibleText, targetingConfig);
        String fingerprint = ContentTargeting.fingerprint(visibleText);
        pendingFingerprint = fingerprint;
        if (!fingerprint.isEmpty() && seenFingerprints.contains(fingerprint)) {
            decision = ContentTargeting.Decision.noMatch("重复页面内容，不计入目标");
        }
        return onContentDecision(decision);
    }

    ContentOutcome onContentDecision(ContentTargeting.Decision decision) {
        lastDecision = decision;
        decisionHandled = true;
        scans++;
        totalScans++;
        if (decision.countsAsMatch()) {
            consecutiveMisses = 0;
        } else {
            consecutiveMisses++;
        }
        switch (decision.kind) {
            case EXCLUDED:
                excluded++;
                break;
            case UNKNOWN:
                unknown++;
                break;
            case NO_MATCH:
                noMatches++;
                break;
            case MATCH:
            default:
                break;
        }
        boolean scanLimitReached = scans >= maxScans;
        boolean missLimitReached = consecutiveMisses >= ContentTargeting.MAX_CONSECUTIVE_MISSES;
        if (decision.countsAsMiss() && scanLimitReached) {
            return ContentOutcome.SKIP_SCAN_LIMIT;
        }
        if (decision.countsAsMiss() && missLimitReached) {
            return ContentOutcome.SKIP_MISS_LIMIT;
        }
        pendingSwipeCountsAsMatch = decision.countsAsMatch();
        scanLimitReachedAfterSwipe = scanLimitReached;
        return ContentOutcome.SWIPE;
    }

    // ---- Swipes and platform transitions -----------------------------------------------------

    /**
     * Records a completed swipe. In plain browsing every swipe completes one video; with content
     * targeting only a swipe away from a matching page counts.
     *
     * @param countsAsMatch       value of {@link #pendingSwipeCountsAsMatch()} when dispatched
     * @param scanLimitAfterSwipe value of {@link #scanLimitReachedAfterSwipe()} when dispatched
     */
    SwipeOutcome onSwipeCompleted(boolean countsAsMatch, boolean scanLimitAfterSwipe) {
        if (!targetingEnabled || countsAsMatch) {
            activeVideos++;
        }
        if (targetingEnabled) {
            if (!pendingFingerprint.isEmpty()) {
                seenFingerprints.add(pendingFingerprint);
            }
            resetVideoDecision();
        }
        if (activeVideos >= quota) {
            return SwipeOutcome.PLATFORM_COMPLETED;
        }
        if (targetingEnabled && scanLimitAfterSwipe) {
            return SwipeOutcome.PLATFORM_SCAN_LIMIT;
        }
        return SwipeOutcome.CONTINUE;
    }

    /**
     * Finishes the active platform (completed or planned skip) and moves to the next one.
     * Planned skips (content scan/miss limits) never enter the revisit queue.
     *
     * @return {@code true} when another platform follows; {@code false} when the batch is over.
     */
    boolean advance(boolean skipped) {
        resetVideoDecision();
        int leaving = activeIndex;
        String leavingLabel = packageLabel(leaving);
        if (skipped) {
            skippedPlatforms++;
            lastTransitionDiagnostic = leavingLabel + " 按计划跳过（内容定向上限等），不进入待回头列表。";
        } else {
            completedPlatforms++;
            lastTransitionDiagnostic = leavingLabel + " 已完成配额 " + activeVideos + "/" + quota + "。";
        }
        settledIndices.add(leaving);
        removePendingForIndex(leaving);
        // After a normal finish or planned skip, revisit deferred platforms before later ones.
        return activateNext(leaving, true);
    }

    /**
     * Handles a platform anomaly: launch failure, switch timeout, or no-progress stuck state.
     * Parks the platform for one later revisit when it has not used that chance yet; otherwise
     * marks it finally skipped. Progress ({@code activeVideos}) is preserved across the deferral.
     *
     * @return {@code true} when another platform (or a reopen) should be launched.
     */
    boolean onException(String reason) {
        resetVideoDecision();
        int leaving = activeIndex;
        String leavingLabel = packageLabel(leaving);
        String safeReason = reason == null || reason.isEmpty() ? "未知异常" : reason;
        if (revisitUsed.contains(leaving)) {
            skippedPlatforms++;
            settledIndices.add(leaving);
            removePendingForIndex(leaving);
            boolean hasNext = activateNext(leaving, true);
            lastExceptionDisposition = hasNext
                    ? ExceptionDisposition.FINAL_SKIP_SWITCH
                    : ExceptionDisposition.FINAL_SKIP_FINISH;
            lastTransitionDiagnostic = leavingLabel + " 回头后再次异常（" + safeReason
                    + "），记为最终跳过"
                    + (hasNext ? "，继续 " + packageLabel(activeIndex) + "。" : "，本轮结束。");
            return hasNext;
        }
        pendingRevisits.addLast(new PendingRevisit(leaving, activeVideos));
        // Just deferred: try another unfinished platform first; only reopen self when none remain.
        boolean hasNext = activateNext(leaving, false);
        if (!hasNext) {
            // activateNext should always reopen a sole deferred platform; keep a safe fallback.
            lastExceptionDisposition = ExceptionDisposition.FINAL_SKIP_FINISH;
            lastTransitionDiagnostic = leavingLabel + " 异常（" + safeReason
                    + "）后无法继续，本轮结束。";
            return false;
        }
        if (activeIndex == leaving) {
            lastExceptionDisposition = ExceptionDisposition.DEFERRED_REOPEN_SELF;
            lastTransitionDiagnostic = leavingLabel + " 异常（" + safeReason + "），队列无其他平台，"
                    + "重新打开自身并从第 " + (activeVideos + 1) + " 条接着做（已完成 "
                    + activeVideos + "/" + quota + "）。";
        } else {
            lastExceptionDisposition = ExceptionDisposition.DEFERRED_SWITCH;
            lastTransitionDiagnostic = leavingLabel + " 异常（" + safeReason + "），已保存进度 "
                    + activeVideos + "/" + quota + " 并待回头；先切换到 "
                    + packageLabel(activeIndex) + "。";
        }
        return true;
    }

    /**
     * @param preferPending when true (after complete / planned skip / final skip), drain the
     *                      revisit queue before later original-queue platforms; when false (just
     *                      deferred by exception), keep going forward so the deferred app waits.
     */
    private boolean activateNext(int leavingIndex, boolean preferPending) {
        if (preferPending && !pendingRevisits.isEmpty()) {
            PendingRevisit revisit = pendingRevisits.removeFirst();
            switchToRevisit(revisit);
            return true;
        }
        int forward = findNextForward(leavingIndex);
        if (forward >= 0) {
            switchToFresh(forward);
            return true;
        }
        if (!pendingRevisits.isEmpty()) {
            PendingRevisit revisit = pendingRevisits.removeFirst();
            switchToRevisit(revisit);
            return true;
        }
        return false;
    }

    private int findNextForward(int afterIndex) {
        for (int i = afterIndex + 1; i < queue.size(); i++) {
            if (settledIndices.contains(i) || isPendingIndex(i)) {
                continue;
            }
            return i;
        }
        return -1;
    }

    private boolean isPendingIndex(int index) {
        for (PendingRevisit item : pendingRevisits) {
            if (item.index == index) {
                return true;
            }
        }
        return false;
    }

    private void removePendingForIndex(int index) {
        pendingRevisits.removeIf(item -> item.index == index);
    }

    private void switchToFresh(int index) {
        activeIndex = index;
        applyQuotaForActive();
        activeVideos = 0;
        clearTaskOnNextLaunch = false;
        resetPlatformCounters();
    }

    private void switchToRevisit(PendingRevisit revisit) {
        activeIndex = revisit.index;
        applyQuotaForActive();
        activeVideos = Math.max(0, Math.min(quota, revisit.savedVideos));
        revisitUsed.add(revisit.index);
        // Revisit / DEFERRED_REOPEN_SELF: clear the platform task stack on the next launch only.
        // Preserves activeVideos; does not force-stop the other app.
        clearTaskOnNextLaunch = true;
        resetPlatformCounters();
        lastTransitionDiagnostic = (lastTransitionDiagnostic.isEmpty() ? "" : lastTransitionDiagnostic + " ")
                + "回头打开 " + packageLabel(activeIndex) + "，从第 " + (activeVideos + 1)
                + " 条接着做（已完成 " + activeVideos + "/" + quota + "）。";
    }

    private void applyQuotaForActive() {
        if (frozenPlan != null) {
            quota = frozenPlan.quota(targetPackage());
            maxScans = targetingEnabled ? ContentTargeting.maxScansForQuota(quota) : 0;
        }
    }

    private void resetPlatformCounters() {
        scans = 0;
        noMatches = 0;
        excluded = 0;
        unknown = 0;
        consecutiveMisses = 0;
        seenFingerprints.clear();
        resetVideoDecision();
    }

    private String packageLabel(int index) {
        if (index < 0 || index >= queue.size()) {
            return "未知平台";
        }
        return Platform.labelFor(queue.get(index));
    }

    /** A batch counts as normally completed only when no platform was skipped. */
    boolean finishedNormally() {
        return skippedPlatforms == 0;
    }

    String lastTransitionDiagnostic() {
        return lastTransitionDiagnostic;
    }

    ExceptionDisposition lastExceptionDisposition() {
        return lastExceptionDisposition;
    }

    /**
     * Whether the next platform launch should clear that app's task stack (revisit / reopen-self).
     * Fresh first opens and advancing to a new platform leave this false.
     */
    boolean clearTaskOnNextLaunch() {
        return clearTaskOnNextLaunch;
    }

    /** Consumes the one-shot clear-task flag once the next launch reaches the target. */
    boolean consumeClearTaskOnNextLaunch() {
        boolean clear = clearTaskOnNextLaunch;
        clearTaskOnNextLaunch = false;
        return clear;
    }

    /** Writes the progress that the UI and a reconnecting service read back. */
    void persist(SharedPreferences.Editor editor) {
        editor.putInt(SessionKeys.ACTIVE_TASK_INDEX, activeIndex)
                .putInt(SessionKeys.SESSION_TASK_QUOTA, quota)
                .putInt(SessionKeys.ACTIVE_TASK_VIDEO_COUNT, activeVideos)
                .putInt(SessionKeys.COMPLETED_TASK_COUNT, completedPlatforms)
                .putInt(SessionKeys.SKIPPED_TASK_COUNT, skippedPlatforms)
                .putString(SessionKeys.TARGET_PACKAGE, targetPackage())
                .putString(SessionKeys.SESSION_PENDING_REVISITS, encodePending(pendingRevisits))
                .putString(SessionKeys.SESSION_REVISIT_USED, encodeIndexSet(revisitUsed))
                .putString(SessionKeys.SESSION_SETTLED_INDICES, encodeIndexSet(settledIndices));
        if (targetingEnabled) {
            editor.putInt(ContentTargeting.KEY_SESSION_MAX_SCANS, maxScans)
                    .putInt(ContentTargeting.KEY_ACTIVE_SCANS, scans)
                    .putInt(ContentTargeting.KEY_ACTIVE_NO_MATCHES, noMatches)
                    .putInt(ContentTargeting.KEY_ACTIVE_EXCLUDED, excluded)
                    .putInt(ContentTargeting.KEY_ACTIVE_UNKNOWN, unknown)
                    .putInt(ContentTargeting.KEY_ACTIVE_CONSECUTIVE_MISSES, consecutiveMisses)
                    .putInt(ContentTargeting.KEY_TOTAL_SCANS, totalScans);
            if (lastDecision != null && decisionHandled) {
                editor.putString(ContentTargeting.KEY_LAST_DECISION, lastDecision.kind.name())
                        .putString(ContentTargeting.KEY_LAST_REASON, lastDecision.reason);
            } else if (scans == 0) {
                editor.putString(ContentTargeting.KEY_LAST_DECISION, "")
                        .putString(ContentTargeting.KEY_LAST_REASON, "");
            }
        }
    }

    // ---- Encoding helpers --------------------------------------------------------------------

    static String encodePending(List<PendingRevisit> items) {
        if (items == null || items.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (PendingRevisit item : items) {
            if (builder.length() > 0) {
                builder.append(',');
            }
            builder.append(item.index).append(':').append(item.savedVideos);
        }
        return builder.toString();
    }

    static String encodeIndexSet(Set<Integer> indices) {
        if (indices == null || indices.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (Integer index : indices) {
            if (builder.length() > 0) {
                builder.append(',');
            }
            builder.append(index);
        }
        return builder.toString();
    }

    static LinkedList<PendingRevisit> parsePending(String raw) {
        LinkedList<PendingRevisit> items = new LinkedList<>();
        if (raw == null || raw.trim().isEmpty()) {
            return items;
        }
        String[] parts = raw.split(",");
        for (String part : parts) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int colon = trimmed.indexOf(':');
            if (colon <= 0 || colon == trimmed.length() - 1) {
                return null;
            }
            try {
                int index = Integer.parseInt(trimmed.substring(0, colon));
                int videos = Integer.parseInt(trimmed.substring(colon + 1));
                if (index < 0 || videos < 0) {
                    return null;
                }
                items.add(new PendingRevisit(index, videos));
            } catch (NumberFormatException invalid) {
                return null;
            }
        }
        return items;
    }

    static LinkedHashSet<Integer> parseIndexSet(String raw) {
        LinkedHashSet<Integer> indices = new LinkedHashSet<>();
        if (raw == null || raw.trim().isEmpty()) {
            return indices;
        }
        String[] parts = raw.split(",");
        for (String part : parts) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                int index = Integer.parseInt(trimmed);
                if (index < 0) {
                    return null;
                }
                indices.add(index);
            } catch (NumberFormatException invalid) {
                return null;
            }
        }
        return indices;
    }

    // ---- Read-only views ---------------------------------------------------------------------

    long startedAt() {
        return startedAt;
    }

    long remainingMs(long now) {
        return SessionStore.remainingMs(startedAt, now, timeLimited);
    }

    boolean hasTimeLimit() {
        return timeLimited;
    }

    List<String> queue() {
        return queue;
    }

    String targetPackage() {
        return queue.get(activeIndex);
    }

    int activeIndex() {
        return activeIndex;
    }

    int activeVideos() {
        return activeVideos;
    }

    int quota() {
        return quota;
    }

    int completedPlatforms() {
        return completedPlatforms;
    }

    int skippedPlatforms() {
        return skippedPlatforms;
    }

    int scans() {
        return scans;
    }

    int maxScans() {
        return maxScans;
    }

    int pendingRevisitCount() {
        return pendingRevisits.size();
    }

    boolean hasUsedRevisit(int index) {
        return revisitUsed.contains(index);
    }

    boolean isSettled(int index) {
        return settledIndices.contains(index);
    }

    List<Integer> pendingRevisitIndices() {
        List<Integer> indices = new ArrayList<>(pendingRevisits.size());
        for (PendingRevisit item : pendingRevisits) {
            indices.add(item.index);
        }
        return Collections.unmodifiableList(indices);
    }
}

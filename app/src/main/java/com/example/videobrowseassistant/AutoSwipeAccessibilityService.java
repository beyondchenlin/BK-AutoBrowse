package com.example.videobrowseassistant;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.KeyguardManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Base64;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Executes the user-started session: waits for the current target app to be in the foreground,
 * swipes after a random 10–30 s delay (ClipPilot-aligned) and switches to the next app when a
 * platform's quota is reached.
 *
 * <p>The auto-swipe loop follows {@link SwipeLoopPolicy}: target foreground is enough to schedule;
 * missing titles / UNKNOWN page classification do not stop the session; gesture cancel or dispatch
 * refusal reschedules instead of ending. Bookkeeping lives in {@link SessionRunner}; page reading
 * in {@link ContentScanner}; comment steps in {@link CommentWorkflow}; automated like / favorite /
 * comment-send in {@link EngagementActions}; the notification in {@link SessionNotifications}.
 * Commands arrive through {@link SessionCommands}.</p>
 */
public class AutoSwipeAccessibilityService extends AccessibilityService
        implements SessionCommands.Handler, CommentWorkflow.Listener {
    private static final long APP_SWITCH_TIMEOUT_MS = 15L * 1000L;
    private static final long TARGET_DEPARTURE_CHECK_MS = 750L;
    private static final int MAX_UNREADABLE_WINDOW_CHECKS = 8;
    private static final long CONTENT_ANALYSIS_DELAY_MS = 750L;
    private static final long NO_PROGRESS_TIMEOUT_MS = SessionKeys.NO_PROGRESS_TIMEOUT_MS;
    private static final int MAX_CONSECUTIVE_GESTURE_FAILURES =
            SessionKeys.MAX_CONSECUTIVE_GESTURE_FAILURES;
    private static final int IDLE_EVENT_TYPES = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
    private static final int RUNNING_EVENT_TYPES = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            | AccessibilityEvent.TYPE_WINDOWS_CHANGED
            | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random swipeRandom = new Random();
    private SharedPreferences preferences;
    private SessionNotifications notifications;
    private CommentWorkflow commentWorkflow;
    private SessionRunner runner;
    private PowerManager.WakeLock screenWakeLock;
    private String pendingLaunchPackage = "";
    private int appliedEventTypes = -1;
    private boolean targetInForeground;
    private String pendingTargetDeparture = "";
    private int unreadableWindowChecks;
    private boolean swipeScheduled;
    private boolean contentAnalysisScheduled;
    private boolean gestureInFlight;
    private long actionEpoch;
    private boolean firstSwipeDelayElapsed;
    private boolean firstGestureRecorded;
    private boolean gestureCancellationRecorded;
    private boolean gestureDispatchFailureRecorded;
    private int swipeCount;
    private boolean screenReceiverRegistered;
    private String analyzedContentId = "";
    private boolean pageRecoveryPending;
    private int commentPanelBackAttempts;
    private int commentPanelWaitChecks;
    private int pageWaitChecks;
    private long lastPageInspectionAt;
    private PageStateClassifier.Result lastPageInspection;
    private EngagementPlanner.Phase engagementPhase = EngagementPlanner.Phase.LIKE;
    private boolean engagementScheduled;
    /** True from the start of per-video engagement until it finishes and hands off to swipe. */
    private boolean engagementBusy;
    private int engagementReadRetries;
    /** Session-wide video ordinal for which engagement already finished; skip re-engage on retry. */
    private int lastEngagedOrdinal = -1;
    /** True after this video opened / filled / sent the comment composer. */
    private boolean commentSurfaceTouched;
    private boolean requiresVerifiedCommentComposer;
    private int commentFillAttempts;
    private int commentDismissAttempts;
    private int platformPopupDismissAttempts;
    private final ExecutorService visionWorker = Executors.newSingleThreadExecutor(
            runnable -> new Thread(runnable, "bk-vision-click"));
    private final LinkedHashSet<String> openedListCardKeys = new LinkedHashSet<>();
    private boolean watchingListDetail;
    private boolean listEntryInFlight;
    private boolean listGridSeen;
    private boolean listCommentsRequested;
    private boolean listReadingWaited;
    private int listEntryChecks;
    private int listLayoutMisses;
    private int listReturnChecks;
    private boolean skipListProbeForCurrentVideo;
    private boolean foregroundLaunchTried;
    /** One Xiaohongshu home-scheme try after the launcher-style retry still did not arrive. */
    private boolean xhsSchemeLaunchTried;
    /** Report a system launch confirmation at most once per launch wait. */
    private boolean associatedLaunchConsentReported;
    private int listScrollsWithoutCard;
    private int listReturnAttempts;
    /** True only after this service started a return from a list-opened detail. */
    private boolean listBackMayExit;
    /** True after that return left the app and a relaunch was already requested. */
    private boolean listExitRecoveryLaunched;
    private boolean cloneChoiceAppliedForLaunch;
    private boolean clonePreferLeftThisLaunch;
    private boolean visionAttemptedThisVisit;
    private boolean visionInFlight;
    /** Epoch of the vision attempt still allowed to tap or to take the exception path. */
    private long visionEpoch = -1L;
    private static final long ENGAGEMENT_STEP_DELAY_MS = 900L;
    private static final long COMMENT_FILL_RETRY_DELAY_MS = 700L;
    private static final long ENGAGEMENT_READ_RETRY_DELAY_MS = 350L;
    private static final int MAX_ENGAGEMENT_READ_RETRIES = 2;
    private static final long COMMENT_DISMISS_DELAY_MS = 650L;
    private static final long PLATFORM_POPUP_DISMISS_SETTLE_MS = 450L;
    private long lastProgressAtElapsedMs;
    private int consecutiveGestureFailures;
    private boolean noProgressWatchdogScheduled;

    private final BroadcastReceiver screenOffReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction()) && SessionStore.isRunning(preferences)) {
                stopSession(getString(R.string.summary_screen_locked), false, true);
            }
        }
    };

    private final Runnable swipeRunnable = () -> {
        swipeScheduled = false;
        if (canContinueSession()) {
            if (!firstSwipeDelayElapsed) {
                firstSwipeDelayElapsed = true;
                Diagnostics.info(this, Platform.labelFor(runner.targetPackage())
                        + (usesListReading() ? " 开始检查列表和内容详情。"
                        : " 首次上滑等待已到，开始检查窗口和页面。"));
            }
            beginEngagementOrSwipe();
        }
    };

    private final Runnable engagementRunnable = () -> {
        engagementScheduled = false;
        if (canContinueSession()) {
            runEngagementStep();
        }
    };

    private final Runnable contentAnalysisRunnable = () -> {
        contentAnalysisScheduled = false;
        analyzeCurrentContentIfAllowed();
    };

    private final Runnable confirmListEntryRunnable = this::confirmListEntry;
    private final Runnable verifyListReturnRunnable = this::verifyListReturn;
    private final Runnable targetEntryProbe = this::checkPendingTargetEntry;
    private final Runnable appSwitchTimeoutRunnable = this::onAppSwitchTimeout;
    private final Runnable targetDepartureCheck = this::confirmTargetDeparture;

    private final Runnable noProgressWatchdogRunnable = () -> {
        noProgressWatchdogScheduled = false;
        if (!canContinueSession()
                || InteractionSession.isPaused(preferences)
                || !targetInForeground || !pendingTargetDeparture.isEmpty()) {
            return;
        }
        long idleMs = android.os.SystemClock.elapsedRealtime() - lastProgressAtElapsedMs;
        if (idleMs < NO_PROGRESS_TIMEOUT_MS) {
            scheduleNoProgressWatchdog(NO_PROGRESS_TIMEOUT_MS - idleMs);
            return;
        }
        String reason = "目标平台已 " + (idleMs / 1000L) + " 秒未完成上滑（已刷 "
                + runner.activeVideos() + "/" + runner.quota()
                + (gestureInFlight ? "，仍在等待手势结果）" : "）");
        Diagnostics.info(this, Platform.labelFor(runner.targetPackage()) + "：" + reason + "，开始检查前台。");
        if (!isTargetApplicationWindowPresent()) {
            checkPossibleTargetDeparture("无进展检查时未找到目标窗口");
            return;
        }
        onPlatformStuck(reason);
    };

    /** Enforces the optional batch timer even if no accessibility events arrive. */
    private final Runnable expiryRunnable = () -> {
        if (runner != null && runner.hasTimeLimit() && SessionStore.isRunning(preferences)) {
            stopSession(getString(R.string.summary_expired), false, true);
        }
    };

    // ---- Lifecycle ---------------------------------------------------------------------------

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        ensureInitialized();
        notifications.createChannel();

        SessionStore.stop(preferences, "", false, System.currentTimeMillis());
        teardownLocalState();
        Diagnostics.info(this, "无障碍服务重新连接；旧会话已结束。");
        notifications.publish(preferences, getString(R.string.notification_connected_idle));
        if (registerScreenReceiver()) {
            SessionCommands.register(this);
        } else {
            Diagnostics.error(this, "无法监听锁屏事件；未连接执行通道。");
            disableSelf();
        }
    }

    private boolean registerScreenReceiver() {
        if (screenReceiverRegistered) {
            return true;
        }
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenOffReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(screenOffReceiver, filter);
            }
            screenReceiverRegistered = true;
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    private boolean screenReady() {
        PowerManager power = getSystemService(PowerManager.class);
        KeyguardManager keyguard = getSystemService(KeyguardManager.class);
        return screenReceiverRegistered && power != null && power.isInteractive()
                && keyguard != null && !keyguard.isKeyguardLocked();
    }

    @Override
    public void onInterrupt() {
        ensureInitialized();
        Diagnostics.error(this, "无障碍服务被系统中断。");
        stopSession(getString(R.string.summary_interrupted), false, true);
    }

    @Override
    public void onDestroy() {
        SessionCommands.unregister(this);
        cancelAppSwitchTimeout();
        if (screenReceiverRegistered) {
            unregisterReceiver(screenOffReceiver);
            screenReceiverRegistered = false;
        }
        handler.removeCallbacksAndMessages(null);
        visionWorker.shutdownNow();
        if (preferences != null) {
            SessionStore.stop(preferences, getString(R.string.summary_service_disconnected),
                    false, System.currentTimeMillis());
        }
        ModelGatewayClient.cancelActiveCalls();
        Diagnostics.info(this, "无障碍服务已断开。");
        releaseScreenWakeLock();
        super.onDestroy();
    }

    private void ensureInitialized() {
        if (preferences == null) {
            preferences = getSharedPreferences(SessionKeys.PREFS, MODE_PRIVATE);
            notifications = new SessionNotifications(this);
            commentWorkflow = new CommentWorkflow(this, preferences, this);
            Diagnostics.initialize(this);
        }
    }

    // ---- Commands ----------------------------------------------------------------------------

    @Override
    public void onSessionCommand(SessionCommands.Command command) {
        ensureInitialized();
        switch (command) {
            case SESSION_STARTED:
                startFromPreferences(false);
                break;
            case SESSION_STOPPED:
                teardownLocalState();
                String summary = preferences.getString(SessionKeys.SESSION_SUMMARY, "");
                notifications.publish(preferences, summary.isEmpty()
                        ? getString(R.string.summary_stopped) : summary);
                break;
            case PAUSE_BROWSING:
            case PAUSE_AND_CAPTURE:
                if (gestureInFlight) {
                    stopSession(getString(R.string.summary_transition_unconfirmed), false, true);
                    break;
                }
                if (runner != null) {
                    analyzedContentId = "";
                    cancelPendingSwipe();
                    cancelContentAnalysis();
                    cancelAppSwitchTimeout();
                    cancelNoProgressWatchdog();
                    if (command == SessionCommands.Command.PAUSE_AND_CAPTURE) {
                        commentWorkflow.processPending(runner.targetPackage());
                    }
                    notifications.publish(preferences, progressMessage(R.string.summary_browsing_paused));
                }
                break;
            case RESUME_BROWSING:
                actionEpoch++;
                analyzedContentId = "";
                lastPageInspection = null;
                lastPageInspectionAt = 0L;
                if (runner != null) {
                    cancelPendingSwipe();
                    runner.resetVideoDecision();
                    consecutiveGestureFailures = 0;
                    if (targetInForeground) {
                        markProgressAndArmWatchdog();
                        scheduleNext();
                    }
                    notifications.publish(preferences, progressMessage(R.string.phase_resumed));
                }
                break;
            case FILL_DRAFT:
                if (runner != null) {
                    commentWorkflow.processPending(runner.targetPackage());
                }
                break;
            case DRAFT_UPDATED:
                if (runner != null) {
                    notifications.publish(preferences, progressMessage(
                            InteractionSession.isPaused(preferences)
                                    ? R.string.phase_comment_paused : R.string.phase_running));
                }
                break;
            case KEEP_SCREEN_CHANGED:
                updateScreenWakeLock();
                break;
            default:
                break;
        }
    }

    @Override
    public void onCommentWorkflowUpdated(String phase) {
        if (runner != null) {
            notifications.publish(preferences, progressMessage(phase));
        }
    }

    /**
     * Builds the runner only after an explicit user-started session command.
     */
    private boolean startFromPreferences(boolean reconnect) {
        if (!preferences.getBoolean(SessionKeys.ACCESSIBILITY_CONSENT, false)) {
            stopSession(getString(R.string.browse_accessibility_consent_required), false, true);
            return false;
        }
        if (!screenReady()) {
            stopSession(getString(R.string.summary_screen_locked), false, true);
            return false;
        }
        SessionRunner restored = SessionRunner.restore(preferences);
        if (restored == null) {
            stopSession(getString(R.string.summary_invalid_queue), false, true);
            return false;
        }
        if (!PreviewPlatformPolicy.isInternalTestTaskExecutable(restored.queue())) {
            stopSession(getString(R.string.preview_automatic_pending), false, true);
            return false;
        }
        long remaining = restored.remainingMs(System.currentTimeMillis());
        if (remaining == 0L) {
            runner = restored;
            stopSession(getString(restored.hasTimeLimit()
                    ? R.string.summary_expired : R.string.summary_invalid_session_time), false, true);
            return false;
        }
        cancelAllTimers();
        actionEpoch++;
        analyzedContentId = "";
        pageRecoveryPending = false;
        commentPanelBackAttempts = 0;
        commentPanelWaitChecks = 0;
        pageWaitChecks = 0;
        lastPageInspection = null;
        lastPageInspectionAt = 0L;
        runner = restored;
        resetSurfaceAssist();
        swipeCount = 0;
        engagementPhase = EngagementPlanner.Phase.LIKE;
        engagementBusy = false;
        lastEngagedOrdinal = -1;
        commentSurfaceTouched = false;
        requiresVerifiedCommentComposer = false;
        commentFillAttempts = 0;
        commentDismissAttempts = 0;
        cancelPendingEngagement();
        targetInForeground = false;
        gestureInFlight = false;
        firstGestureRecorded = false;
        gestureCancellationRecorded = false;
        gestureDispatchFailureRecorded = false;
        consecutiveGestureFailures = 0;
        lastProgressAtElapsedMs = 0L;
        cancelNoProgressWatchdog();
        applyEventTypes(true);
        updateScreenWakeLock();
        if (remaining > 0L) {
            handler.postDelayed(expiryRunnable, remaining);
        }
        if (!InteractionSession.isPaused(preferences)) {
            cloneChoiceAppliedForLaunch = false;
            clonePreferLeftThisLaunch = swipeRandom.nextBoolean();
            scheduleTargetEntryTimeout(runner.targetPackage());
            scheduleTargetEntryProbes();
        }
        notifications.invalidate();
        notifications.publish(preferences, progressMessage(reconnect
                ? R.string.phase_waiting_return : R.string.phase_waiting_foreground));
        if (!reconnect) {
            Diagnostics.info(this, "多平台任务已下发到无障碍服务，等待 "
                    + Platform.labelFor(runner.targetPackage()) + " 进入前台。");
        }
        return true;
    }

    // ---- Accessibility events ----------------------------------------------------------------

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        ensureInitialized();
        if (!SessionStore.isRunning(preferences)) {
            if (runner != null) {
                // A stop command was missed; align local state with the persisted stop.
                teardownLocalState();
            }
            return;
        }
        if (runner == null || SessionStore.startedAt(preferences) != runner.startedAt()) {
            stopSession(getString(R.string.summary_service_disconnected), false, true);
            return;
        }
        if (!canContinueSession() || event == null) {
            return;
        }

        String currentPackage = event.getPackageName() == null ? "" : event.getPackageName().toString();
        String targetPackage = runner.targetPackage();
        if (!pendingLaunchPackage.isEmpty()) {
            if (targetPackage.equals(currentPackage) || isForegroundTransitionEvent(event.getEventType())) {
                checkPendingTargetEntry();
            }
            return;
        }
        if (!pendingTargetDeparture.isEmpty()) {
            return;
        }
        if (targetPackage.equals(currentPackage)) {
            if (!targetInForeground && !isTargetApplicationWindowPresent()) {
                return;
            }
            if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    || event.getEventType() == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
                lastPageInspection = null;
                lastPageInspectionAt = 0L;
            }
            onTargetEvent();
        } else if (isForegroundTransitionEvent(event.getEventType())) {
            // A window transition from another package normally means that the user left the
            // target app. Some Android versions report the transition package as the overlay/IME
            // even though the target window is still active, so consult the active root first.
            if (targetInForeground && isTargetWindowActive()) {
                return;
            }
            // Input method / overlay windows can take "active" status while the target app is
            // still visible underneath. Only treat this as leaving when no target app window
            // remains in the interactive window list (the user really left).
            if (isTargetApplicationWindowPresent()) {
                if (!targetInForeground) {
                    onTargetEvent();
                }
                return;
            }
            checkPossibleTargetDeparture("窗口切换事件来自 "
                    + (currentPackage.isEmpty() ? "未知应用" : currentPackage));
        }
        // Content-change events from other packages (IME, overlays, other accessibility windows)
        // do not prove that the target left the foreground and are ignored.
    }

    private void onTargetEvent() {
        // ClipPilot: target app in foreground is enough. Do not gate on page classification /
        // content identity — real feeds often lack comment/like/title chrome (UNKNOWN).
        boolean enteredTarget = !targetInForeground;
        targetInForeground = true;
        cancelAppSwitchTimeout();
        if (gestureInFlight) {
            // Foreground is recorded and the switch timeout cancelled above; do not schedule
            // another swipe while the current gesture is still running. Its callback continues.
            return;
        }
        String label = Platform.labelFor(runner.targetPackage());
        if (InteractionSession.isPaused(preferences)) {
            cancelPendingSwipe();
            cancelContentAnalysis();
            commentWorkflow.processPending(runner.targetPackage());
            if (enteredTarget) {
                Diagnostics.info(this, label + " 已回到前台，浏览保持暂停，等待用户完成评论操作。");
            }
            notifications.publish(preferences, progressMessage(R.string.summary_browsing_paused));
            return;
        }
        if (enteredTarget) {
            firstSwipeDelayElapsed = false;
            firstGestureRecorded = false;
            listExitRecoveryLaunched = false;
            engagementPhase = EngagementPlanner.Phase.LIKE;
            cancelPendingEngagement();
            markProgressAndArmWatchdog();
            notifications.publish(preferences, progressMessage(R.string.phase_in_foreground));
            if (runner.targetingEnabled()) {
                Diagnostics.info(this, label + " 已在前台，正在等待当前页面文字用于本地内容定向。"
                        + "命中后仍会随机等待 10–30 秒再上滑；上滑前可自动点赞、收藏或发评论。");
            }
        }
        // List inspection happens on the swipe timer. Content events only keep work scheduled.
        if (runner.targetingEnabled()) {
            scheduleContentAnalysis(CONTENT_ANALYSIS_DELAY_MS);
        } else if (enteredTarget && usesListReading() && !watchingListDetail && !listEntryInFlight) {
            waitForListStep(1_000L);
        } else {
            int delaySeconds = scheduleRandomSwipe();
            if (enteredTarget && delaySeconds > 0) {
                Diagnostics.info(this, label + " 已在前台，将随机等待 " + delaySeconds
                        + " 秒后完成当前视频并上滑。");
            }
        }
    }

    private void checkPossibleTargetDeparture(String reason) {
        if (targetInForeground && pendingTargetDeparture.isEmpty()) {
            pendingTargetDeparture = reason;
            handler.postDelayed(targetDepartureCheck, TARGET_DEPARTURE_CHECK_MS);
        }
    }

    private void cancelTargetDepartureCheck() {
        pendingTargetDeparture = "";
        unreadableWindowChecks = 0;
        handler.removeCallbacks(targetDepartureCheck);
    }

    private void confirmTargetDeparture() {
        String reason = pendingTargetDeparture;
        if (reason.isEmpty() || !targetInForeground || !canContinueSession()) {
            cancelTargetDepartureCheck();
            return;
        }
        String activePackage = activeWindowPackage();
        if (!runner.targetPackage().equals(activePackage) && !hasTargetWindowBehindActive()) {
            if (activePackage.isEmpty() && ++unreadableWindowChecks < MAX_UNREADABLE_WINDOW_CHECKS) {
                if (unreadableWindowChecks == 1) {
                    Diagnostics.info(this, Platform.labelFor(runner.targetPackage())
                            + " 前台窗口暂不可读取，保留进度并重试。");
                }
                handler.postDelayed(targetDepartureCheck, TARGET_DEPARTURE_CHECK_MS);
                return;
            }
            cancelTargetDepartureCheck();
            onTargetLeft(reason, activePackage);
            return;
        }
        cancelTargetDepartureCheck();
        Diagnostics.info(this, Platform.labelFor(runner.targetPackage())
                + " 窗口短暂不可见，已重新确认，保留已刷 "
                + runner.activeVideos() + "/" + runner.quota() + "。");
        if (InteractionSession.isPaused(preferences)) {
            return;
        }
        if (!noProgressWatchdogScheduled) {
            long idleMs = android.os.SystemClock.elapsedRealtime() - lastProgressAtElapsedMs;
            scheduleNoProgressWatchdog(NO_PROGRESS_TIMEOUT_MS - idleMs);
        }
        if (listBackMayExit) {
            handler.removeCallbacks(verifyListReturnRunnable);
            verifyListReturn();
        } else if (engagementBusy) {
            scheduleEngagementStep(0L);
        } else if (!swipeScheduled && !contentAnalysisScheduled) {
            scheduleNext();
        }
    }

    private void onTargetLeft(String reason, String activePackage) {
        if (listBackMayExit && !activePackage.isEmpty() && !InteractionSession.isPaused(preferences)) {
            listBackMayExit = false;
            recoverAccidentalListExit();
            return;
        }
        listBackMayExit = false;
        if (listExitRecoveryLaunched) {
            // This leave event is the same exit already being relaunched. Do not pause-and-wait
            // and do not cancel the entry timeout that the relaunch just armed.
            targetInForeground = false;
            return;
        }
        boolean leftTarget = targetInForeground;
        targetInForeground = false;
        pageRecoveryPending = false;
        pageWaitChecks = 0;
        commentPanelBackAttempts = 0;
        commentPanelWaitChecks = 0;
        lastPageInspection = null;
        lastPageInspectionAt = 0L;
        // ClipPilot: leaving the target pauses and waits; do not end the session mid-gesture.
        if (SwipeLoopPolicy.endSessionWhenLeavingDuringGesture() && gestureInFlight) {
            stopSession(getString(R.string.summary_transition_unconfirmed), false, true);
            return;
        }
        gestureInFlight = false;
        actionEpoch++;
        analyzedContentId = "";
        cancelPendingSwipe();
        cancelContentAnalysis();
        cancelNoProgressWatchdog();
        consecutiveGestureFailures = 0;
        runner.resetVideoDecision();
        if (leftTarget) {
            notifications.publish(preferences, progressMessage(R.string.phase_waiting_return));
            Diagnostics.info(this, Platform.labelFor(runner.targetPackage())
                    + (activePackage.isEmpty() ? " 前台窗口仍无法读取，已刷 " : " 确认离开前台，已刷 ")
                    + runner.activeVideos() + "/" + runner.quota()
                    + "，任务等待返回（" + reason
                    + (activePackage.isEmpty() ? "" : "；活动窗口 " + activePackage) + "）。");
        }
    }

    /**
     * Returns whether an event can establish that the foreground window changed.
     * TYPE_WINDOW_CONTENT_CHANGED is intentionally excluded because it is emitted continuously by
     * many apps and overlays.
     */
    static boolean isForegroundTransitionEvent(int eventType) {
        return (eventType & (AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                | AccessibilityEvent.TYPE_WINDOWS_CHANGED)) != 0;
    }

    private PageStateClassifier.Result inspectTargetPage() {
        if (runner == null) {
            return PageStateClassifier.classify(null);
        }
        long now = android.os.SystemClock.uptimeMillis();
        if (lastPageInspection != null && now - lastPageInspectionAt < 600L) {
            return lastPageInspection;
        }
        AccessibilityNodeInfo root = obtainTargetApplicationRoot();
        try {
            lastPageInspection = AccessibilityPageInspector.inspect(root, runner.targetPackage());
            lastPageInspectionAt = now;
            return lastPageInspection;
        } finally {
            ContentScanner.recycle(root);
        }
    }

    private boolean handlePageState(PageStateClassifier.Result page) {
        if (page == null) {
            stopSession(getString(R.string.summary_page_unknown), false, true);
            return false;
        }
        switch (page.state) {
            case VIDEO_FEED:
                pageWaitChecks = 0;
                commentPanelBackAttempts = 0;
                commentPanelWaitChecks = 0;
                return true;
            case COMMENT_PANEL:
                return recoverCommentPanel();
            case LOADING:
                waitForPageRecovery(R.string.summary_page_loading_timeout);
                return false;
            case NETWORK_ERROR:
                waitForPageRecovery(R.string.summary_page_network);
                return false;
            case LOGIN:
                stopSession(getString(R.string.summary_page_login), false, true);
                return false;
            case SECURITY_CHALLENGE:
                stopSession(getString(R.string.summary_page_security), false, true);
                return false;
            case PROFILE:
                stopSession(getString(R.string.summary_page_profile), false, true);
                return false;
            case DIALOG:
                stopSession(getString(R.string.summary_page_dialog), false, true);
                return false;
            case OUTSIDE_TARGET:
            case UNKNOWN:
            default:
                // ClipPilot swipe loop does not call handlePageState. If reached, UNKNOWN alone
                // must not stop browsing on real feeds that lack chrome text.
                if (!SwipeLoopPolicy.stopSessionForUnknownPage()
                        && page.state == PageStateClassifier.State.UNKNOWN) {
                    Diagnostics.info(this, "页面暂未识别为视频流，仍按目标应用前台继续浏览："
                            + page.diagnostic);
                    pageWaitChecks = 0;
                    return true;
                }
                Diagnostics.error(this, "页面识别失败：" + page.diagnostic);
                stopSession(getString(R.string.summary_page_unknown), false, true);
                return false;
        }
    }

    private boolean recoverCommentPanel() {
        if (commentPanelBackAttempts >= 2) {
            Diagnostics.error(this, "评论面板经过两次安全返回仍未关闭。");
            stopSession(getString(R.string.summary_comment_recovery_failed), false, true);
            return false;
        }
        commentPanelBackAttempts++;
        Diagnostics.info(this, "检测到评论面板，正在进行第 " + commentPanelBackAttempts
                + " 次安全返回。");
        pageRecoveryPending = true;
        cancelPendingSwipe();
        cancelContentAnalysis();
        if (!performGlobalAction(GLOBAL_ACTION_BACK)) {
            pageRecoveryPending = false;
            stopSession(getString(R.string.summary_comment_recovery_failed), false, true);
            return false;
        }
        handler.postDelayed(this::checkCommentPanelRecovery, 800L);
        return false;
    }

    private void checkCommentPanelRecovery() {
        pageRecoveryPending = false;
        if (runner == null || !SessionStore.isRunning(preferences)
                || !targetInForeground || InteractionSession.isPaused(preferences)) {
            return;
        }
        lastPageInspection = null;
        lastPageInspectionAt = 0L;
        PageStateClassifier.Result recovered = inspectTargetPage();
        if (recovered != null && recovered.state == PageStateClassifier.State.VIDEO_FEED) {
            Diagnostics.info(this, "评论面板已关闭，已重新确认视频页面。");
            pageWaitChecks = 0;
            commentPanelBackAttempts = 0;
            commentPanelWaitChecks = 0;
            onTargetEvent();
            return;
        }
        if (recovered != null && recovered.state == PageStateClassifier.State.COMMENT_PANEL
                && commentPanelBackAttempts < 2) {
            Diagnostics.info(this, "评论输入区仍处于前台，继续执行最后一次安全返回。");
            recoverCommentPanel();
            return;
        }
        if (recovered != null && recovered.state == PageStateClassifier.State.LOADING
                && ++commentPanelWaitChecks <= 3) {
            Diagnostics.info(this, "返回后页面正在切换，等待页面稳定后再次核验。");
            pageRecoveryPending = true;
            handler.postDelayed(this::checkCommentPanelRecovery, 500L);
            return;
        }
        String reason = recovered == null ? "页面检查结果为空"
                : recovered.state + "：" + recovered.diagnostic;
        Diagnostics.error(this, "评论面板恢复失败：" + reason);
        stopSession(getString(R.string.summary_comment_recovery_failed), false, true);
    }

    private void waitForPageRecovery(int terminalSummary) {
        if (++pageWaitChecks <= 5) {
            pageRecoveryPending = true;
            handler.postDelayed(() -> {
                pageRecoveryPending = false;
                if (runner != null && SessionStore.isRunning(preferences)
                        && targetInForeground && !InteractionSession.isPaused(preferences)) {
                    lastPageInspection = null;
                    lastPageInspectionAt = 0L;
                    onTargetEvent();
                }
            }, 1_000L);
        } else {
            stopSession(getString(terminalSummary), false, true);
        }
    }

    private boolean isTargetWindowActive() {
        return runner != null && runner.targetPackage().equals(activeWindowPackage());
    }

    private String activeWindowPackage() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        try {
            CharSequence name = root == null ? null : root.getPackageName();
            return name == null ? "" : name.toString();
        } finally {
            ContentScanner.recycle(root);
        }
    }

    /**
     * True when the target app is still on screen: either it owns the active root, or the
     * interactive window list still contains an application window of the target package even
     * though the input method or an overlay is currently active. False only when the target app
     * window is gone (the user really left, or another app is in front).
     */
    private boolean isTargetApplicationWindowPresent() {
        return runner != null && (isTargetWindowActive() || hasTargetWindowBehindActive());
    }

    private boolean hasTargetWindowBehindActive() {
        AccessibilityReadBudget budget = new AccessibilityReadBudget();
        List<AccessibilityWindowInfo> windows = interactiveWindows();
        List<TargetWindowPresence.WindowDescriptor> descriptors = describeWindows(windows, budget);
        return TargetWindowPresence.isTargetPresent(
                runner.targetPackage(), false, !descriptors.isEmpty(), descriptors);
    }

    private List<AccessibilityWindowInfo> interactiveWindows() {
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            return windows == null ? new ArrayList<>() : windows;
        } catch (RuntimeException unavailable) {
            return new ArrayList<>();
        }
    }

    private static List<TargetWindowPresence.WindowDescriptor> describeWindows(
            List<AccessibilityWindowInfo> windows, AccessibilityReadBudget budget) {
        List<TargetWindowPresence.WindowDescriptor> descriptors = new ArrayList<>();
        Rect bounds = new Rect();
        for (AccessibilityWindowInfo window : windows) {
            if (!budget.hasTime()) {
                break;
            }
            if (window == null) {
                descriptors.add(null);
                continue;
            }
            AccessibilityNodeInfo root = window.getRoot();
            String packageName = root == null || root.getPackageName() == null
                    ? "" : root.getPackageName().toString();
            ContentScanner.recycle(root);
            window.getBoundsInScreen(bounds);
            descriptors.add(new TargetWindowPresence.WindowDescriptor(
                    packageName, window.getType(), bounds.width(), bounds.height()));
        }
        return descriptors;
    }

    /**
     * Largest application window of the target package, even when a smaller dialog of the same
     * app is the active window. Swipe bounds must come from the feed underneath the popup.
     */
    private AccessibilityNodeInfo obtainLargestTargetApplicationRoot() {
        if (runner == null) {
            return null;
        }
        String targetPackage = runner.targetPackage();
        AccessibilityReadBudget budget = new AccessibilityReadBudget();
        List<AccessibilityWindowInfo> windows = interactiveWindows();
        int index = TargetWindowPresence.indexOfLargestTargetApplicationWindow(
                targetPackage, describeWindows(windows, budget));
        if (index >= 0 && budget.hasTime()) {
            AccessibilityWindowInfo window = windows.get(index);
            AccessibilityNodeInfo root = window == null ? null : window.getRoot();
            if (CommentWorkflow.isPackageRoot(root, targetPackage)) {
                return root;
            }
            ContentScanner.recycle(root);
        }
        return obtainActiveTargetApplicationRoot(targetPackage);
    }

    private AccessibilityNodeInfo obtainTargetApplicationRoot() {
        return obtainTargetApplicationRoot(new AccessibilityReadBudget());
    }

    private AccessibilityNodeInfo obtainTargetApplicationRoot(AccessibilityReadBudget budget) {
        if (runner == null || !budget.hasTime()) {
            return null;
        }
        String targetPackage = runner.targetPackage();
        AccessibilityNodeInfo active = obtainActiveTargetApplicationRoot(targetPackage);
        if (active != null) {
            return active;
        }
        if (!budget.hasTime()) {
            return null;
        }
        List<AccessibilityWindowInfo> windows = interactiveWindows();
        int index = TargetWindowPresence.indexOfLargestTargetApplicationWindow(
                targetPackage, describeWindows(windows, budget));
        if (index < 0 || !budget.hasTime()) {
            return null;
        }
        AccessibilityWindowInfo window = windows.get(index);
        AccessibilityNodeInfo root = window == null ? null : window.getRoot();
        if (!CommentWorkflow.isPackageRoot(root, targetPackage)) {
            ContentScanner.recycle(root);
            return null;
        }
        return root;
    }

    private AccessibilityNodeInfo obtainActiveTargetApplicationRoot(String targetPackage) {
        AccessibilityNodeInfo active = getRootInActiveWindow();
        if (CommentWorkflow.isPackageRoot(active, targetPackage)) {
            return active;
        }
        ContentScanner.recycle(active);
        return null;
    }

    /**
     * Content-change events are only needed while a session runs; when idle the service listens
     * to window-state changes alone, which keeps it from waking up for every UI update in every
     * app. Package filtering is not used because leaving the target is detected through events
     * from other packages (launcher, other apps).
     */
    private void applyEventTypes(boolean running) {
        int wanted = running ? RUNNING_EVENT_TYPES : IDLE_EVENT_TYPES;
        if (wanted == appliedEventTypes) {
            return;
        }
        // Start from the XML-declared info so canRetrieveWindowContent is not discarded.
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) {
            return;
        }
        info.eventTypes = wanted;
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC;
        info.notificationTimeout = 200;
        setServiceInfo(info);
        appliedEventTypes = wanted;
    }

    // ---- Scheduling --------------------------------------------------------------------------

    private boolean canContinueSession() {
        if (runner == null || !SessionStore.isRunning(preferences)) {
            return false;
        }
        if (runner.remainingMs(System.currentTimeMillis()) == 0L) {
            stopSession(getString(runner.hasTimeLimit()
                    ? R.string.summary_expired : R.string.summary_invalid_session_time), false, true);
            return false;
        }
        if (!screenReady()) {
            stopSession(getString(R.string.summary_screen_locked), false, true);
            return false;
        }
        return true;
    }

    private boolean canAct() {
        return runner != null
                && PreviewPlatformPolicy.isInternalTestExecutable(runner.targetPackage())
                && screenReady()
                && targetInForeground
                && pendingTargetDeparture.isEmpty()
                && !gestureInFlight
                && SessionStore.isRunning(preferences)
                && runner.remainingMs(System.currentTimeMillis()) != 0L
                && !InteractionSession.isPaused(preferences);
    }

    /** Selects a fresh, inclusive 10–30 second delay for each video transition. */
    private int scheduleRandomSwipe() {
        if (!canAct() || listEntryInFlight || listBackMayExit || !SwipeSchedulePolicy.allowsSchedulingSwipeWait(
                swipeScheduled, engagementBusy, engagementScheduled,
                runner.needsContentDecision())) {
            return 0;
        }
        int seconds = SwipeTiming.randomSeconds(swipeRandom);
        swipeScheduled = true;
        handler.postDelayed(swipeRunnable, seconds * 1000L);
        return seconds;
    }

    private void cancelPendingSwipe() {
        handler.removeCallbacks(swipeRunnable);
        swipeScheduled = false;
        // Abandoning the swipe wait also abandons mid-flight engagement so a later resume can
        // arm a new wait (see SwipeSchedulePolicy.allowsSchedulingSwipeWait).
        engagementBusy = false;
        cancelPendingEngagement();
    }

    private void cancelPendingEngagement() {
        handler.removeCallbacks(engagementRunnable);
        engagementScheduled = false;
        engagementReadRetries = 0;
    }

    private void scheduleEngagementStep(long delayMs) {
        if (!canAct() || engagementScheduled || gestureInFlight) {
            return;
        }
        engagementScheduled = true;
        handler.postDelayed(engagementRunnable, delayMs);
    }

    private void scheduleContentAnalysis(long delayMs) {
        if (!canAct() || !runner.needsContentDecision() || contentAnalysisScheduled) {
            return;
        }
        contentAnalysisScheduled = true;
        handler.postDelayed(contentAnalysisRunnable, delayMs);
    }

    private void cancelContentAnalysis() {
        handler.removeCallbacks(contentAnalysisRunnable);
        contentAnalysisScheduled = false;
    }

    private void scheduleNext() {
        if (runner == null || !SessionStore.isRunning(preferences)) {
            return;
        }
        if (runner.targetingEnabled()) {
            runner.resetVideoDecision();
            scheduleContentAnalysis(CONTENT_ANALYSIS_DELAY_MS);
        } else {
            scheduleRandomSwipe();
        }
    }

    private void cancelAppSwitchTimeout() {
        handler.removeCallbacks(appSwitchTimeoutRunnable);
        cancelTargetEntryProbes();
        PlatformSwitchActivity.cancel();
        pendingLaunchPackage = "";
        foregroundLaunchTried = false;
        xhsSchemeLaunchTried = false;
        associatedLaunchConsentReported = false;
    }

    private void scheduleTargetEntryTimeout(String packageName) {
        handler.removeCallbacks(appSwitchTimeoutRunnable);
        pendingLaunchPackage = packageName;
        handler.postDelayed(appSwitchTimeoutRunnable, APP_SWITCH_TIMEOUT_MS);
    }

    private boolean isWaitingForTarget(String packageName) {
        return runner != null && !packageName.isEmpty()
                && packageName.equals(pendingLaunchPackage) && packageName.equals(runner.targetPackage())
                && !targetInForeground && SessionStore.isRunning(preferences)
                && !InteractionSession.isPaused(preferences) && screenReady()
                && runner.remainingMs(System.currentTimeMillis()) != 0L;
    }

    private boolean checkPendingTargetEntry() {
        String packageName = pendingLaunchPackage;
        if (!isWaitingForTarget(packageName)) {
            return false;
        }
        if (maybeClickCloneChooser()) {
            scheduleTargetEntryProbes();
            return true;
        }
        if (!isTargetApplicationWindowPresent()) {
            reportAssociatedLaunchPrompt();
            return false;
        }
        if (!listExitRecoveryLaunched && runner.consumeClearTaskOnNextLaunch()) {
            persistRunner();
        }
        String installedVersion = Platform.installedVersion(this, packageName);
        Diagnostics.info(this, "已确认 " + Platform.labelFor(packageName) + " 的窗口，继续任务。"
                + " 本机版本 " + (installedVersion.isEmpty() ? "未知" : installedVersion)
                + " · Android API " + Build.VERSION.SDK_INT + "。");
        lastPageInspection = null;
        lastPageInspectionAt = 0L;
        onTargetEvent();
        return true;
    }

    private void onAppSwitchTimeout() {
        String packageName = pendingLaunchPackage;
        if (!canContinueSession() || !isWaitingForTarget(packageName) || checkPendingTargetEntry()) {
            return;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        CharSequence foregroundPackage = root == null ? null : root.getPackageName();
        ContentScanner.recycle(root);
        String label = Platform.labelFor(packageName);
        Diagnostics.info(this, "未确认进入 " + label + "，当前活动窗口："
                + (foregroundPackage == null ? "无法读取" : foregroundPackage) + "。");
        if (retryPlatformFromForeground(packageName, !listExitRecoveryLaunched)) {
            return;
        }
        PlatformSwitchActivity.cancel();
        if (!xhsSchemeLaunchTried && launchXhsHomeScheme(this, packageName)) {
            return;
        }
        handlePlatformException("切换等待超时：" + label);
    }

    private void cancelAllTimers() {
        cancelPendingSwipe();
        cancelContentAnalysis();
        cancelAppSwitchTimeout();
        cancelNoProgressWatchdog();
        cancelTargetDepartureCheck();
        handler.removeCallbacks(confirmListEntryRunnable);
        // Cancelling confirm without clearing the flag would permanently skip swipe scheduling.
        listEntryInFlight = false;
        handler.removeCallbacks(verifyListReturnRunnable);
        handler.removeCallbacks(expiryRunnable);
    }

    // ---- Content targeting -------------------------------------------------------------------

    private void analyzeCurrentContentIfAllowed() {
        if (!canAct() || !runner.needsContentDecision()) {
            return;
        }
        AccessibilityNodeInfo root = obtainTargetApplicationRoot();
        // ClipPilot scans text without requiring a content identity. Keep optional identity when
        // available for later transition checks; never stop the session just because titles are empty.
        String identity = "";
        ContentScanner.Result scan = ContentScanner.Result.EMPTY;
        if (root != null) {
            identity = PreviewPlatformPolicy.verifiedContentId(root, runner.targetPackage());
            scan = ContentScanner.collect(root, ContentScanner.Limits.DEFAULT);
        }
        analyzedContentId = identity;
        SessionRunner.ContentOutcome outcome = runner.onContentAnalyzed(scan.text);
        persistRunner();
        ContentTargeting.Decision decision = runner.lastDecision();
        Diagnostics.info(this, "内容定向判定：" + decision.diagnosticLabel()
                + "；已扫描 " + runner.scans() + "/" + runner.maxScans()
                + "；节点 " + scan.nodesScanned + " · 文本 " + scan.textsCollected + "。");
        String label = Platform.labelFor(runner.targetPackage());
        if (outcome == SessionRunner.ContentOutcome.SKIP_SCAN_LIMIT) {
            Diagnostics.info(this, label + " 内容定向达到扫描上限，已跳过当前平台。");
            advanceToNextTask(true);
            return;
        }
        if (outcome == SessionRunner.ContentOutcome.SKIP_MISS_LIMIT) {
            Diagnostics.info(this, label + " 内容定向连续未命中，已跳过当前平台。");
            advanceToNextTask(true);
            return;
        }
        notifications.publish(preferences, progressMessage(targetingPhase(decision)));
        scheduleRandomSwipe();
    }

    private int targetingPhase(ContentTargeting.Decision decision) {
        switch (decision.kind) {
            case MATCH:
                return R.string.phase_target_match;
            case EXCLUDED:
                return R.string.phase_target_excluded;
            case UNKNOWN:
                return R.string.phase_target_unknown;
            case NO_MATCH:
            default:
                return R.string.phase_target_no_match;
        }
    }

    // ---- Engagement (like / favorite / comment-send) -----------------------------------------

    private void beginEngagementOrSwipe() {
        if (!canAct()) {
            rearmSwipeIfTargetStillVisible();
            return;
        }
        if (watchingListDetail && usesListReading()) {
            continueListReading();
            return;
        }
        // Before arranging engagement / swipe: click a listed dismiss button if present.
        // Do not wire handlePageState DIALOG stop into this loop; on failure keep existing
        // 90s / 3-gesture anomaly paths.
        if (PlatformPopupPolicy.allowsDismissAttempt(platformPopupDismissAttempts)
                && tryDismissPlatformPopup()) {
            platformPopupDismissAttempts++;
            long popupEpoch = actionEpoch;
            handler.postDelayed(() -> {
                if (popupEpoch != actionEpoch || !canContinueSession()) {
                    return;
                }
                if (!canAct()) {
                    rearmSwipeIfTargetStillVisible();
                    return;
                }
                beginEngagementOrSwipeAfterPopupCheck();
            }, PLATFORM_POPUP_DISMISS_SETTLE_MS);
            return;
        }
        beginEngagementOrSwipeAfterPopupCheck();
    }


    /**
     * The swipe timer already fired. If the target app is still on screen but this step cannot
     * act (for example a popup made the active window tiny), arm the next wait instead of
     * dropping the loop. Do not do this while a gesture is in flight or the user paused.
     */
    private void rearmSwipeIfTargetStillVisible() {
        if (runner == null
                || !SessionStore.isRunning(preferences)
                || InteractionSession.isPaused(preferences)
                || !pendingTargetDeparture.isEmpty()
                || gestureInFlight
                || swipeScheduled) {
            return;
        }
        if (!targetInForeground && !isTargetApplicationWindowPresent()) {
            return;
        }
        if (!targetInForeground) {
            // The popup did not mean the user left. Restore foreground so the swipe can run,
            // but do not reset the no-progress clock; otherwise a stuck popup never times out.
            targetInForeground = true;
        }
        if (!noProgressWatchdogScheduled) {
            long idleMs = android.os.SystemClock.elapsedRealtime() - lastProgressAtElapsedMs;
            long remaining = NO_PROGRESS_TIMEOUT_MS - idleMs;
            scheduleNoProgressWatchdog(remaining > 0L ? remaining : 1L);
        }
        scheduleNext();
    }

    private void beginEngagementOrSwipeAfterPopupCheck() {
        if (!canAct()) {
            return;
        }
        // A card grid is not a vertical feed. Try to enter one video, but this swipe
        // timer has already fired: do not drop the counted feed swipe just because a
        // card click or list scroll started. A list scroll uses the gesture channel,
        // so if it is in flight, re-arm the feed swipe instead of dispatching now.
        if (listEntryInFlight) {
            return;
        }
        if (!watchingListDetail && !skipListProbeForCurrentVideo) {
            boolean listHandled = tryEnterListCard();
            if (listEntryInFlight || gestureInFlight || usesListReading() && listHandled) {
                return;
            }
        }
        cancelPendingEngagement();
        int ordinal = EngagementPlan.currentVideoOrdinal(preferences);
        if (!SwipeSchedulePolicy.shouldEngageOrdinal(ordinal, lastEngagedOrdinal)) {
            // Same video as a finished engagement (gesture cancel / refused swipe retry): swipe only.
            engagementBusy = false;
            dispatchSwipeIfAllowed();
            return;
        }
        engagementBusy = true;
        engagementPhase = EngagementPlanner.Phase.LIKE;
        commentSurfaceTouched = false;
        requiresVerifiedCommentComposer = false;
        commentFillAttempts = 0;
        commentDismissAttempts = 0;
        runEngagementStep();
    }

    /**
     * Runs before every list-card path (onTargetEvent, beginEngagementOrSwipeAfterPopupCheck,
     * list-scroll completion, confirm-entry, return-from-detail — all of which call
     * {@link #tryEnterListCard()} — plus confirm-entry and return-from-detail directly).
     *
     * @return true when the Xiaohongshu publish sheet is on screen. In that case only
     * {@code 取消} may be clicked (within the per-video dismiss budget); the caller must not
     * open a list card, scroll the list, press Back, or cancel the pending feed swipe.
     */
    private boolean dismissPublishSheetBeforeListPath() {
        if (runner == null || !Platform.REDNOTE.packageName.equals(runner.targetPackage())) {
            return false;
        }
        AccessibilityReadBudget budget = new AccessibilityReadBudget();
        AccessibilityNodeInfo root = obtainTargetApplicationRoot(budget);
        if (root == null) {
            return false;
        }
        try {
            boolean sheet = PlatformPopupActions.detectPublishSheet(root, runner.targetPackage(), budget);
            if (!budget.hasTime()) {
                return true;
            }
            if (PublishSheetListPathPolicy.beforeListCardPath(sheet)
                    != PublishSheetListPathPolicy.ListPathAction.DISMISS_PUBLISH_SHEET_ONLY) {
                return false;
            }
            if (PublishSheetListPathPolicy.mayClickCancel(
                    true, platformPopupDismissAttempts)) {
                PlatformPopupActions.Result result =
                        PlatformPopupActions.dismissIfPresent(root, runner.targetPackage(), budget);
                if (result.clicked) {
                    platformPopupDismissAttempts++;
                    Diagnostics.info(this, "小红书发布面板在，列表路径只点「" + result.label
                            + "」关闭，不点从相册选择/相机/写文字，随后继续原来的上滑。");
                }
            }
            return true;
        } finally {
            ContentScanner.recycle(root);
        }
    }

    /**
     * Clicks a common platform dismiss button when one is visible. Leaves our own comment /
     * folder dismiss (CommentPanelPolicy top tap) unchanged. Never uses GLOBAL_ACTION_BACK.
     */
    private boolean tryDismissPlatformPopup() {
        if (runner == null) {
            return false;
        }
        String targetPackage = runner.targetPackage();
        String ownPackage = getPackageName();
        android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
        int screenWidth = metrics.widthPixels;
        int screenHeight = metrics.heightPixels;
        AccessibilityReadBudget budget = new AccessibilityReadBudget();
        List<AccessibilityWindowInfo> windows = interactiveWindows();
        Rect windowBounds = new Rect();
        LinkedHashSet<Integer> scannedTargetWindows = new LinkedHashSet<>();
        for (AccessibilityWindowInfo window : windows) {
            if (!budget.hasTime()) {
                break;
            }
            if (window == null) {
                continue;
            }
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null) {
                continue;
            }
            String windowPackage = root.getPackageName() == null
                    ? "" : root.getPackageName().toString();
            window.getBoundsInScreen(windowBounds);
            try {
                if (!PlatformPopupPolicy.mayScanWindowForDismiss(
                        windowPackage, targetPackage, ownPackage,
                        windowBounds.width(), windowBounds.height(),
                        screenWidth, screenHeight)) {
                    continue;
                }
                String expected = windowPackage.isEmpty() ? targetPackage : windowPackage;
                if (targetPackage.equals(windowPackage)) {
                    scannedTargetWindows.add(root.getWindowId());
                }
                PlatformPopupActions.Result result =
                        PlatformPopupActions.dismissIfPresent(root, expected, budget);
                if (result.clicked) {
                    Diagnostics.info(this, "已点击平台弹窗关闭按钮「" + result.label + "」，随后继续上滑。");
                    return true;
                }
            } finally {
                ContentScanner.recycle(root);
            }
        }
        if (!budget.hasTime()) {
            Diagnostics.info(this, "弹窗检查超时，交回当前上滑流程。");
            return false;
        }
        AccessibilityNodeInfo root = obtainTargetApplicationRoot(budget);
        if (root == null) {
            return false;
        }
        try {
            if (scannedTargetWindows.contains(root.getWindowId())) {
                return false;
            }
            PlatformPopupActions.Result result =
                    PlatformPopupActions.dismissIfPresent(root, targetPackage, budget);
            if (result.clicked) {
                Diagnostics.info(this, "已点击平台弹窗关闭按钮「" + result.label + "」，随后继续上滑。");
            }
            return result.clicked;
        } finally {
            ContentScanner.recycle(root);
        }
    }

    private void runEngagementStep() {
        if (!canAct() || gestureInFlight) {
            return;
        }
        if (engagementPhase == EngagementPlanner.Phase.DONE) {
            finishEngagementAndSwipe();
            return;
        }
        // Read controls only for scheduled actions or to finish an interaction already in progress.
        EngagementPlan.Plan engagementPlan = EngagementPlan.loadOrCreate(preferences);
        int ordinal = EngagementPlan.currentVideoOrdinal(preferences);
        int likeCount = EngagementSession.likeCount(preferences);
        int favoriteCount = EngagementSession.favoriteCount(preferences);
        int commentCount = EngagementSession.commentCount(preferences);
        boolean likeDue = EngagementSession.isLikeEnabled(preferences) && likeCount < engagementPlan.likeTarget
                && EngagementPlan.likeScheduled(engagementPlan, ordinal);
        boolean favoriteDue = EngagementSession.isFavoriteEnabled(preferences)
                && favoriteCount < engagementPlan.favoriteTarget
                && EngagementPlan.favoriteScheduled(engagementPlan, ordinal);
        boolean commentDue = EngagementSession.isCommentEnabled(preferences)
                && commentCount < engagementPlan.commentTarget && commentCount < EngagementPlan.COMMENT_HARD_CAP
                && EngagementPlan.commentScheduled(engagementPlan, ordinal);
        if (engagementPhase == EngagementPlanner.Phase.LIKE && !likeDue && !favoriteDue && !commentDue) {
            finishEngagementAndSwipe();
            return;
        }
        AccessibilityReadBudget budget = new AccessibilityReadBudget();
        String targetPackage = runner.targetPackage();
        String version = Platform.DOUYIN.packageName.equals(targetPackage) && !commentSurfaceTouched
                ? Platform.installedVersion(this, targetPackage) : "";
        boolean versionedRail = Douyin410401Rail.appliesTo(targetPackage, version);
        AccessibilityNodeInfo root = versionedRail ? obtainActiveTargetApplicationRoot(targetPackage)
                : obtainTargetApplicationRoot(budget);
        if (root == null) {
            if (engagementPhase == EngagementPlanner.Phase.LIKE) {
                markCurrentEngagementFinished();
                Diagnostics.info(this, Platform.labelFor(runner.targetPackage())
                        + " 本条互动未能读取目标窗口，窗口恢复后继续上滑。");
            }
            checkPossibleTargetDeparture("互动检查时未找到目标窗口");
            return;
        }
        EngagementActions.Scan scan;
        try {
            scan = EngagementActions.scan(root, targetPackage, version, budget);
            if (scan.unreadableChildren > 0 && engagementReadRetries < MAX_ENGAGEMENT_READ_RETRIES
                    && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                clearCachedSubtree(root);
            }
        } finally {
            ContentScanner.recycle(root);
        }
        try {
            if (scan.partial || !budget.hasTime()) {
                handleIncompleteEngagementScan(targetPackage, scan, budget);
                return;
            }
            engagementReadRetries = 0;
            String draft = EngagementSession.resolveCommentDraft(preferences, System.currentTimeMillis(),
                    swipeCount);
            boolean composerConfirmed = !requiresVerifiedCommentComposer
                    || scan.commentComposerConfirmed && !scan.sensitiveUi;
            EngagementPlanner.Snapshot snapshot = new EngagementPlanner.Snapshot(
                    SessionStore.isRunning(preferences),
                    InteractionSession.isPaused(preferences),
                    runner.targetPackage(),
                    getPackageName(),
                    likeDue, favoriteDue, commentDue,
                    likeCount, favoriteCount, commentCount,
                    EngagementSession.MAX_ACTIONS_PER_SESSION,
                    scan.like,
                    scan.favorite,
                    scan.commentOpenNode != null,
                    composerConfirmed && scan.commentSendNode != null,
                    composerConfirmed && scan.editableNode != null,
                    scan.folderPickerVisible,
                    draft != null && !draft.isEmpty(),
                    engagementPhase,
                    commentSurfaceTouched,
                    commentFillAttempts,
                    commentDismissAttempts);
            processEngagementScan(snapshot, scan, draft);
        } finally {
            scan.recycleOwned();
        }
    }

    private void handleIncompleteEngagementScan(String target, EngagementActions.Scan scan,
                                                  AccessibilityReadBudget budget) {
        String message = Platform.labelFor(target) + (budget.hasTime() ? " 互动控件读取不完整" : " 互动控件检查超时")
                + "（" + scan.diagnosticCounts() + "）";
        if (engagementReadRetries < MAX_ENGAGEMENT_READ_RETRIES) {
            engagementReadRetries++;
            Diagnostics.info(this, message + "，停在当前视频重新读取 " + engagementReadRetries
                    + "/" + MAX_ENGAGEMENT_READ_RETRIES + "。");
            scheduleEngagementStep(ENGAGEMENT_READ_RETRY_DELAY_MS);
            return;
        }
        if (commentSurfaceTouched) {
            Diagnostics.error(this, message + "，评论面板仍无法核对，已停止任务。");
            stopSession(getString(R.string.summary_comment_recovery_failed), false, true);
            return;
        }
        Diagnostics.info(this, message + "，重读后仍无法确认，跳过本条互动并继续上滑。");
        finishEngagementAndSwipe();
    }

    private void processEngagementScan(
            EngagementPlanner.Snapshot snapshot, EngagementActions.Scan scan, String draft) {
        // Skips leave the UI unchanged. Reuse this scan until an action can change the window.
        while (canAct()) {
            EngagementPlanner.Step step = EngagementPlanner.decide(snapshot, engagementPhase);
            if (step == EngagementPlanner.Step.PROCEED_SWIPE || step == EngagementPlanner.Step.BLOCKED) {
                finishEngagementAndSwipe();
                return;
            }
            if (step == EngagementPlanner.Step.RETRY_COMMENT_FILL) {
                commentFillAttempts++;
                Diagnostics.info(this, "评论输入框等待中（候选 " + scan.editableMatches + " 个，"
                        + commentFillAttempts + "/" + CommentPanelPolicy.MAX_FILL_ATTEMPTS + "）。");
                scheduleEngagementStep(COMMENT_FILL_RETRY_DELAY_MS);
                return;
            }
            if (step == EngagementPlanner.Step.TAP_DISMISS_COMMENT) {
                dispatchCommentDismissTap();
                return;
            }
            boolean acted = performEngagementStep(step, scan, draft);
            if (acted) {
                engagementPhase = EngagementPlanner.advanceAfterAction(engagementPhase, step);
                scheduleEngagementStep(ENGAGEMENT_STEP_DELAY_MS);
                return;
            }
            engagementPhase = EngagementPlanner.advanceAfterUnperformedStep(step);
        }
    }

    private boolean performEngagementStep(EngagementPlanner.Step step, EngagementActions.Scan scan, String draft) {
        boolean acted;
        switch (step) {
            case CLICK_LIKE:
                if (scan.likeNode == null) {
                    logUnavailableControl("点赞", scan.likeMatches, scan);
                    return false;
                }
                acted = EngagementActions.click(scan.likeNode);
                if (acted) {
                    EngagementSession.incrementLike(preferences);
                    Diagnostics.info(this, "已提交点赞操作，结果待核验。");
                }
                break;
            case CLICK_FAVORITE:
                if (scan.favoriteNode == null) {
                    logUnavailableControl("收藏", scan.favoriteMatches, scan);
                    return false;
                }
                acted = EngagementActions.click(scan.favoriteNode);
                if (acted) {
                    EngagementSession.incrementFavorite(preferences);
                    Diagnostics.info(this, scan.kuaishouFavoriteFromRail
                            ? "已提交快手视频操作栏的收藏，结果待核验。" : "已提交收藏操作，结果待核验。");
                }
                break;
            case CLICK_COMMENT_OPEN:
                acted = EngagementActions.click(scan.commentOpenNode);
                if (acted) {
                    commentSurfaceTouched = true;
                    requiresVerifiedCommentComposer = scan.versionedCommentEntry || scan.kuaishouCommentFromRail;
                    commentFillAttempts = 0;
                    String message = scan.versionedCommentEntry
                            ? "已通过抖音 41.4.0 控件请求打开评论，等待确认评论区。"
                            : scan.kuaishouCommentFromRail
                            ? "已通过快手视频操作栏请求打开评论，等待确认评论区。" : "已打开评论输入。";
                    Diagnostics.info(this, message);
                }
                break;
            case FILL_COMMENT:
                acted = EngagementActions.fillEditable(scan.editableNode, draft);
                if (acted) {
                    commentSurfaceTouched = true;
                    Diagnostics.info(this, "已填入评论草稿，准备发送。");
                }
                break;
            case CLICK_COMMENT_SEND:
                if (!scan.containsDraft(draft)) {
                    Diagnostics.info(this, "计划评论，未在唯一输入框核对到已填草稿，跳过发送。");
                    return false;
                }
                acted = EngagementActions.click(scan.commentSendNode);
                if (acted) {
                    commentSurfaceTouched = true;
                    EngagementSession.incrementComment(preferences);
                    Diagnostics.info(this, "已提交评论发送操作，结果待核验。");
                }
                break;
            case SKIP_LIKE_ALREADY:
                Diagnostics.info(this, "当前帖子已点赞，跳过点赞。");
                return false;
            case SKIP_FAVORITE_ALREADY:
                Diagnostics.info(this, "当前帖子已收藏，跳过收藏。");
                return false;
            case SKIP_LIKE_MISSING:
                logUnavailableControl("点赞", scan.likeMatches, scan);
                return false;
            case SKIP_LIKE_UNKNOWN:
                Diagnostics.info(this, scan.versionedDouyinRail
                        ? "抖音已识别点赞按钮，当前点赞状态无法确认，跳过。"
                        : "计划点赞，控件状态无法确认，跳过本条点赞。");
                return false;
            case SKIP_FAVORITE_MISSING:
                logUnavailableControl("收藏", scan.favoriteMatches, scan);
                return false;
            case SKIP_FAVORITE_UNKNOWN:
                Diagnostics.info(this, scan.versionedDouyinRail
                        ? "抖音已识别收藏按钮，当前收藏状态无法确认，跳过。"
                        : scan.kuaishouFavoriteFromRail ? "快手已定位视频操作栏的收藏按钮，状态无法确认，跳过。"
                        : "计划收藏，控件状态无法确认，跳过本条收藏。");
                return false;
            case SKIP_FAVORITE_FOLDER_AMBIGUOUS:
                Diagnostics.info(this, "收藏夹选择不唯一，已跳过自动收藏。");
                return false;
            case SKIP_COMMENT_MISSING:
                if (requiresVerifiedCommentComposer && (!scan.commentComposerConfirmed || scan.sensitiveUi)) {
                    Diagnostics.info(this, Platform.labelFor(runner.targetPackage())
                            + " 评论入口已请求打开，尚未识别到明确的评论区，跳过发送。");
                } else if (engagementPhase == EngagementPlanner.Phase.COMMENT_FILL) {
                    logUnavailableControl("评论输入", scan.editableMatches, scan);
                } else if (engagementPhase == EngagementPlanner.Phase.COMMENT_SEND) {
                    if (scan.editableNode == null) {
                        logUnavailableControl("评论输入", scan.editableMatches, scan);
                    } else {
                        logUnavailableControl("评论发送", scan.commentSendMatches, scan);
                    }
                } else {
                    logUnavailableControl("评论入口", scan.commentOpenMatches, scan);
                }
                return false;
            default:
                return false;
        }
        if (!acted) {
            Diagnostics.info(this, "互动控件未接受操作（" + step.name() + "），继续浏览。");
        }
        return acted;
    }

    private void logUnavailableControl(String action, int matches, EngagementActions.Scan scan) {
        String reason = matches == 0 ? "未找到对应控件"
                : matches == 1 ? "控件当前不可用" : "找到 " + matches + " 个候选，无法确定正确控件";
        String target = runner.targetPackage();
        String counts = matches == 0 ? "（" + scan.diagnosticCounts() + "）" : "";
        if (matches > 1 && Platform.KUAISHOU.packageName.equals(target)) {
            if ("收藏".equals(action)) {
                counts = kuaishouCandidateCounts(scan.favoriteDirectMatches, scan.favoriteRailMatches);
            } else if ("评论入口".equals(action)) {
                counts = kuaishouCandidateCounts(scan.commentOpenDirectMatches, scan.commentOpenRailMatches);
            }
        }
        Diagnostics.info(this, Platform.labelFor(target) + " 计划" + action + "，" + reason + counts + "。");
    }

    private static String kuaishouCandidateCounts(int direct, int aligned) {
        return "（可独立点击 " + direct + " 个，与点赞同栏 " + aligned + " 个）";
    }

    /**
     * Taps near the top of the target window to close a leftover comment sheet or folder picker.
     * Never uses {@code GLOBAL_ACTION_BACK} (see {@link CommentPanelPolicy}).
     */
    private void dispatchCommentDismissTap() {
        if (!canAct()) {
            engagementPhase = EngagementPlanner.Phase.DONE;
            finishEngagementAndSwipe();
            return;
        }
        Rect bounds = swipeBounds();
        if (bounds == null) {
            if (!isTargetApplicationWindowPresent()) {
                checkPossibleTargetDeparture("关闭互动浮层前未找到目标窗口");
                return;
            }
            engagementPhase = EngagementPlanner.Phase.DONE;
            finishEngagementAndSwipe();
            return;
        }
        commentDismissAttempts++;
        float x = bounds.exactCenterX();
        float y = bounds.top + bounds.height() * CommentPanelPolicy.dismissTapYFraction();
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0L, 80L))
                .build();
        final long gestureEpoch = actionEpoch;
        boolean dispatched = dispatchGesture(gesture, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                if (gestureEpoch != actionEpoch) {
                    return;
                }
                gestureInFlight = false;
                engagementPhase = EngagementPlanner.Phase.COMMENT_DISMISS;
                scheduleEngagementStep(COMMENT_DISMISS_DELAY_MS);
            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                if (gestureEpoch != actionEpoch) {
                    return;
                }
                gestureInFlight = false;
                Diagnostics.info(AutoSwipeAccessibilityService.this,
                        "关闭评论浮层的轻点被取消，继续尝试上滑。");
                engagementPhase = EngagementPlanner.Phase.COMMENT_DISMISS;
                scheduleEngagementStep(COMMENT_DISMISS_DELAY_MS);
            }
        }, handler);
        if (!dispatched) {
            Diagnostics.info(this, "无法轻点关闭评论浮层，继续上滑。");
            engagementPhase = EngagementPlanner.Phase.DONE;
            finishEngagementAndSwipe();
            return;
        }
        gestureInFlight = true;
        Diagnostics.info(this, "评论或收藏浮层仍在，轻点关闭（"
                + commentDismissAttempts + "/" + CommentPanelPolicy.MAX_DISMISS_ATTEMPTS
                + "），不使用返回键。");
    }

    /**
     * Marks the current video ordinal as engaged so a later gesture failure only retries the
     * swipe, then hands off to {@link #dispatchSwipeIfAllowed()}.
     */
    private void finishEngagementAndSwipe() {
        markCurrentEngagementFinished();
        dispatchSwipeIfAllowed();
    }

    private void markCurrentEngagementFinished() {
        lastEngagedOrdinal = EngagementPlan.currentVideoOrdinal(preferences);
        engagementBusy = false;
    }

    // ---- Gestures ----------------------------------------------------------------------------

    private void dispatchSwipeIfAllowed() {
        if (!canContinueSession() || !canAct() || engagementScheduled) {
            return;
        }
        if (watchingListDetail) {
            if (beginReturnFromListDetail()) {
                return;
            }
            // No safe in-app return. Do not press Back again; count this watch with a normal swipe.
            watchingListDetail = false;
        }
        // ClipPilot / SwipeLoopPolicy: only target-window bounds are required before swipe.
        // Missing content identity must not stop the loop.
        Rect bounds = swipeBounds();
        if (bounds == null) {
            // A small in-app popup can be the active window while the target feed is still
            // underneath. That is not the user leaving, and it must not cancel the 90s
            // no-progress watchdog that switches to the next platform.
            if (isTargetApplicationWindowPresent()) {
                Diagnostics.info(this, "当前窗口太小，像是平台弹窗，目标应用仍在屏幕上，不按离开处理。");
                if (!swipeScheduled) {
                    scheduleNext();
                }
                return;
            }
            checkPossibleTargetDeparture("上滑前未找到目标窗口");
            return;
        }
        if (!SessionStore.reserveGestureAttempt(preferences, runner.startedAt())) {
            stopSession(getString(R.string.summary_attempt_budget), false, true);
            return;
        }
        final boolean countsAsMatch = runner.pendingSwipeCountsAsMatch();
        final boolean scanLimitAfterSwipe = runner.scanLimitReachedAfterSwipe();
        Path path = new Path();
        float x = bounds.exactCenterX();
        path.moveTo(x, bounds.top + bounds.height() * 0.78f);
        path.lineTo(x, bounds.top + bounds.height() * 0.28f);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0L, 420L))
                .build();
        final long gestureEpoch = actionEpoch;
        boolean dispatched = dispatchGesture(gesture, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                if (gestureEpoch != actionEpoch) {
                    // Stale callback from before a platform switch / leave / stop: never count it.
                    return;
                }
                gestureInFlight = false;
                // ClipPilot / SwipeLoopPolicy: count immediately without content-switch proof.
                onSwipeCompleted(countsAsMatch, scanLimitAfterSwipe);
            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                if (gestureEpoch != actionEpoch) {
                    return;
                }
                gestureInFlight = false;
                if (runner == null || !SessionStore.isRunning(preferences)) {
                    return;
                }
                if (!gestureCancellationRecorded) {
                    gestureCancellationRecorded = true;
                    Diagnostics.error(AutoSwipeAccessibilityService.this,
                            "系统取消了上滑手势。可能因目标应用切换、屏幕状态变化或厂商系统限制。");
                }
                onGestureFailure("上滑手势被系统取消");
            }
        }, handler);
        if (!dispatched) {
            if (!gestureDispatchFailureRecorded) {
                gestureDispatchFailureRecorded = true;
                Diagnostics.error(this,
                        "系统拒绝发送上滑手势（dispatchGesture=false）。请确认无障碍服务仍处于开启状态。");
            }
            onGestureFailure("系统拒绝发送上滑手势");
            return;
        }
        gestureInFlight = true;
        if (!firstGestureRecorded) {
            firstGestureRecorded = true;
            Diagnostics.info(this, Platform.labelFor(runner.targetPackage())
                    + " 本次进入前台后已提交首个上滑手势（已刷 "
                    + runner.activeVideos() + "/" + runner.quota() + "）。");
        }
        notifications.publish(preferences, progressMessage(R.string.phase_switching_video));
    }




    /**
     * Swipe inside the target window's bounds (split screen, foldable outer display, navigation
     * bars). Returns {@code null} when the active window does not belong to the target app.
     */
    private Rect swipeBounds() {
        AccessibilityNodeInfo root = obtainLargestTargetApplicationRoot();
        if (root == null) {
            return null;
        }
        Rect bounds = new Rect();
        root.getBoundsInScreen(bounds);
        ContentScanner.recycle(root);
        if (bounds.width() < 100 || bounds.height() < 200) {
            return null;
        }
        return bounds;
    }

    private void onSwipeCompleted(boolean countsAsMatch, boolean scanLimitAfterSwipe) {
        if (!canContinueSession()
                || !targetInForeground
                || !pendingTargetDeparture.isEmpty()
                || InteractionSession.isPaused(preferences)) {
            return;
        }
        recordWatchCompleted(countsAsMatch, scanLimitAfterSwipe, true);
    }

    // ---- Platform transitions ----------------------------------------------------------------

    private void advanceToNextTask(boolean skipped) {
        cancelPendingSwipe();
        cancelContentAnalysis();
        cancelAppSwitchTimeout();
        cancelNoProgressWatchdog();
        resetSurfaceAssist();
        targetInForeground = false;
        gestureInFlight = false;
        consecutiveGestureFailures = 0;
        platformPopupDismissAttempts = 0;
        String finishedLabel = Platform.labelFor(runner.targetPackage());
        if (skipped) {
            TaskStatsStore.recordPlatformSkipped(preferences);
        } else {
            TaskStatsStore.recordPlatformCompleted(preferences);
            Diagnostics.info(this, finishedLabel + " 已完成 " + runner.quota()
                    + (runner.targetingEnabled() ? " 个定向命中视频。" : " 个视频任务。"));
        }
        actionEpoch++;
        analyzedContentId = "";
        boolean hasNext = runner.advance(skipped);
        String transition = runner.lastTransitionDiagnostic();
        if (!transition.isEmpty()) {
            Diagnostics.info(this, transition);
        }
        persistRunner();
        if (!hasNext) {
            finishBatchFromRunner();
            return;
        }
        launchActivePlatformAfterTransition();
    }

    /**
     * Anomaly path: launch failure, switch timeout, no-progress watchdog, or repeated gesture
     * failures. May park the platform for one revisit instead of counting a final skip.
     */
    private void handlePlatformException(String reason) {
        if (!canContinueSession() || !pendingTargetDeparture.isEmpty()) {
            return;
        }
        cancelPendingSwipe();
        cancelContentAnalysis();
        cancelAppSwitchTimeout();
        cancelNoProgressWatchdog();
        resetSurfaceAssist();
        targetInForeground = false;
        gestureInFlight = false;
        consecutiveGestureFailures = 0;
        platformPopupDismissAttempts = 0;
        actionEpoch++;
        analyzedContentId = "";
        boolean wasAlreadyRevisited = runner.hasUsedRevisit(runner.activeIndex());
        boolean hasNext = runner.onException(reason);
        String transition = runner.lastTransitionDiagnostic();
        if (!transition.isEmpty()) {
            Diagnostics.error(this, transition);
        }
        if (wasAlreadyRevisited || runner.lastExceptionDisposition()
                == SessionRunner.ExceptionDisposition.FINAL_SKIP_SWITCH
                || runner.lastExceptionDisposition()
                == SessionRunner.ExceptionDisposition.FINAL_SKIP_FINISH) {
            TaskStatsStore.recordPlatformSkipped(preferences);
        }
        persistRunner();
        if (!hasNext) {
            finishBatchFromRunner();
            return;
        }
        launchActivePlatformAfterTransition();
    }

    private void finishBatchFromRunner() {
        String result = runner.finishedNormally()
                ? getString(R.string.summary_all_done, runner.completedPlatforms())
                : getString(R.string.summary_finished_with_skips,
                runner.completedPlatforms(), runner.skippedPlatforms());
        Diagnostics.info(this, "整批互动提交次数（结果待核验）为点赞 " + EngagementSession.likeCount(preferences)
                + "、收藏 " + EngagementSession.favoriteCount(preferences)
                + "、评论 " + EngagementSession.commentCount(preferences) + "。");
        stopSession(result, runner.finishedNormally(), false);
    }

    private void launchActivePlatformAfterTransition() {
        String nextPackage = runner.targetPackage();
        String switchingMessage = getString(R.string.summary_switching_to, platformName(nextPackage));
        preferences.edit().putString(SessionKeys.SESSION_SUMMARY, switchingMessage).apply();
        notifications.publish(preferences, progressMessage(R.string.phase_switching_app));
        Diagnostics.info(this, "正在打开 " + Platform.labelFor(nextPackage) + "（队列位置 "
                + (runner.activeIndex() + 1) + "/" + runner.queue().size()
                + "，已完成条数 " + runner.activeVideos() + "/" + runner.quota() + "）。");
        if (!launchTargetPackage(this, nextPackage, true)
                && !retryPlatformFromForeground(nextPackage, true)) {
            handlePlatformException("无法打开目标平台：" + Platform.labelFor(nextPackage));
        }
    }

    private void onGestureFailure(String reason) {
        if (runner == null || !SessionStore.isRunning(preferences) || !pendingTargetDeparture.isEmpty()) {
            return;
        }
        if (SwipeLoopPolicy.actionAfterGestureFailure()
                != SwipeLoopPolicy.GestureFailureAction.RESCHEDULE) {
            stopSession(getString(R.string.summary_transition_unconfirmed), false, true);
            return;
        }
        consecutiveGestureFailures++;
        Diagnostics.error(this, reason + "（连续失败 "
                + consecutiveGestureFailures + "/" + MAX_CONSECUTIVE_GESTURE_FAILURES + "）。");
        if (consecutiveGestureFailures >= MAX_CONSECUTIVE_GESTURE_FAILURES) {
            onPlatformStuck("连续 " + MAX_CONSECUTIVE_GESTURE_FAILURES
                    + " 次上滑失败：" + reason);
            return;
        }
        scheduleRandomSwipe();
    }

    private void markProgressAndArmWatchdog() {
        lastProgressAtElapsedMs = android.os.SystemClock.elapsedRealtime();
        scheduleNoProgressWatchdog(NO_PROGRESS_TIMEOUT_MS);
    }

    private void scheduleNoProgressWatchdog(long delayMs) {
        handler.removeCallbacks(noProgressWatchdogRunnable);
        if (runner == null
                || !SessionStore.isRunning(preferences)
                || InteractionSession.isPaused(preferences)
                || !targetInForeground) {
            noProgressWatchdogScheduled = false;
            return;
        }
        noProgressWatchdogScheduled = true;
        handler.postDelayed(noProgressWatchdogRunnable, Math.max(1L, delayMs));
    }

    private void cancelNoProgressWatchdog() {
        handler.removeCallbacks(noProgressWatchdogRunnable);
        noProgressWatchdogScheduled = false;
    }

    private void resetSurfaceAssist() {
        cancelTargetDepartureCheck();
        watchingListDetail = false;
        listEntryInFlight = false;
        listGridSeen = false;
        listCommentsRequested = false;
        listReadingWaited = false;
        listEntryChecks = 0;
        listLayoutMisses = 0;
        listReturnChecks = 0;
        skipListProbeForCurrentVideo = false;
        listScrollsWithoutCard = 0;
        listReturnAttempts = 0;
        listBackMayExit = false;
        listExitRecoveryLaunched = false;
        openedListCardKeys.clear();
        visionAttemptedThisVisit = false;
        visionInFlight = false;
        visionEpoch = -1L;
        cancelTargetEntryProbes();
        handler.removeCallbacks(confirmListEntryRunnable);
        handler.removeCallbacks(verifyListReturnRunnable);
    }

    /**
     * Opens one unvisited card when the target window is a grid. Returns true only when a card
     * open or an uncounted list scroll actually started, so the caller may cancel the feed swipe.
     * Misclassified grids, failed clicks, and exhausted scroll budgets return false so the normal
     * swipe loop can still increment {@code activeVideos} and advance platforms.
     */
    private boolean tryEnterListCard() {
        if (runner == null || !canAct() || listEntryInFlight || watchingListDetail) {
            return false;
        }
        boolean readDetails = usesListReading();
        if (dismissPublishSheetBeforeListPath()) {
            // Sheet present: 取消 was the only click considered. No card open, no list scroll,
            // and the feed swipe is not blocked, so counting and platform advance continue.
            if (readDetails) {
                waitForListStep(700L);
                return true;
            }
            return PublishSheetListPathPolicy.listPathTakesOverAfterPublishSheet();
        }
        FeedLayoutActions.Snapshot snapshot = inspectFeed();
        try {
            FeedLayoutPolicy.Decision decision = FeedLayoutPolicy.classify(runner.targetPackage(),
                    snapshot.screenWidth, snapshot.screenHeight, snapshot.cards, openedListCardKeys);
            if (readDetails && snapshot.reading.sensitive) {
                handlePlatformException("列表浏览遇到登录、验证或其他敏感页面");
                return true;
            }
            if (readDetails && decision.kind != FeedLayoutPolicy.Kind.CARD_GRID) {
                if (!listGridSeen && decision.kind == FeedLayoutPolicy.Kind.FULLSCREEN_PLAYER
                        && (snapshot.reading.playback || snapshot.reading.hasCommentsControl())) {
                    return false;
                }
                retryUnconfirmedList("未识别到列表卡片或可浏览的全屏播放页");
                return true;
            }
            if (readDetails) {
                listGridSeen = true;
                listLayoutMisses = 0;
            }
            ListSwipeGatePolicy.Action gate = ListSwipeGatePolicy.choose(
                    decision.kind, decision.openSourceIndex, listScrollsWithoutCard);
            if (gate == ListSwipeGatePolicy.Action.FALL_THROUGH) {
                if (readDetails) {
                    handlePlatformException("列表已滚动查找，仍未找到新的可打开卡片");
                    return true;
                }
                return false;
            }
            if (gate == ListSwipeGatePolicy.Action.OPEN_CARD) {
                if (readDetails && !decision.openKey.isEmpty()) {
                    openedListCardKeys.add(decision.openKey);
                }
                if (!FeedLayoutActions.clickCard(snapshot, decision.openSourceIndex)
                        && (!decision.xhsColumnGrid || !tapXhsColumnCard(snapshot, decision.openSourceIndex))) {
                    if (readDetails) {
                        Diagnostics.info(this, "卡片未接受打开，尝试下一个候选。");
                        waitForListStep(600L);
                        return true;
                    }
                    Diagnostics.info(this, "列表卡片点击未被接受，继续原来的上滑，避免卡住无法切平台。");
                    return ListSwipeGatePolicy.blocksSwipeAfterFailedOpen();
                }
                if (!readDetails && !decision.openKey.isEmpty()) {
                    openedListCardKeys.add(decision.openKey);
                }
                listEntryInFlight = true;
                listEntryChecks = 0;
                if (!readDetails) {
                    listScrollsWithoutCard = 0;
                }
                handler.postDelayed(confirmListEntryRunnable, 800L);
                Diagnostics.info(this, "已请求打开列表卡片，等待确认详情页。");
                return true;
            }
            // SCROLL_FOR_MORE: only block the feed swipe when the scroll gesture starts.
            listScrollsWithoutCard++;
            if (!dispatchUncountedListScroll()) {
                listScrollsWithoutCard = Math.max(0, listScrollsWithoutCard - 1);
                if (readDetails) {
                    handlePlatformException("列表滚动未被系统接受");
                    return true;
                }
                return false;
            }
            return true;
        } finally {
            snapshot.recycle();
        }
    }

    private boolean usesListReading() {
        return runner != null && ListReadingPolicy.appliesTo(runner.targetPackage());
    }

    private void waitForListStep(long delayMs) {
        if (canAct()) {
            handler.removeCallbacks(swipeRunnable);
            swipeScheduled = true;
            handler.postDelayed(swipeRunnable, delayMs);
        }
    }

    private void retryUnconfirmedList(String reason) {
        if (++listLayoutMisses >= ListReadingPolicy.MAX_ENTRY_CHECKS) {
            handlePlatformException(reason);
        } else {
            Diagnostics.info(this, Platform.labelFor(runner.targetPackage()) + " " + reason + "，稍后重新识别。");
            waitForListStep(1_200L);
        }
    }

    private boolean tapXhsColumnCard(FeedLayoutActions.Snapshot snapshot, int sourceIndex) {
        FeedLayoutPolicy.Bounds card = FeedLayoutActions.cardBounds(snapshot, sourceIndex);
        if (card == null || !canAct() || !isTargetWindowActive()) {
            return false;
        }
        Rect window = swipeBounds();
        if (window == null || !window.contains(card.centerX(), card.centerY())
                || (card.centerY() - window.top) * 100 >= window.height() * 82) {
            return false;
        }
        Path path = new Path();
        path.moveTo(card.centerX(), card.centerY());
        GestureDescription tap = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0L, 70L))
                .build();
        boolean submitted = dispatchGesture(tap, null, handler);
        if (submitted) {
            Diagnostics.info(this, "已轻点确认的小红书双列帖子卡片，等待详情页。");
        }
        return submitted;
    }

    private void confirmListEntry() {
        listEntryInFlight = false;
        if (!canAct()) {
            return;
        }
        if (dismissPublishSheetBeforeListPath()) {
            // The "detail" seen after a card click is the publish sheet, not a video.
            // Do not mark a list detail; continue the normal swipe wait.
            if (!swipeScheduled) {
                scheduleNext();
            }
            return;
        }
        FeedLayoutActions.Snapshot snapshot = inspectFeed();
        try {
            FeedLayoutPolicy.Decision decision = FeedLayoutPolicy.classify(runner.targetPackage(),
                    snapshot.screenWidth, snapshot.screenHeight, snapshot.cards, openedListCardKeys);
            if (usesListReading()) {
                if (snapshot.reading.sensitive) {
                    handlePlatformException("打开卡片后遇到登录、验证或其他敏感页面");
                } else if (isConfirmedListDetail(snapshot, decision)) {
                    watchingListDetail = true;
                    listScrollsWithoutCard = 0;
                    listReturnAttempts = 0;
                    listCommentsRequested = false;
                    listReadingWaited = false;
                    Diagnostics.info(this, "已确认进入列表详情，开始停留浏览。");
                    continueListReading(snapshot, decision);
                } else if (++listEntryChecks < ListReadingPolicy.MAX_ENTRY_CHECKS) {
                    listEntryInFlight = true;
                    handler.postDelayed(confirmListEntryRunnable, 650L);
                } else {
                    retryUnconfirmedList("点开卡片后未确认内容详情，本条未计数");
                }
                return;
            }
            boolean unconfirmedXhsDetail = Platform.REDNOTE.packageName.equals(runner.targetPackage())
                    && decision.kind == FeedLayoutPolicy.Kind.UNKNOWN
                    && snapshot.labeledBack == null && snapshot.topLeft == null;
            if (decision.kind == FeedLayoutPolicy.Kind.CARD_GRID || unconfirmedXhsDetail) {
                skipListProbeForCurrentVideo = true;
                Diagnostics.info(this, "未确认进入详情页，下一次按普通上滑处理。");
                if (!swipeScheduled) {
                    scheduleNext();
                }
                return;
            }
            watchingListDetail = true;
            listReturnAttempts = 0;
            Diagnostics.info(this, "已确认进入列表详情页，按当前浏览节奏停留。");
            scheduleNext();
        } finally {
            snapshot.recycle();
        }
    }

    private boolean isConfirmedListDetail(FeedLayoutActions.Snapshot snapshot, FeedLayoutPolicy.Decision layout) {
        return ListReadingPolicy.confirmsDetail(layout.kind, snapshot.labeledBack != null,
                snapshot.reading.playback, snapshot.reading.hasCommentsControl(), snapshot.reading.sensitive);
    }

    private void continueListReading() {
        FeedLayoutActions.Snapshot snapshot = inspectFeed();
        try {
            FeedLayoutPolicy.Decision layout = FeedLayoutPolicy.classify(runner.targetPackage(),
                    snapshot.screenWidth, snapshot.screenHeight, snapshot.cards, openedListCardKeys);
            continueListReading(snapshot, layout);
        } finally {
            snapshot.recycle();
        }
    }

    private void continueListReading(FeedLayoutActions.Snapshot snapshot, FeedLayoutPolicy.Decision layout) {
        FeedLayoutActions.ReadingControls reading = snapshot.reading;
        if (snapshot.screenWidth == 0) {
            checkPossibleTargetDeparture("详情浏览时未能读取目标窗口");
            return;
        }
        if (reading.sensitive) {
            handlePlatformException("详情浏览遇到登录、验证或其他敏感页面");
            return;
        }
        if (listCommentsRequested) {
            continueListComments(snapshot, layout);
            return;
        }
        if (!isConfirmedListDetail(snapshot, layout)) {
            if (layout.kind == FeedLayoutPolicy.Kind.CARD_GRID) {
                watchingListDetail = false;
                waitForListStep(650L);
            } else {
                handlePlatformException("详情页已变化，本条未计数");
            }
            return;
        }
        if (listReadingWaited) {
            listReturnChecks = 0;
            if (!beginReturnFromListDetail()) {
                handlePlatformException("找不到可确认的返回路径，本条未计数");
            }
            return;
        }
        if (!reading.commentsHeading && !reading.commentsEmpty && reading.commentEntry != null
                && EngagementActions.click(reading.commentEntry)) {
            listCommentsRequested = true;
            listEntryChecks = 0;
            waitForListStep(850L);
            return;
        }
        waitOnListContent(reading);
    }

    private void continueListComments(FeedLayoutActions.Snapshot snapshot, FeedLayoutPolicy.Decision layout) {
        FeedLayoutActions.ReadingControls reading = snapshot.reading;
        if (!reading.commentsHeading && !reading.commentsEmpty) {
            if (++listEntryChecks < ListReadingPolicy.MAX_ENTRY_CHECKS) {
                waitForListStep(700L);
            } else if (isConfirmedListDetail(snapshot, layout)) {
                listCommentsRequested = false;
                waitOnListContent(reading);
            } else {
                handlePlatformException("打开评论后未确认评论区或内容详情，本条未计数");
            }
            return;
        }
        if (!listReadingWaited) {
            waitOnListContent(reading);
            return;
        }
        // Undo only the read-only comments entry opened by this session, with explicit comment
        // evidence and no focused input. The existing automatic comment composer stays separate.
        boolean closed = EngagementActions.click(reading.closeComments)
                || !snapshot.commentSheetOpen && isTargetWindowActive() && performGlobalAction(GLOBAL_ACTION_BACK);
        if (!closed) {
            handlePlatformException("评论区没有可确认的关闭路径，本条未计数");
            return;
        }
        listCommentsRequested = false;
        Diagnostics.info(this, "已请求关闭评论区，等待回到内容详情。");
        waitForListStep(900L);
    }

    private void waitOnListContent(FeedLayoutActions.ReadingControls reading) {
        boolean hasComments = !reading.commentsEmpty
                && (reading.commentsCounted || reading.commentsHeading && reading.commentScroll != null);
        boolean scrolled = hasComments && reading.commentScroll != null
                && reading.commentScroll.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
        int seconds = ListReadingPolicy.readingSeconds(hasComments, swipeRandom);
        listReadingWaited = true;
        Diagnostics.info(this, (scrolled ? "已向下浏览评论，" : hasComments ? "已看到评论区，" : "正在浏览详情，")
                + "停留 " + seconds + " 秒。");
        waitForListStep(seconds * 1_000L);
    }

    /** @return true when a return toward the list was started and the swipe must wait */
    private boolean beginReturnFromListDetail() {
        if (dismissPublishSheetBeforeListPath()) {
            // Publish sheet over a list detail: close it with 取消 only, never with Back.
            // Returning false lets the caller continue the normal swipe.
            return false;
        }
        FeedLayoutActions.Snapshot snapshot = inspectFeed();
        try {
            FeedLayoutPolicy.Decision layout = FeedLayoutPolicy.classify(runner.targetPackage(),
                    snapshot.screenWidth, snapshot.screenHeight, snapshot.cards, openedListCardKeys);
            boolean stillGrid = layout.kind == FeedLayoutPolicy.Kind.CARD_GRID;
            boolean fullscreen = layout.kind == FeedLayoutPolicy.Kind.FULLSCREEN_PLAYER;
            boolean readDetails = usesListReading();
            if (readDetails && !isConfirmedListDetail(snapshot, layout)) {
                return false;
            }
            ListDetailNavigationPolicy.Action action = ListDetailNavigationPolicy.choose(
                    true, stillGrid, fullscreen, snapshot.labeledBack != null,
                    !readDetails && snapshot.topLeft != null, snapshot.commentSheetOpen, listReturnAttempts);
            if (action == ListDetailNavigationPolicy.Action.NONE) {
                if (stillGrid) {
                    watchingListDetail = false;
                    listReturnAttempts = 0;
                    // Back on the list: try a card, but do not consume this feed swipe.
                    tryEnterListCard();
                    if (gestureInFlight && !swipeScheduled) {
                        scheduleNext();
                    }
                    return false;
                }
                return false;
            }
            listReturnAttempts++;
            listBackMayExit = true;
            boolean started;
            if (action == ListDetailNavigationPolicy.Action.PRESS_BACK) {
                started = performGlobalAction(GLOBAL_ACTION_BACK);
            } else {
                started = FeedLayoutActions.clickBackControl(snapshot, action);
            }
            if (!started) {
                listBackMayExit = false;
                listReturnAttempts = Math.max(0, listReturnAttempts - 1);
                return false;
            }
            if (action == ListDetailNavigationPolicy.Action.PRESS_BACK) {
                Diagnostics.info(this, "详情页没有返回控件，已确认是从列表点进的全屏播放，执行一次返回。");
            } else {
                Diagnostics.info(this, "已点应用内返回，回到列表后会计入已刷条数。");
            }
            handler.postDelayed(verifyListReturnRunnable, 800L);
            return true;
        } finally {
            snapshot.recycle();
        }
    }

    private void verifyListReturn() {
        if (!canContinueSession() || !pendingTargetDeparture.isEmpty()) {
            return;
        }
        if (InteractionSession.isPaused(preferences)) {
            listBackMayExit = false;
            return;
        }
        if (!targetInForeground || !isTargetApplicationWindowPresent()) {
            if (listBackMayExit) {
                listBackMayExit = false;
                recoverAccidentalListExit();
            }
            return;
        }
        FeedLayoutActions.Snapshot snapshot = inspectFeed();
        boolean backOnGrid = false;
        try {
            FeedLayoutPolicy.Decision layout = FeedLayoutPolicy.classify(runner.targetPackage(),
                    snapshot.screenWidth, snapshot.screenHeight, snapshot.cards, openedListCardKeys);
            backOnGrid = layout.kind == FeedLayoutPolicy.Kind.CARD_GRID;
        } finally {
            snapshot.recycle();
        }
        if (!backOnGrid) {
            if (usesListReading()) {
                if (++listReturnChecks < ListReadingPolicy.MAX_ENTRY_CHECKS) {
                    handler.postDelayed(verifyListReturnRunnable, 700L);
                } else {
                    handlePlatformException("返回后未确认列表，本条未计数");
                }
                return;
            }
            listBackMayExit = false;
            watchingListDetail = false;
            listReturnAttempts = 0;
            scheduleNext();
            return;
        }
        listBackMayExit = false;
        watchingListDetail = false;
        listReturnAttempts = 0;
        boolean countsAsMatch = runner.pendingSwipeCountsAsMatch();
        boolean scanLimit = runner.scanLimitReachedAfterSwipe();
        SessionRunner.SwipeOutcome outcome = recordWatchCompleted(countsAsMatch, scanLimit, false);
        if (outcome == SessionRunner.SwipeOutcome.CONTINUE
                && runner != null
                && SessionStore.isRunning(preferences)
                && targetInForeground) {
            tryEnterListCard();
            if (!swipeScheduled) {
                scheduleNext();
            }
        }
    }

    private void recoverAccidentalListExit() {
        cancelTargetDepartureCheck();
        listExitRecoveryLaunched = true;
        watchingListDetail = false;
        listEntryInFlight = false;
        listReturnAttempts = 0;
        gestureInFlight = false;
        targetInForeground = false;
        actionEpoch++;
        cancelPendingSwipe();
        cancelContentAnalysis();
        if (runner == null) {
            return;
        }
        int kept = runner.activeVideos();
        Diagnostics.info(this, "列表返回离开了目标应用，已刷 " + kept + "/" + runner.quota()
                + " 保留，重新打开且不清空对方页面栈。");
        String packageName = runner.targetPackage();
        if (!launchTargetPackage(this, packageName, false)
                && !retryPlatformFromForeground(packageName, false)) {
            handlePlatformException("列表返回后无法重新打开：" + Platform.labelFor(packageName));
        }
    }

    /**
     * Scrolls a grid to reveal more cards. Does not increment activeVideos.
     *
     * @return true when the scroll gesture was accepted by the system
     */
    private boolean dispatchUncountedListScroll() {
        Rect bounds = swipeBounds();
        if (bounds == null) {
            // Target window missing: same as a normal swipe miss — pause/wait, do not invent BACK.
            if (!isTargetApplicationWindowPresent()) {
                checkPossibleTargetDeparture("列表滚动前未找到目标窗口");
            }
            return false;
        }
        Path path = new Path();
        float x = bounds.exactCenterX();
        path.moveTo(x, bounds.top + bounds.height() * 0.72f);
        path.lineTo(x, bounds.top + bounds.height() * 0.42f);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0L, 320L))
                .build();
        final long gestureEpoch = actionEpoch;
        boolean dispatched = dispatchGesture(gesture, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                if (gestureEpoch != actionEpoch) {
                    return;
                }
                gestureInFlight = false;
                if (canAct() && !watchingListDetail) {
                    if (usesListReading()) {
                        openedListCardKeys.removeIf(key -> key.startsWith("p:"));
                    }
                    tryEnterListCard();
                    if (!swipeScheduled) {
                        scheduleNext();
                    }
                }
            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                if (gestureEpoch != actionEpoch) {
                    return;
                }
                gestureInFlight = false;
                if (canAct() && !watchingListDetail) {
                    scheduleNext();
                }
            }
        }, handler);
        if (dispatched) {
            gestureInFlight = true;
            return true;
        }
        return false;
    }

    private FeedLayoutActions.Snapshot inspectFeed() {
        if (runner == null) {
            return FeedLayoutActions.Snapshot.empty();
        }
        AccessibilityReadBudget budget = new AccessibilityReadBudget();
        AccessibilityNodeInfo root = usesListReading() ? obtainActiveTargetApplicationRoot(runner.targetPackage())
                : obtainTargetApplicationRoot(budget);
        try {
            FeedLayoutActions.Snapshot snapshot = FeedLayoutActions.collect(root, runner.targetPackage(), budget);
            if (!budget.hasTime()) {
                Diagnostics.info(this, "列表检查超时，跳过本次列表识别。");
            }
            return snapshot;
        } finally {
            ContentScanner.recycle(root);
        }
    }

    private SessionRunner.SwipeOutcome recordWatchCompleted(boolean countsAsMatch,
                                                           boolean scanLimitAfterSwipe,
                                                           boolean fromGesture) {
        skipListProbeForCurrentVideo = false;
        engagementPhase = EngagementPlanner.Phase.LIKE;
        cancelPendingEngagement();
        consecutiveGestureFailures = 0;
        platformPopupDismissAttempts = 0;
        visionAttemptedThisVisit = false;
        markProgressAndArmWatchdog();
        analyzedContentId = "";
        lastPageInspection = null;
        lastPageInspectionAt = 0L;
        boolean videoCounted = !runner.targetingEnabled() || countsAsMatch;
        SessionRunner.SwipeOutcome outcome = runner.onSwipeCompleted(countsAsMatch, scanLimitAfterSwipe);
        if (videoCounted) {
            TaskStatsStore.recordVideoCompleted(preferences);
            EngagementPlan.recordVideoCompleted(preferences);
        }
        persistRunner();
        if (fromGesture) {
            swipeCount++;
            Diagnostics.info(this, Platform.labelFor(runner.targetPackage())
                    + " 上滑手势已完成（已刷 " + runner.activeVideos() + "/" + runner.quota() + "）。");
        } else if (videoCounted) {
            Diagnostics.info(this, "已从列表详情返回，本条计入已刷 "
                    + runner.activeVideos() + "/" + runner.quota() + "。");
        } else {
            Diagnostics.info(this, "已从列表详情返回，本条未命中内容定向，不计入配额。");
        }
        switch (outcome) {
            case PLATFORM_COMPLETED:
                advanceToNextTask(false);
                break;
            case PLATFORM_SCAN_LIMIT:
                Diagnostics.info(this, Platform.labelFor(runner.targetPackage())
                        + " 已达到内容定向扫描上限，未完成目标，已跳过该平台。");
                advanceToNextTask(true);
                break;
            case CONTINUE:
            default:
                if (fromGesture) {
                    if (runner.targetingEnabled()) {
                        notifications.publish(preferences,
                                progressMessage(R.string.phase_waiting_next_content));
                        scheduleContentAnalysis(CONTENT_ANALYSIS_DELAY_MS);
                    } else {
                        notifications.publish(preferences, progressMessage(R.string.phase_running));
                        scheduleRandomSwipe();
                    }
                }
                break;
        }
        return outcome;
    }

    /** @return true when a chooser icon was actually clicked */
    private boolean maybeClickCloneChooser() {
        if (runner == null || targetInForeground || cloneChoiceAppliedForLaunch
                || !SessionStore.isRunning(preferences)
                || InteractionSession.isPaused(preferences)
                || pendingLaunchPackage.isEmpty()
                || !pendingLaunchPackage.equals(runner.targetPackage())) {
            return false;
        }
        String packageName = runner.targetPackage();
        String key = CloneChooserMemory.preferenceKey(packageName);
        CloneChooserPolicy.Side last = CloneChooserMemory.decode(
                key.isEmpty() || preferences == null ? "" : preferences.getString(key, ""));
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int screenHeight = getResources().getDisplayMetrics().heightPixels;
        CloneChooserActions.Target target = CloneChooserActions.find(
                interactiveWindows(), packageName, getPackageName(), last,
                clonePreferLeftThisLaunch, screenWidth, screenHeight);
        try {
            if (!target.found()) {
                return false;
            }
            if (!EngagementActions.click(target.node)) {
                Diagnostics.info(this, "系统双开选择框在，但图标点击未被接受，不记录左右。");
                return false;
            }
            cloneChoiceAppliedForLaunch = true;
            if (!key.isEmpty() && preferences != null) {
                preferences.edit().putString(key, CloneChooserMemory.encode(target.side)).apply();
            }
            Diagnostics.info(this, "系统双开选择框已点"
                    + (target.side == CloneChooserPolicy.Side.LEFT ? "左侧" : "右侧")
                    + "图标，下次启动点另一侧。");
            scheduleTargetEntryTimeout(packageName);
            return true;
        } finally {
            target.recycle();
        }
    }

    private void scheduleTargetEntryProbes() {
        cancelTargetEntryProbes();
        handler.postDelayed(targetEntryProbe, 450L);
        handler.postDelayed(targetEntryProbe, 1_400L);
        handler.postDelayed(targetEntryProbe, 2_600L);
    }

    private void cancelTargetEntryProbes() {
        handler.removeCallbacks(targetEntryProbe);
    }

    /** System confirmation remains a user action; normal launch retries are still available. */
    private void reportAssociatedLaunchPrompt() {
        if (associatedLaunchConsentReported) {
            return;
        }
        String packageName = runner.targetPackage();
        AccessibilityNodeInfo allow = AssociatedLaunchPromptActions.findAllowButton(
                interactiveWindows(), packageName, getPackageName(), Platform.labelFor(packageName));
        if (allow == null) {
            return;
        }
        ContentScanner.recycle(allow);
        associatedLaunchConsentReported = true;
        Diagnostics.info(this, "系统询问是否允许打开 "
                + Platform.labelFor(packageName) + "，等待你在系统弹窗中确认。");
    }

    private boolean launchXhsHomeScheme(Context context, String packageName) {
        Intent launch = PlatformLaunchIntent.xhsHomeFallback(packageName);
        if (launch == null) {
            return false;
        }
        try {
            context.startActivity(launch);
            xhsSchemeLaunchTried = true;
            Diagnostics.info(this, "已请求通过小红书首页链接打开。");
            watchPlatformLaunch(packageName);
            return true;
        } catch (ActivityNotFoundException | SecurityException exception) {
            Diagnostics.error(this, "小红书首页链接打不开："
                    + exception.getClass().getSimpleName() + "。");
            return false;
        }
    }

    private void watchPlatformLaunch(String packageName) {
        cloneChoiceAppliedForLaunch = false;
        associatedLaunchConsentReported = false;
        clonePreferLeftThisLaunch = swipeRandom.nextBoolean();
        scheduleTargetEntryTimeout(packageName);
        scheduleTargetEntryProbes();
    }

    /**
     * Stuck inside the target app. Vision runs once, after structural recovery, and only when a
     * model is configured. Anything else keeps the existing defer-and-revisit path.
     */
    private void onPlatformStuck(String reason) {
        if (!canContinueSession() || !pendingTargetDeparture.isEmpty()) {
            return;
        }
        if (VisionClickPolicy.keepWaitingForUser(targetInForeground,
                InteractionSession.isPaused(preferences))) {
            return;
        }
        if (usesListReading() && (listGridSeen || watchingListDetail)) {
            handlePlatformException(reason);
            return;
        }
        ModelGatewayConfig.Config config = ModelGatewayConfig.savedConfig(preferences);
        boolean tokenReady = ModelGatewaySession.token().length() >= 16;
        if (!VisionClickPolicy.shouldAttempt(config.enabled, tokenReady, visionAttemptedThisVisit,
                visionInFlight, targetInForeground, InteractionSession.isPaused(preferences))) {
            handlePlatformException(reason);
            return;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            handlePlatformException(reason + "；系统版本不支持卡住截图");
            return;
        }
        Rect bounds = swipeBounds();
        if (bounds == null) {
            if (isTargetApplicationWindowPresent()) {
                handlePlatformException(reason + "；弹窗挡住了可滑动区域");
            } else {
                checkPossibleTargetDeparture("恢复上滑前未找到目标窗口");
            }
            return;
        }
        visionAttemptedThisVisit = true;
        startVisionCapture(reason, new Rect(bounds));
    }

    @SuppressLint("UseRequiresApi")
    @TargetApi(Build.VERSION_CODES.R)
    private void startVisionCapture(String reason, Rect allowed) {
        visionInFlight = true;
        final long epoch = actionEpoch;
        visionEpoch = epoch;
        handler.postDelayed(() -> {
            if (epoch == visionEpoch && visionInFlight) {
                finishVisionFailure(epoch, reason, "看图超时未返回");
            }
        }, 40_000L);
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, command -> handler.post(command),
                    new TakeScreenshotCallback() {
                        @Override
                        public void onSuccess(ScreenshotResult result) {
                            HardwareBuffer buffer = result == null ? null : result.getHardwareBuffer();
                            if (buffer == null) {
                                finishVisionFailure(epoch, reason, "系统没有返回截图");
                                return;
                            }
                            try {
                                visionWorker.execute(() -> encodeAndLocate(
                                        epoch, reason, allowed, result, buffer));
                            } catch (RuntimeException unavailable) {
                                buffer.close();
                                finishVisionFailure(epoch, reason, "截图处理不可用");
                            }
                        }

                        @Override
                        public void onFailure(int errorCode) {
                            finishVisionFailure(epoch, reason, "系统拒绝截图");
                        }
                    });
        } catch (RuntimeException unavailable) {
            visionInFlight = false;
            visionEpoch = -1L;
            handlePlatformException(reason + "；截图不可用");
        }
    }

    @SuppressLint("UseRequiresApi")
    @TargetApi(Build.VERSION_CODES.R)
    private void encodeAndLocate(long epoch, String reason, Rect allowed, ScreenshotResult result,
                                 HardwareBuffer buffer) {
        byte[] jpeg = null;
        int imageWidth = 0;
        int imageHeight = 0;
        try {
            Bitmap hardware = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
            if (hardware == null) {
                throw new IllegalStateException("empty screenshot");
            }
            Bitmap bitmap = hardware.copy(Bitmap.Config.ARGB_8888, false);
            hardware.recycle();
            if (bitmap == null) {
                throw new IllegalStateException("screenshot copy failed");
            }
            int maxWidth = 720;
            if (bitmap.getWidth() > maxWidth) {
                int height = Math.max(1, Math.round(bitmap.getHeight()
                        * (maxWidth / (float) bitmap.getWidth())));
                Bitmap scaled = Bitmap.createScaledBitmap(bitmap, maxWidth, height, true);
                bitmap.recycle();
                bitmap = scaled;
            }
            imageWidth = bitmap.getWidth();
            imageHeight = bitmap.getHeight();
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            try {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 60, output)) {
                    throw new IllegalStateException("screenshot compress failed");
                }
                jpeg = output.toByteArray();
            } finally {
                bitmap.recycle();
            }
            if (jpeg.length == 0 || jpeg.length > 350_000) {
                jpeg = null;
            }
        } catch (RuntimeException failure) {
            jpeg = null;
        } finally {
            buffer.close();
        }
        if (jpeg == null || epoch != actionEpoch) {
            if (epoch == actionEpoch) {
                finishVisionFailure(epoch, reason, "截图无法编码");
            } else {
                handler.post(() -> {
                    if (epoch == visionEpoch) {
                        visionInFlight = false;
                        visionEpoch = -1L;
                    }
                });
            }
            return;
        }
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int screenHeight = getResources().getDisplayMetrics().heightPixels;
        String body = VisionClickProtocol.buildRequest(InteractionSession.newRequestId(),
                screenWidth, screenHeight, imageWidth, imageHeight,
                Base64.encodeToString(jpeg, Base64.NO_WRAP), reason);
        if (body.isEmpty()) {
            finishVisionFailure(epoch, reason, "截图请求无效");
            return;
        }
        ModelGatewayConfig.Config config = ModelGatewayConfig.savedConfig(preferences);
        ModelGatewayClient.Call call = new ModelGatewayClient.Call();
        ModelGatewayClient.VisionCallResult outcome = call.locate(config, ModelGatewaySession.token(),
                body, screenWidth, screenHeight, allowed.left, allowed.top, allowed.right,
                allowed.bottom);
        handler.post(() -> applyVisionOutcome(epoch, reason, outcome));
    }

    private void finishVisionFailure(long epoch, String reason, String detail) {
        handler.post(() -> {
            if (epoch != visionEpoch) {
                return;
            }
            visionInFlight = false;
            visionEpoch = -1L;
            if (epoch != actionEpoch || runner == null || !SessionStore.isRunning(preferences)) {
                return;
            }
            if (VisionClickPolicy.keepWaitingForUser(targetInForeground,
                    InteractionSession.isPaused(preferences))) {
                return;
            }
            handlePlatformException(reason + "；" + detail);
        });
    }

    private void applyVisionOutcome(long epoch, String reason,
                                    ModelGatewayClient.VisionCallResult outcome) {
        if (epoch != visionEpoch) {
            return;
        }
        visionInFlight = false;
        visionEpoch = -1L;
        if (epoch != actionEpoch || runner == null || !SessionStore.isRunning(preferences)) {
            return;
        }
        if (VisionClickPolicy.keepWaitingForUser(targetInForeground,
                InteractionSession.isPaused(preferences))) {
            return;
        }
        if (outcome == null || !outcome.hasPoint()) {
            if (outcome != null && outcome.authorizationFailure) {
                ModelGatewaySession.clear();
            }
            handlePlatformException(reason + "；看图未给出可点击位置");
            return;
        }
        dispatchVisionTap(outcome.parsed.point.x, outcome.parsed.point.y, epoch, reason);
    }

    private void dispatchVisionTap(float x, float y, long epoch, String reason) {
        if (!canContinueSession() || !pendingTargetDeparture.isEmpty()) {
            return;
        }
        if (!canAct() || epoch != actionEpoch) {
            handlePlatformException(reason + "；看图坐标返回时已不能点击");
            return;
        }
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0L, 60L))
                .build();
        boolean dispatched = dispatchGesture(gesture, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                if (epoch != actionEpoch) {
                    return;
                }
                gestureInFlight = false;
                consecutiveGestureFailures = 0;
                markProgressAndArmWatchdog();
                Diagnostics.info(AutoSwipeAccessibilityService.this,
                        "卡住后已按看图坐标点了一次，等待现有上滑流程恢复。");
                scheduleRandomSwipe();
            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                if (epoch != actionEpoch) {
                    return;
                }
                gestureInFlight = false;
                handlePlatformException(reason + "；看图点击被系统取消");
            }
        }, handler);
        if (!dispatched) {
            handlePlatformException(reason + "；无法发送看图点击");
            return;
        }
        gestureInFlight = true;
        scheduleNoProgressWatchdog(NO_PROGRESS_TIMEOUT_MS);
        Diagnostics.info(this, "看图点击已提交，正在等待系统返回结果。");
    }

    private boolean retryPlatformFromForeground(String packageName, boolean allowClear) {
        if (foregroundLaunchTried) {
            return false;
        }
        foregroundLaunchTried = true;
        String label = Platform.labelFor(packageName);
        try {
            PlatformSwitchActivity.request(this, activity -> {
                if (!isWaitingForTarget(packageName)) {
                    return;
                }
                if (!launchTargetPackage(activity, packageName, allowClear)
                        && (xhsSchemeLaunchTried || !launchXhsHomeScheme(activity, packageName))) {
                    handlePlatformException("从 BK 前台无法打开：" + label);
                }
            });
            scheduleTargetEntryTimeout(packageName);
            scheduleTargetEntryProbes();
            Diagnostics.info(this, "已请求从 BK 前台重新打开 " + label + "。");
            return true;
        } catch (ActivityNotFoundException | SecurityException exception) {
            Diagnostics.error(this, "无法打开 BK 切换界面："
                    + exception.getClass().getSimpleName() + "。");
            return false;
        }
    }

    /**
     * @param allowClear revisit launches may clear the other app's task. Accidental list-back
     *                   recovery must not: that would drop the page stack and is not a revisit.
     */
    private boolean launchTargetPackage(Context context, String packageName, boolean allowClear) {
        boolean fromService = context == this;
        Intent launch = fromService
                ? PlatformLaunchIntent.forPackage(getPackageManager(), packageName)
                : PlatformLaunchIntent.forForegroundRetry(getPackageManager(), packageName);
        if (launch == null) {
            Diagnostics.error(this, "系统未提供 " + Platform.labelFor(packageName) + " 的启动入口。");
            return false;
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        // Only revisit / DEFERRED_REOPEN_SELF clear the other app's task stack. Fresh opens and
        // advancing to the next new platform keep NEW_TASK alone. activeVideos stay in SessionRunner.
        boolean clearTask = allowClear && runner != null && runner.clearTaskOnNextLaunch();
        if (clearTask) {
            launch.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK);
        }
        try {
            context.startActivity(launch);
            Diagnostics.info(this, (fromService ? "无障碍服务" : "BK 前台") + "已请求打开 "
                    + Platform.labelFor(packageName) + "。");
            if (clearTask) {
                Diagnostics.info(this, "回头打开 " + Platform.labelFor(packageName)
                        + "：已请求清空对方页面栈（FLAG_ACTIVITY_CLEAR_TASK），已刷条数保留为 "
                        + runner.activeVideos() + "/" + runner.quota() + "。");
            }
            watchPlatformLaunch(packageName);
            return true;
        } catch (ActivityNotFoundException | SecurityException exception) {
            Diagnostics.error(this, "系统拒绝打开 " + Platform.labelFor(packageName) + "："
                    + exception.getClass().getSimpleName() + "。");
            return false;
        }
    }

    private void persistRunner() {
        if (runner != null && preferences != null) {
            SharedPreferences.Editor editor = preferences.edit();
            runner.persist(editor);
            editor.apply();
        }
    }

    // ---- Stop and cleanup --------------------------------------------------------------------

    private void stopSession(String summary, boolean normallyCompleted, boolean error) {
        if (error) {
            Diagnostics.error(this, "任务已停止：" + summary);
        } else {
            Diagnostics.info(this, summary + "。");
        }
        SessionStore.stop(preferences, summary, normallyCompleted, System.currentTimeMillis());
        teardownLocalState();
        notifications.publish(preferences, summary);
    }

    /** Clears in-memory state only; persisted state is owned by {@link SessionStore}. */
    private void teardownLocalState() {
        cancelAllTimers();
        actionEpoch++;
        analyzedContentId = "";
        pageRecoveryPending = false;
        commentPanelBackAttempts = 0;
        commentPanelWaitChecks = 0;
        pageWaitChecks = 0;
        lastPageInspection = null;
        lastPageInspectionAt = 0L;
        ModelGatewayClient.cancelActiveCalls();
        runner = null;
        targetInForeground = false;
        gestureInFlight = false;
        swipeCount = 0;
        engagementPhase = EngagementPlanner.Phase.LIKE;
        engagementBusy = false;
        lastEngagedOrdinal = -1;
        commentSurfaceTouched = false;
        requiresVerifiedCommentComposer = false;
        commentFillAttempts = 0;
        commentDismissAttempts = 0;
        platformPopupDismissAttempts = 0;
        resetSurfaceAssist();
        applyEventTypes(false);
        releaseScreenWakeLock();
    }

    // ---- Notification text -------------------------------------------------------------------

    private String progressMessage(int phaseRes) {
        return progressMessage(getString(phaseRes));
    }

    private String progressMessage(String phase) {
        if (runner == null) {
            return phase;
        }
        String platform = platformName(runner.targetPackage());
        if (runner.targetingEnabled()) {
            return getString(R.string.progress_targeting, phase, platform,
                    Math.min(runner.activeVideos(), runner.quota()), runner.quota(),
                    runner.scans(), runner.maxScans(),
                    runner.activeIndex() + 1, runner.queue().size());
        }
        return getString(R.string.progress_plain, phase, platform,
                Math.min(runner.activeVideos(), runner.quota()), runner.quota(),
                runner.activeIndex() + 1, runner.queue().size());
    }

    private String platformName(String packageName) {
        Platform platform = Platform.fromPackage(packageName);
        return platform == null ? packageName.toLowerCase(Locale.ROOT) : getString(platform.labelRes);
    }

    // ---- Screen wake lock --------------------------------------------------------------------

    private void updateScreenWakeLock() {
        boolean shouldHold = runner != null
                && SessionStore.isRunning(preferences)
                && preferences.getBoolean(SessionKeys.KEEP_SCREEN_ON, false);
        if (shouldHold) {
            acquireScreenWakeLock(runner.remainingMs(System.currentTimeMillis()));
        } else {
            releaseScreenWakeLock();
        }
    }

    @SuppressWarnings("deprecation")
    @SuppressLint("WakelockTimeout")
    private void acquireScreenWakeLock(long timeoutMs) {
        if (timeoutMs == 0L) {
            return;
        }
        if (screenWakeLock == null) {
            PowerManager powerManager = (PowerManager) getSystemService(POWER_SERVICE);
            if (powerManager == null) {
                Diagnostics.error(this, "无法保持屏幕常亮：系统电源服务不可用。");
                return;
            }
            // SCREEN_BRIGHT_WAKE_LOCK is deprecated and some vendors ignore it; the runtime page
            // tells users the option may have no effect on their device.
            screenWakeLock = powerManager.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK,
                    getPackageName() + ":screen-on-session");
            screenWakeLock.setReferenceCounted(false);
        }
        if (!screenWakeLock.isHeld()) {
            if (timeoutMs == SessionStore.UNLIMITED_TIME) {
                // The user enabled keep-screen-on for this batch. Every stop path releases it.
                screenWakeLock.acquire();
            } else {
                screenWakeLock.acquire(timeoutMs);
            }
        }
    }

    private void releaseScreenWakeLock() {
        if (screenWakeLock != null && screenWakeLock.isHeld()) {
            screenWakeLock.release();
        }
    }
}

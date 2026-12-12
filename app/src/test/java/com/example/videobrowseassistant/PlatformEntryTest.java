package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.graphics.Rect;
import android.os.Looper;
import android.os.PowerManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PlatformEntryTest {
    @Test
    @SuppressWarnings("deprecation")
    public void targetEventDoesNotConfirmEntryUntilTargetWindowIsPresent() {
        ServiceController<WindowService> controller = Robolectric.buildService(WindowService.class).create();
        WindowService service = controller.get();
        try {
            String target = Platform.REDNOTE.packageName;
            PackageInfo rednote = new PackageInfo();
            rednote.packageName = target;
            rednote.versionName = "9.00.0-test";
            rednote.setLongVersionCode(9_000_001L);
            Shadows.shadowOf(service.getPackageManager()).installPackage(rednote);
            startSession(service, target);
            service.foreground = Platform.DOUYIN.packageName;
            AccessibilityEvent event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
            try {
                event.setPackageName(target);
                service.onAccessibilityEvent(event);
                assertFalse(Diagnostics.all(service).contains("已确认 小红书 的窗口"));

                service.foreground = target;
                service.onAccessibilityEvent(event);
                assertTrue(Diagnostics.all(service).contains("已确认 小红书 的窗口"));
                assertTrue(Diagnostics.all(service).contains("本机版本 9.00.0-test (9000001) · Android API 34"));
            } finally {
                event.recycle();
            }
        } finally {
            controller.destroy();
        }
    }

    @Test
    @SuppressWarnings("deprecation")
    public void contentUpdatesDoNotRescanFeedWhileFirstSwipeIsWaiting() {
        ServiceController<WindowService> controller = Robolectric.buildService(WindowService.class).create();
        WindowService service = controller.get();
        try {
            String target = Platform.DOUYIN.packageName;
            startSession(service, target);
            service.foreground = target;
            Shadows.shadowOf(service).setCanDispatchGestures(true);
            AccessibilityEvent event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
            try {
                event.setPackageName(target);
                service.onAccessibilityEvent(event);
                int readsAfterEntry = service.rootReads;
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
                service.onAccessibilityEvent(event);
                assertEquals(readsAfterEntry, service.rootReads);

                Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(35));
                assertTrue(Diagnostics.all(service).contains("首次上滑等待已到"));
                assertEquals(1, Shadows.shadowOf(service).getGesturesDispatched().size());
            } finally {
                event.recycle();
            }
        } finally {
            controller.destroy();
        }
    }

    @Test
    public void transientMissingWindowKeepsTheExistingSwipeWait() {
        ServiceController<WindowService> controller = Robolectric.buildService(WindowService.class).create();
        WindowService service = controller.get();
        try {
            String target = Platform.DOUYIN.packageName;
            startSession(service, target);
            service.foreground = target;
            notifyWindowChange(service, target);
            Shadows.shadowOf(service).setCanDispatchGestures(true);

            service.foreground = "com.android.systemui";
            notifyWindowChange(service, service.foreground);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200L));
            service.foreground = target;
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(35));

            assertFalse(Diagnostics.all(service).contains("确认离开前台"));
            assertTrue(Diagnostics.all(service).contains("窗口短暂不可见，已重新确认"));
            assertEquals(1, Shadows.shadowOf(service).getGesturesDispatched().size());
        } finally {
            controller.destroy();
        }
    }

    @Test
    public void kuaishouWaitsForUnreadableWindowAndResumesFromThreeOfFifteen() {
        ServiceController<WindowService> controller = Robolectric.buildService(WindowService.class).create();
        WindowService service = controller.get();
        try {
            String target = Platform.KUAISHOU.packageName;
            startSession(service, target, 15, 3);
            SharedPreferences preferences = service.getSharedPreferences(SessionKeys.PREFS, Context.MODE_PRIVATE);
            preferences.edit().putString(EngagementPlan.KEY_LIKE_ORDINALS, "3").apply();
            service.foreground = target;
            notifyWindowChange(service, target);
            Shadows.shadowOf(service).setCanDispatchGestures(true);

            service.foreground = null;
            ReflectionHelpers.callInstanceMethod(service, "runEngagementStep");
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
            assertTrue(Diagnostics.all(service).contains("本条互动未能读取目标窗口，窗口恢复后继续上滑"));
            assertTrue(Diagnostics.all(service).contains("前台窗口暂不可读取，保留进度并重试"));
            assertEquals(0, Shadows.shadowOf(service).getGesturesDispatched().size());

            service.foreground = target;
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(35));
            assertTrue(Diagnostics.all(service).contains("已重新确认，保留已刷 3/15"));
            assertEquals(1, Shadows.shadowOf(service).getGesturesDispatched().size());
        } finally {
            controller.destroy();
        }
    }

    @Test
    public void missingLikeAtFourOfFiveHandsOffToSwipeWithoutAnotherEngagementScan() {
        ServiceController<WindowService> controller = Robolectric.buildService(WindowService.class).create();
        WindowService service = controller.get();
        try {
            String target = Platform.DOUYIN.packageName;
            startSession(service, target, 5, 4);
            SharedPreferences preferences = service.getSharedPreferences(SessionKeys.PREFS, Context.MODE_PRIVATE);
            preferences.edit().putString(EngagementPlan.KEY_LIKE_ORDINALS, "4")
                    .putString(EngagementPlan.KEY_FAVORITE_ORDINALS, "")
                    .putString(EngagementPlan.KEY_COMMENT_ORDINALS, "").apply();
            service.foreground = target;
            notifyWindowChange(service, target);
            Shadows.shadowOf(service).setCanDispatchGestures(true);
            int rootReadsBeforeEngagement = service.rootReads;

            ReflectionHelpers.callInstanceMethod(service, "runEngagementStep");

            assertTrue(Diagnostics.all(service).contains("抖音 计划点赞，未找到对应控件"));
            assertEquals(2, service.rootReads - rootReadsBeforeEngagement);
            assertEquals(1, Shadows.shadowOf(service).getGesturesDispatched().size());
            assertEquals(0, EngagementSession.likeCount(preferences));
        } finally {
            controller.destroy();
        }
    }

    @Test
    @SuppressWarnings("deprecation")
    public void commentSendRequiresThePreparedDraftInTheInput() {
        ServiceController<WindowService> controller = Robolectric.buildService(WindowService.class).create();
        WindowService service = controller.get();
        EngagementActions.Scan scan = new EngagementActions.Scan();
        try {
            startSession(service, Platform.DOUYIN.packageName, 5, 0);
            SharedPreferences preferences = service.getSharedPreferences(SessionKeys.PREFS, Context.MODE_PRIVATE);
            scan.editableNode = AccessibilityNodeInfo.obtain();
            scan.commentSendNode = AccessibilityNodeInfo.obtain();
            Shadows.shadowOf(scan.commentSendNode).setOnPerformActionListener(
                    (action, arguments) -> action == AccessibilityNodeInfo.ACTION_CLICK);
            String draft = "用户选定的草稿";

            scan.editableNode.setText("其他文字");
            assertFalse(performCommentSend(service, scan, draft));
            scan.editableNode.setText(draft);
            scan.editableNode.setShowingHintText(true);
            assertFalse(performCommentSend(service, scan, draft));
            assertEquals(0, EngagementSession.commentCount(preferences));

            scan.editableNode.setShowingHintText(false);
            assertTrue(performCommentSend(service, scan, draft));
            assertEquals(1, EngagementSession.commentCount(preferences));
            assertTrue(Diagnostics.all(service).contains("已提交评论发送操作，结果待核验"));
        } finally {
            scan.recycleOwned();
            controller.destroy();
        }
    }

    private boolean performCommentSend(WindowService service, EngagementActions.Scan scan, String draft) {
        return ReflectionHelpers.callInstanceMethod(service, "performEngagementStep",
                ClassParameter.from(EngagementPlanner.Step.class, EngagementPlanner.Step.CLICK_COMMENT_SEND),
                ClassParameter.from(EngagementActions.Scan.class, scan),
                ClassParameter.from(String.class, draft));
    }

    @Test
    public void persistentForegroundChangePausesWithoutDispatchingASwipe() {
        ServiceController<WindowService> controller = Robolectric.buildService(WindowService.class).create();
        WindowService service = controller.get();
        try {
            String target = Platform.DOUYIN.packageName;
            startSession(service, target);
            service.foreground = target;
            notifyWindowChange(service, target);
            Shadows.shadowOf(service).setCanDispatchGestures(true);

            service.foreground = "com.bbk.launcher2";
            notifyWindowChange(service, service.foreground);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(35));

            assertTrue(Diagnostics.all(service).contains("确认离开前台，已刷 0/2"));
            assertTrue(Diagnostics.all(service).contains("窗口切换事件来自 com.bbk.launcher2"));
            assertEquals(0, Shadows.shadowOf(service).getGesturesDispatched().size());
        } finally {
            controller.destroy();
        }
    }

    @Test
    public void serviceRejectsStoredSessionWithoutAccessibilityConsent() {
        ServiceController<WindowService> controller = Robolectric.buildService(WindowService.class).create();
        WindowService service = controller.get();
        try {
            SharedPreferences preferences = service.getSharedPreferences(SessionKeys.PREFS, Context.MODE_PRIVATE);
            preferences.edit().remove(SessionKeys.ACCESSIBILITY_CONSENT).apply();
            service.onServiceConnected();
            SessionStore.start(preferences, List.of(Platform.DOUYIN.packageName), 5,
                    System.currentTimeMillis(), ContentTargeting.Config.disabled(), "");
            service.onSessionCommand(SessionCommands.Command.SESSION_STARTED);
            assertFalse(SessionStore.isRunning(preferences));
            assertEquals(service.getString(R.string.browse_accessibility_consent_required),
                    preferences.getString(SessionKeys.SESSION_SUMMARY, ""));
        } finally {
            controller.destroy();
        }
    }

    @Test
    public void unlimitedBatchStillRunsAfterThirtyMinutesAndManualStopReleasesWakeLock() {
        assertBatchTimeLimit(false);
    }

    @Test
    public void optionalTimerStillEndsTheBatchAndReleasesWakeLock() {
        assertBatchTimeLimit(true);
    }

    private void assertBatchTimeLimit(boolean limited) {
        ServiceController<WindowService> controller = Robolectric.buildService(WindowService.class).create();
        WindowService service = controller.get();
        try {
            SharedPreferences preferences = service.getSharedPreferences(SessionKeys.PREFS, Context.MODE_PRIVATE);
            preferences.edit().putBoolean(SessionKeys.LIMIT_SESSION_TIME, limited)
                    .putBoolean(SessionKeys.KEEP_SCREEN_ON, true).apply();
            String target = Platform.DOUYIN.packageName;
            startSession(service, target);
            service.foreground = target;
            notifyWindowChange(service, target);
            preferences.edit().putBoolean(InteractionSession.KEY_COMMENT_PAUSED, true).apply();
            service.onSessionCommand(SessionCommands.Command.PAUSE_BROWSING);

            PowerManager.WakeLock wakeLock = ReflectionHelpers.getField(service, "screenWakeLock");
            assertTrue(wakeLock.isHeld());
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(31));

            assertEquals(!limited, SessionStore.isRunning(preferences));
            if (!limited) {
                assertTrue(wakeLock.isHeld());
                SessionStore.stop(preferences, "手动停止", false, System.currentTimeMillis());
                service.onSessionCommand(SessionCommands.Command.SESSION_STOPPED);
            } else {
                assertEquals(service.getString(R.string.summary_expired),
                        preferences.getString(SessionKeys.SESSION_SUMMARY, ""));
            }
            assertFalse(wakeLock.isHeld());
        } finally {
            controller.destroy();
        }
    }

    @SuppressWarnings("deprecation")
    private void notifyWindowChange(WindowService service, String packageName) {
        AccessibilityEvent event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        try {
            event.setPackageName(packageName);
            service.onAccessibilityEvent(event);
        } finally {
            event.recycle();
        }
    }

    @Test
    @SuppressWarnings("deprecation")
    public void missingRecoveryTapCallbackStillTriggersNoProgressHandling() {
        ServiceController<WindowService> controller = Robolectric.buildService(WindowService.class).create();
        WindowService service = controller.get();
        try {
            String target = Platform.DOUYIN.packageName;
            startSession(service, target);
            service.foreground = target;
            AccessibilityEvent event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
            try {
                event.setPackageName(target);
                service.onAccessibilityEvent(event);
            } finally {
                event.recycle();
            }

            Shadows.shadowOf(service).setCanDispatchGestures(true);
            ReflectionHelpers.callInstanceMethod(service, "cancelNoProgressWatchdog");
            long epoch = ReflectionHelpers.getField(service, "actionEpoch");
            ReflectionHelpers.callInstanceMethod(service, "dispatchVisionTap",
                    ClassParameter.from(float.class, 200f), ClassParameter.from(float.class, 300f),
                    ClassParameter.from(long.class, epoch), ClassParameter.from(String.class, "上滑卡住"));
            assertTrue(Diagnostics.all(service).contains("看图点击已提交"));

            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(SessionKeys.NO_PROGRESS_TIMEOUT_MS));
            assertTrue(Diagnostics.all(service).contains("仍在等待手势结果"));
        } finally {
            controller.destroy();
        }
    }

    private void startSession(WindowService service, String target) {
        startSession(service, target, 2, 0);
    }

    private void startSession(WindowService service, String target, int quota, int completed) {
        Shadows.shadowOf(service.getSystemService(PowerManager.class)).setIsInteractive(true);
        Shadows.shadowOf(service.getSystemService(KeyguardManager.class)).setKeyguardLocked(false);
        service.onServiceConnected();
        SharedPreferences preferences = service.getSharedPreferences(SessionKeys.PREFS, Context.MODE_PRIVATE);
        SessionStore.start(preferences, List.of(target), quota, System.currentTimeMillis(),
                ContentTargeting.Config.disabled(), "");
        preferences.edit().putBoolean(SessionKeys.ACCESSIBILITY_CONSENT, true)
                .putInt(SessionKeys.ACTIVE_TASK_VIDEO_COUNT, completed)
                .putInt(EngagementPlan.KEY_COMPLETED_VIDEOS, completed).apply();
        service.onSessionCommand(SessionCommands.Command.SESSION_STARTED);
    }

    @Test
    public void bilibiliGridCountsOnlyAfterDetailAndCommentsHaveBeenReadAndReturned() {
        assertListDetailReadsComments(Platform.BILIBILI, false);
    }

    @Test
    public void xiaohongshuClosesTheOpenedCommentPanelBeforeReturningToTheGrid() {
        assertListDetailReadsComments(Platform.REDNOTE, true);
    }

    @Test
    @SuppressWarnings("deprecation")
    public void versionedCommentEntryCannotSendFromAnUnidentifiedEditor() {
        ServiceController<WindowService> controller = Robolectric.buildService(WindowService.class).create();
        WindowService service = controller.get();
        String target = Platform.DOUYIN.packageName;
        AccessibilityNodeInfo root = pageNode(target, "", new Rect(0, 0, 1080, 1920));
        AccessibilityNodeInfo editor = pageNode(target, "", new Rect(10, 1580, 700, 1700));
        AccessibilityNodeInfo send = pageNode(target, "发送", new Rect(890, 1580, 1050, 1700));
        int[] sent = {0};
        try {
            startSession(service, target, 5, 0);
            SharedPreferences preferences = service.getSharedPreferences(SessionKeys.PREFS, Context.MODE_PRIVATE);
            preferences.edit().putString(EngagementPlan.KEY_COMMENT_ORDINALS, "0")
                    .putBoolean(EngagementSession.KEY_AUTO_COMMENT_ENABLED, true).apply();
            editor.setEditable(true);
            editor.setText(EngagementSession.resolveCommentDraft(preferences, System.currentTimeMillis(), 0));
            addClick(send, () -> sent[0]++);
            Shadows.shadowOf(root).addChild(editor);
            Shadows.shadowOf(root).addChild(send);
            service.foreground = target;
            service.page = root;
            notifyWindowChange(service, target);
            ReflectionHelpers.setField(service, "engagementPhase", EngagementPlanner.Phase.COMMENT_SEND);
            ReflectionHelpers.setField(service, "requiresVerifiedCommentComposer", true);
            ReflectionHelpers.callInstanceMethod(service, "runEngagementStep");

            assertEquals(0, sent[0]);
            assertEquals(0, EngagementSession.commentCount(preferences));
            assertTrue(Diagnostics.all(service).contains("尚未识别到明确的评论区，跳过发送"));
        } finally {
            controller.destroy();
            for (AccessibilityNodeInfo node : List.of(root, editor, send)) {
                ContentScanner.recycle(node);
            }
        }
    }

    @Test
    @SuppressWarnings("deprecation")
    public void incompleteKuaishouScanRetriesTheSameCommentBeforeSwiping() {
        ServiceController<WindowService> controller = Robolectric.buildService(WindowService.class).create();
        WindowService service = controller.get();
        String target = Platform.KUAISHOU.packageName;
        Rect viewport = new Rect(0, 0, 1080, 1920);
        AccessibilityNodeInfo crowded = pageNode(target, "", viewport);
        AccessibilityNodeInfo complete = pageNode(target, "", viewport);
        AccessibilityNodeInfo comment = pageNode(target, "查看评论", new Rect(880, 1050, 1050, 1190));
        List<AccessibilityNodeInfo> nodes = new ArrayList<>(List.of(crowded, complete, comment));
        int[] openings = {0};
        try {
            startSession(service, target, 5, 0);
            SharedPreferences preferences = service.getSharedPreferences(SessionKeys.PREFS, Context.MODE_PRIVATE);
            preferences.edit().putString(EngagementPlan.KEY_COMMENT_ORDINALS, "0")
                    .putBoolean(EngagementSession.KEY_AUTO_COMMENT_ENABLED, true)
                    .putBoolean(EngagementSession.KEY_AUTO_LIKE_ENABLED, false)
                    .putBoolean(EngagementSession.KEY_AUTO_FAVORITE_ENABLED, false).apply();
            addClick(comment, () -> openings[0]++);
            Shadows.shadowOf(crowded).addChild(comment);
            Shadows.shadowOf(complete).addChild(comment);
            for (int index = 0; index < PageStructure.MAX_NODES; index++) {
                AccessibilityNodeInfo child = AccessibilityNodeInfo.obtain();
                Shadows.shadowOf(crowded).addChild(child);
                nodes.add(child);
            }
            service.foreground = target;
            service.page = crowded;
            notifyWindowChange(service, target);
            Shadows.shadowOf(service).setCanDispatchGestures(true);
            ReflectionHelpers.callInstanceMethod(service, "runEngagementStep");

            assertEquals(0, openings[0]);
            assertEquals(0, Shadows.shadowOf(service).getGesturesDispatched().size());
            assertTrue(Diagnostics.all(service).contains("停在当前视频重新读取 1/2"));

            service.page = complete;
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
            assertEquals(1, openings[0]);
            assertEquals(0, Shadows.shadowOf(service).getGesturesDispatched().size());
        } finally {
            controller.destroy();
            for (AccessibilityNodeInfo node : nodes) {
                ContentScanner.recycle(node);
            }
        }
    }

    @Test
    public void unrecognizedXiaohongshuPageDoesNotFallThroughToCountedSwipes() {
        ServiceController<WindowService> controller = Robolectric.buildService(WindowService.class).create();
        WindowService service = controller.get();
        try {
            String target = Platform.REDNOTE.packageName;
            startSession(service, target);
            service.foreground = target;
            notifyWindowChange(service, target);
            Shadows.shadowOf(service).setCanDispatchGestures(true);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));

            assertTrue(Diagnostics.all(service).contains("未识别到列表卡片或可浏览的全屏播放页"));
            assertEquals(0, Shadows.shadowOf(service).getGesturesDispatched().size());
            assertFalse(Diagnostics.all(service).contains("本条计入已刷"));
        } finally {
            controller.destroy();
        }
    }

    @SuppressWarnings("deprecation")
    private void assertListDetailReadsComments(Platform platform, boolean separatePanel) {
        ServiceController<WindowService> controller = Robolectric.buildService(WindowService.class).create();
        WindowService service = controller.get();
        String target = platform.packageName;
        AccessibilityNodeInfo grid = pageNode(target, "", new Rect(0, 0, 1080, 1920));
        AccessibilityNodeInfo detail = pageNode(target, "", new Rect(0, 0, 1080, 1920));
        AccessibilityNodeInfo panel = pageNode(target, "", new Rect(0, 0, 1080, 1920));
        AccessibilityNodeInfo first = pageNode(target, "打开第一条视频", new Rect(20, 220, 520, 490));
        AccessibilityNodeInfo second = pageNode(target, "打开第二条视频", new Rect(560, 220, 1060, 490));
        AccessibilityNodeInfo back = pageNode(target, "返回", new Rect(10, 30, 100, 120));
        AccessibilityNodeInfo commentEntry = pageNode(target, "评论 12", new Rect(20, 1500, 150, 1670));
        AccessibilityNodeInfo close = pageNode(target, "关闭评论", new Rect(900, 900, 1060, 950));
        AccessibilityNodeInfo heading = pageNode(target, "全部评论（12）", new Rect(5, 900, 400, 950));
        AccessibilityNodeInfo comments = pageNode(target, "", new Rect(0, 950, 1080, 1800));
        int[] scrolls = {0};
        try {
            addClick(first, () -> service.page = detail);
            addClick(second, () -> service.page = detail);
            addClick(back, () -> service.page = grid);
            comments.setScrollable(true);
            comments.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            Shadows.shadowOf(comments).setOnPerformActionListener((action, args) -> {
                if (action != AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
                    return false;
                }
                scrolls[0]++;
                return true;
            });
            Shadows.shadowOf(grid).addChild(first);
            Shadows.shadowOf(grid).addChild(second);
            Shadows.shadowOf(detail).addChild(back);
            AccessibilityNodeInfo commentsPage = separatePanel ? panel : detail;
            Shadows.shadowOf(commentsPage).addChild(heading);
            Shadows.shadowOf(commentsPage).addChild(comments);
            if (separatePanel) {
                addClick(commentEntry, () -> service.page = panel);
                addClick(close, () -> service.page = detail);
                Shadows.shadowOf(detail).addChild(commentEntry);
                Shadows.shadowOf(panel).addChild(close);
            }
            startSession(service, target);
            service.foreground = target;
            service.page = grid;
            notifyWindowChange(service, target);

            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
            assertTrue(Diagnostics.all(service).contains("已确认进入列表详情"));
            assertEquals(1, scrolls[0]);
            assertFalse(Diagnostics.all(service).contains("本条计入已刷"));

            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30));
            assertTrue(Diagnostics.all(service).contains("已从列表详情返回，本条计入已刷 1/2"));
            if (separatePanel) {
                assertTrue(Diagnostics.all(service).contains("已请求关闭评论区"));
            }
            assertFalse(Diagnostics.all(service).contains("上滑手势已完成"));
        } finally {
            controller.destroy();
            for (AccessibilityNodeInfo node : List.of(grid, detail, panel,
                    first, second, back, heading, comments, commentEntry, close)) {
                ContentScanner.recycle(node);
            }
        }
    }

    @SuppressWarnings("deprecation")
    private static AccessibilityNodeInfo pageNode(String target, String label, Rect bounds) {
        AccessibilityNodeInfo node = AccessibilityNodeInfo.obtain();
        node.setPackageName(target);
        node.setContentDescription(label);
        node.setBoundsInScreen(bounds);
        node.setVisibleToUser(true);
        node.setEnabled(true);
        return node;
    }

    private static void addClick(AccessibilityNodeInfo node, Runnable submit) {
        node.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
        Shadows.shadowOf(node).setOnPerformActionListener((action, args) -> {
            if (action != AccessibilityNodeInfo.ACTION_CLICK) {
                return false;
            }
            submit.run();
            return true;
        });
    }

    public static class WindowService extends AutoSwipeAccessibilityService {
        private String foreground;
        private int rootReads;
        private AccessibilityNodeInfo page;

        @Override
        @SuppressWarnings("deprecation")
        public AccessibilityNodeInfo getRootInActiveWindow() {
            rootReads++;
            if (page != null) {
                return AccessibilityNodeInfo.obtain(page);
            }
            AccessibilityNodeInfo root = AccessibilityNodeInfo.obtain();
            root.setPackageName(foreground);
            root.setBoundsInScreen(new Rect(0, 0, 1080, 1920));
            return root;
        }

        @Override
        public List<AccessibilityWindowInfo> getWindows() {
            return Collections.emptyList();
        }
    }
}

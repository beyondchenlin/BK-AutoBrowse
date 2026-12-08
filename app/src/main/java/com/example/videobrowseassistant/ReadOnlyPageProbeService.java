package com.example.videobrowseassistant;

import android.accessibilityservice.AccessibilityService;
import android.annotation.TargetApi;
import android.annotation.SuppressLint;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.PowerManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.List;

/** A one-shot diagnostics service. It never dispatches gestures or invokes node actions. */
public final class ReadOnlyPageProbeService extends AccessibilityService {
    static final PageProbeState STATE = new PageProbeState();
    private boolean screenReceiverRegistered;
    private final ExecutorService screenshotWorker = Executors.newSingleThreadExecutor(
            runnable -> new Thread(runnable, "bk-page-screenshot"));
    private final BroadcastReceiver screenOffReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                STATE.clear();
            }
        }
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        android.util.Log.i("BKReadOnlyProbe", "onServiceConnected pid=" + android.os.Process.myPid());
        List<String> packages = new ArrayList<>();
        for (Platform platform : PreviewPlatformPolicy.researchPlatforms()) {
            packages.add(platform.packageName);
        }
        packages.add(getPackageName());
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) {
            STATE.disconnect();
            return;
        }
        info.packageNames = packages.toArray(new String[0]);
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                | AccessibilityEvent.TYPE_WINDOWS_CHANGED;
        setServiceInfo(info);
        if (ensureScreenReceiver()) {
            STATE.connect();
            android.util.Log.i("BKReadOnlyProbe", "state connected");
        } else {
            STATE.disconnect();
        }
    }

    private boolean ensureScreenReceiver() {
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
            android.util.Log.e("BKReadOnlyProbe", "screen-off receiver registration failed", unavailable);
            return false;
        }
    }

    private void releaseScreenReceiver() {
        if (screenReceiverRegistered) {
            unregisterReceiver(screenOffReceiver);
            screenReceiverRegistered = false;
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null) {
            return;
        }
        int eventType = event.getEventType();
        String eventPackage = event.getPackageName().toString();
        if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                || eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            PageProbeState.ScreenshotRequest screenshot = STATE.takeScreenshot(
                    eventPackage, SystemClock.elapsedRealtime());
            if (screenshot != null) {
                captureScreenshot(screenshot);
            }
        }
        if (eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            return;
        }
        String eventClass = event.getClassName() == null ? "" : event.getClassName().toString();
        PageProbeState.Request request = STATE.take(eventPackage, eventClass,
                SystemClock.elapsedRealtime());
        if (request == null) {
            return;
        }
        PageStructure sample = null;
        try {
            sample = capture(request, event.getWindowId());
        } catch (RuntimeException ignored) {
            // A stale or inaccessible window is a rejected sample, never a retry.
        } finally {
            STATE.finish(request, sample, SystemClock.elapsedRealtime());
        }
    }

    private void captureScreenshot(PageProbeState.ScreenshotRequest request) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            STATE.finishScreenshot(request, null, "当前安卓版本不支持无障碍截图。",
                    SystemClock.elapsedRealtime());
            return;
        }
        PowerManager power = getSystemService(PowerManager.class);
        KeyguardManager keyguard = getSystemService(KeyguardManager.class);
        if (power == null || !power.isInteractive() || keyguard == null || keyguard.isKeyguardLocked()) {
            STATE.finishScreenshot(request, null, "屏幕关闭或处于锁定状态。",
                    SystemClock.elapsedRealtime());
            return;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            STATE.finishScreenshot(request, null, "无法读取当前活动窗口。",
                    SystemClock.elapsedRealtime());
            return;
        }
        AccessibilityWindowInfo window = null;
        try {
            if (!request.target.contentEquals(root.getPackageName() == null ? "" : root.getPackageName())
                    || !root.isVisibleToUser()) {
                STATE.finishScreenshot(request, null, "当前前台应用与所选应用不一致。",
                        SystemClock.elapsedRealtime());
                return;
            }
            window = root.getWindow();
            if (window == null || window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION
                    || !window.isActive() || !window.isFocused()) {
                STATE.finishScreenshot(request, null, "当前窗口不是所选应用的活动窗口。",
                        SystemClock.elapsedRealtime());
                return;
            }
        } finally {
            if (window != null) {
                recycleWindow(window);
            }
            ContentScanner.recycle(root);
        }
        try {
            java.util.concurrent.Executor mainExecutor =
                    command -> new Handler(Looper.getMainLooper()).post(command);
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, new TakeScreenshotCallback() {
                @Override
                public void onSuccess(ScreenshotResult result) {
                    HardwareBuffer buffer = result == null ? null : result.getHardwareBuffer();
                    if (buffer == null) {
                        STATE.finishScreenshot(request, null, "系统没有返回截图数据。",
                                SystemClock.elapsedRealtime());
                        return;
                    }
                    try {
                        screenshotWorker.execute(() -> encodeScreenshot(request, result, buffer));
                    } catch (RuntimeException unavailable) {
                        buffer.close();
                        STATE.finishScreenshot(request, null, "截图处理线程不可用。",
                                SystemClock.elapsedRealtime());
                    }
                }

                @Override
                public void onFailure(int errorCode) {
                    STATE.finishScreenshot(request, null, "系统截图失败，错误代码：" + errorCode,
                            SystemClock.elapsedRealtime());
                }
            });
        } catch (RuntimeException unavailable) {
            STATE.finishScreenshot(request, null, "系统拒绝当前截图请求。",
                    SystemClock.elapsedRealtime());
        }
    }

    // Called only after captureScreenshot checks SDK_INT >= R.
    @SuppressLint("UseRequiresApi")
    @TargetApi(Build.VERSION_CODES.R)
    private void encodeScreenshot(PageProbeState.ScreenshotRequest request,
                                  ScreenshotResult result, HardwareBuffer buffer) {
        byte[] jpeg = null;
        String error = "";
        try {
            Bitmap hardware = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
            if (hardware == null) {
                throw new IllegalStateException("无法读取系统截图缓冲区。");
            }
            Bitmap bitmap = hardware.copy(Bitmap.Config.ARGB_8888, false);
            hardware.recycle();
            if (bitmap == null) {
                throw new IllegalStateException("无法转换截图格式。");
            }
            int maxWidth = 1280;
            if (bitmap.getWidth() > maxWidth) {
                int height = Math.max(1, Math.round(bitmap.getHeight()
                        * (maxWidth / (float) bitmap.getWidth())));
                Bitmap scaled = Bitmap.createScaledBitmap(bitmap, maxWidth, height, true);
                bitmap.recycle();
                bitmap = scaled;
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            try {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 82, output)) {
                    throw new IllegalStateException("截图压缩失败。");
                }
                jpeg = output.toByteArray();
            } finally {
                bitmap.recycle();
            }
            if (jpeg.length > PageProbeState.MAX_SCREENSHOT_BYTES) {
                jpeg = null;
                throw new IllegalStateException("截图超过本地临时容量限制。");
            }
        } catch (RuntimeException failure) {
            error = failure.getMessage() == null ? "截图处理失败。" : failure.getMessage();
        } finally {
            buffer.close();
        }
        STATE.finishScreenshot(request, jpeg, error, SystemClock.elapsedRealtime());
    }

    @SuppressWarnings("deprecation")
    private PageStructure capture(PageProbeState.Request request, int eventWindowId) {
        PowerManager power = getSystemService(PowerManager.class);
        KeyguardManager keyguard = getSystemService(KeyguardManager.class);
        if (power == null || !power.isInteractive() || keyguard == null || keyguard.isKeyguardLocked()) {
            return null;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            return null;
        }
        AccessibilityWindowInfo window = null;
        try {
            if (!request.target.contentEquals(root.getPackageName() == null ? "" : root.getPackageName())
                    || root.getWindowId() != eventWindowId || !root.isVisibleToUser()) {
                return null;
            }
            window = root.getWindow();
            if (window == null || window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION
                    || !window.isActive() || !window.isFocused()) {
                return null;
            }
            PageStructure.Builder builder = new PageStructure.Builder();
            if (!walk(root, 0, request.target, builder)) {
                return null;
            }
            // Structural safety pass precedes the action-label pass. Never read editable fields
            // or arbitrary page/body text. No raw action strings are retained or exported.
            if (builder.mayReadActionDescriptions()) {
                inspectActionDescriptions(root, 0, request.target, builder, new int[]{0});
            }
            if (!power.isInteractive() || keyguard.isKeyguardLocked()) {
                return null;
            }
            return builder.build(request.target, versionOf(request.target), request.synthetic);
        } finally {
            if (window != null) {
                recycleWindow(window);
            }
            ContentScanner.recycle(root);
        }
    }

    @SuppressWarnings("deprecation")
    private static void recycleWindow(AccessibilityWindowInfo window) {
        if (window != null) {
            window.recycle();
        }
    }

    @SuppressWarnings("deprecation")
    private static boolean walk(AccessibilityNodeInfo node, int depth, String target,
                                PageStructure.Builder builder) {
        if (!builder.canVisit(depth)) {
            return true;
        }
        if (!node.isVisibleToUser()) {
            return true;
        }
        if (node.getPackageName() == null || !target.contentEquals(node.getPackageName())) {
            builder.incomplete();
            return true;
        }
        if (node.isPassword()) {
            return false;
        }
        int children = node.getChildCount();
        builder.add(node.getClassName(), depth, children, node.isEditable(), node.isScrollable());
        for (int i = 0; i < Math.min(children, PageStructure.MAX_CHILDREN); i++) {
            if (!builder.canVisit(depth + 1)) {
                break;
            }
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) {
                builder.incomplete();
                continue;
            }
            try {
                if (!walk(child, depth + 1, target, builder)) {
                    return false;
                }
            } finally {
                ContentScanner.recycle(child);
            }
        }
        return true;
    }

    @SuppressWarnings("deprecation")
    private static void inspectActionDescriptions(AccessibilityNodeInfo node, int depth,
                                                  String target, PageStructure.Builder builder, int[] visited) {
        if (depth > PageStructure.MAX_DEPTH || ++visited[0] > PageStructure.MAX_NODES) {
            builder.incomplete();
            return;
        }
        if (!node.isVisibleToUser()) {
            return;
        }
        if (node.getPackageName() == null || !target.contentEquals(node.getPackageName())
                || node.isEditable() || node.isPassword()) {
            builder.blockNonVideo();
            return;
        }
        // Only short semantic labels on accessible controls. No getText(), no caption scraping.
        if (node.isClickable() || node.isCheckable()) {
            CharSequence description = node.getContentDescription();
            CharSequence state = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? node.getStateDescription() : null;
            builder.observeControl(description, state);
        }
        int children = node.getChildCount();
        if (children > PageStructure.MAX_CHILDREN) {
            builder.incomplete();
            return;
        }
        for (int i = 0; i < children; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) {
                builder.incomplete();
                continue;
            }
            try {
                inspectActionDescriptions(child, depth + 1, target, builder, visited);
            } finally {
                ContentScanner.recycle(child);
            }
        }
    }

    @SuppressWarnings("deprecation")
    private String versionOf(String target) {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(target, 0);
            long code = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? info.getLongVersionCode() : info.versionCode;
            String name = info.versionName == null ? "" : info.versionName.trim();
            String version = name + " (" + code + ")";
            return version.length() <= 80 ? version : "";
        } catch (PackageManager.NameNotFoundException exception) {
            return "";
        }
    }

    @Override
    public void onInterrupt() {
        android.util.Log.w("BKReadOnlyProbe", "onInterrupt pid=" + android.os.Process.myPid());
        STATE.clear();
    }

    @Override
    public boolean onUnbind(Intent intent) {
        android.util.Log.w("BKReadOnlyProbe", "onUnbind pid=" + android.os.Process.myPid());
        STATE.disconnect();
        releaseScreenReceiver();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        android.util.Log.w("BKReadOnlyProbe", "onDestroy pid=" + android.os.Process.myPid());
        STATE.disconnect();
        releaseScreenReceiver();
        screenshotWorker.shutdownNow();
        super.onDestroy();
    }
}

package com.example.videobrowseassistant;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.List;

/** A one-shot diagnostics service. It never dispatches gestures or invokes node actions. */
public final class ReadOnlyPageProbeService extends AccessibilityService {
    static final PageProbeState STATE = new PageProbeState();
    private boolean screenReceiverRegistered;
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
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
        setServiceInfo(info);
        if (ensureScreenReceiver()) {
            STATE.connect();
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
        if (event == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                || event.getPackageName() == null) {
            return;
        }
        String eventClass = event.getClassName() == null ? "" : event.getClassName().toString();
        PageProbeState.Request request = STATE.take(event.getPackageName().toString(), eventClass,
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
                window.recycle();
            }
            root.recycle();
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
                child.recycle();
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
                child.recycle();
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
        STATE.clear();
    }

    @Override
    public boolean onUnbind(Intent intent) {
        STATE.disconnect();
        releaseScreenReceiver();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        STATE.disconnect();
        releaseScreenReceiver();
        super.onDestroy();
    }
}

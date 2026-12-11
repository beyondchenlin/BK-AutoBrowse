package com.example.videobrowseassistant;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.SharedPreferences;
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
            Shadows.shadowOf(service.getSystemService(PowerManager.class)).setIsInteractive(true);
            Shadows.shadowOf(service.getSystemService(KeyguardManager.class)).setKeyguardLocked(false);
            service.onServiceConnected();
            SharedPreferences preferences = service.getSharedPreferences(SessionKeys.PREFS, Context.MODE_PRIVATE);
            String target = Platform.REDNOTE.packageName;
            SessionStore.start(preferences, List.of(target), 2, System.currentTimeMillis(),
                    ContentTargeting.Config.disabled(), "");
            service.onSessionCommand(SessionCommands.Command.SESSION_STARTED);
            service.foreground = Platform.DOUYIN.packageName;
            AccessibilityEvent event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
            try {
                event.setPackageName(target);
                service.onAccessibilityEvent(event);
                assertFalse(Diagnostics.all(service).contains("已确认 小红书 的窗口"));

                service.foreground = target;
                service.onAccessibilityEvent(event);
                assertTrue(Diagnostics.all(service).contains("已确认 小红书 的窗口"));
            } finally {
                event.recycle();
            }
        } finally {
            controller.destroy();
        }
    }

    public static class WindowService extends AutoSwipeAccessibilityService {
        private String foreground;

        @Override
        @SuppressWarnings("deprecation")
        public AccessibilityNodeInfo getRootInActiveWindow() {
            AccessibilityNodeInfo root = AccessibilityNodeInfo.obtain();
            root.setPackageName(foreground);
            return root;
        }

        @Override
        public List<AccessibilityWindowInfo> getWindows() {
            return Collections.emptyList();
        }
    }
}

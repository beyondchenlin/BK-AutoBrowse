package com.example.videobrowseassistant;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;

/** Shared system-bar contract. Backgrounds extend, touchable content stays inside safe bounds. */
final class SystemBarLayout {
    private SystemBarLayout() {
    }

    @SuppressWarnings("deprecation")
    static void install(Activity activity, View root, View header, View bottom) {
        Window window = activity.getWindow();
        window.getDecorView(); // Initialize decor before obtaining its inset controller.
        boolean light = (activity.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_YES;
        int surface = activity.getColor(R.color.surface);
        int navigation = activity.getColor(bottom == null ? R.color.surface : R.color.card);
        root.setBackgroundColor(surface);
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
                | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Our own backgrounds provide contrast; prevent an additional gray system scrim.
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false);
            if (Build.VERSION.SDK_INT < 35) {
                window.setStatusBarColor(Color.TRANSPARENT);
                window.setNavigationBarColor(Color.TRANSPARENT);
            }
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(light ? mask : 0, mask);
            }
            if (bottom != null) {
                bottom.setBackgroundColor(navigation);
            }
            installInsets(root, header, bottom);
        } else {
            // Older Android uses fitted native system bars with identical adjacent colors.
            window.setStatusBarColor(surface);
            window.setNavigationBarColor(navigation);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                window.setNavigationBarDividerColor(navigation);
            }
            int flags = window.getDecorView().getSystemUiVisibility();
            int mask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            window.getDecorView().setSystemUiVisibility(light ? flags | mask : flags & ~mask);
        }
    }

    private static void installInsets(View root, View header, View bottom) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return;
        }
        int[] rootPadding = padding(root);
        int[] headerPadding = padding(header);
        int[] bottomPadding = padding(bottom);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            Insets keyboard = insets.getInsets(WindowInsets.Type.ime());
            int lower = Math.max(safe.bottom, keyboard.bottom);
            root.setPadding(rootPadding[0] + safe.left,
                    rootPadding[1] + (header == root ? safe.top : 0),
                    rootPadding[2] + safe.right,
                    rootPadding[3] + (bottom == null ? lower : Math.max(0, lower - safe.bottom)));
            if (header != root) {
                header.setPadding(headerPadding[0], headerPadding[1] + safe.top,
                        headerPadding[2], headerPadding[3]);
            }
            if (bottom != null) {
                bottom.setPadding(bottomPadding[0], bottomPadding[1],
                        bottomPadding[2], bottomPadding[3] + safe.bottom);
            }
            return WindowInsets.CONSUMED;
        });
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View view) {
                view.requestApplyInsets();
            }

            @Override
            public void onViewDetachedFromWindow(View view) {
                // No persistent listener or external resource.
            }
        });
        root.requestApplyInsets();
    }

    private static int[] padding(View view) {
        return view == null ? new int[4] : new int[]{view.getPaddingLeft(), view.getPaddingTop(),
                view.getPaddingRight(), view.getPaddingBottom()};
    }
}

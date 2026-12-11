package com.example.videobrowseassistant;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;

import java.util.function.Consumer;

/** Retries a session launch once BK itself has a focused window. All calls run on the main thread. */
public final class PlatformSwitchActivity extends Activity {
    private static final String EXTRA_REQUEST = "platform_switch_request";
    private static long requestId;
    private static Consumer<Activity> pendingLaunch;

    static void request(Context context, Consumer<Activity> launch) {
        Intent intent = new Intent(context, PlatformSwitchActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra(EXTRA_REQUEST, ++requestId);
        pendingLaunch = launch;
        try {
            context.startActivity(intent);
        } catch (RuntimeException failure) {
            cancel();
            throw failure;
        }
    }

    static void cancel() {
        pendingLaunch = null;
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus || isFinishing()) {
            return;
        }
        Consumer<Activity> launch = pendingLaunch;
        if (getIntent().getLongExtra(EXTRA_REQUEST, -1L) == requestId && launch != null) {
            cancel();
            try {
                launch.accept(this);
            } finally {
                finish();
            }
        } else {
            finish();
        }
    }
}

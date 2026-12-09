package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.IntentFilter;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Looper;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowPackageManager;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Collections;

/**
 * Framework-level checks that need real Android classes. Pinned to SDK 34 because the
 * Robolectric release in use does not yet ship an SDK 36 runtime.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MainActivityRobolectricTest {
    @Test
    @SuppressWarnings("deprecation")
    public void subPagesReturnToTheOverviewOnBack() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        assertEquals(MainActivity.Page.HOME, activity.currentPage());
        activity.navigateTo(MainActivity.Page.TASK);
        assertEquals(MainActivity.Page.TASK, activity.currentPage());
        activity.onBackPressed();
        assertEquals(MainActivity.Page.HOME, activity.currentPage());
        assertFalse(activity.isFinishing());
    }

    @Test
    public void homeShowsPermissionAndConfigurationWithoutPretendingToStart() {
        ReadOnlyPageProbeService.STATE.disconnect();
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        android.widget.Button permission = activity.findViewById(R.id.home_permission);
        assertTrue(permission.isShown());
        assertEquals(activity.getString(R.string.probe_enable), permission.getText().toString());
        permission.performClick();
        android.app.AlertDialog dialog =
                org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(dialog.isShowing());
        dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).performClick();
        android.widget.Button entry = activity.findViewById(R.id.home_entry);
        assertEquals(activity.getString(R.string.clean_browse_start), entry.getText().toString());
        entry.performClick();
        assertEquals(MainActivity.Page.TASK, activity.currentPage());
        assertFalse(activity.findViewById(R.id.plan_start).isShown());
        assertTrue(activity.findViewById(R.id.plan_manual_open).isShown());
        assertFalse(activity.findViewById(R.id.plan_manual_open).isEnabled());
        assertFalse(SessionStore.isRunning(activity.preferences()));
    }

    @Test
    public void manualReviewUsesSavedPlanAndNeverCountsExternalVideoViews() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        ShadowPackageManager packages = Shadows.shadowOf(activity.getPackageManager());
        ComponentName component = new ComponentName(Platform.DOUYIN.packageName,
                Platform.DOUYIN.packageName + ".TestActivity");
        packages.addActivityIfNotPresent(component);
        IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
        filter.addCategory(Intent.CATEGORY_LAUNCHER);
        filter.addCategory(Intent.CATEGORY_DEFAULT);
        packages.addIntentFilterForActivity(component, filter);

        activity.navigateTo(MainActivity.Page.TASK);
        ((android.widget.CheckBox) activity.findViewById(R.id.plan_douyin)).setChecked(true);
        activity.findViewById(R.id.plan_save).performClick();
        assertTrue(activity.findViewById(R.id.plan_manual_open).isEnabled());
        activity.findViewById(R.id.plan_manual_open).performClick();
        assertTrue(activity.guidedReviewInProgress());
        assertTrue(activity.findViewById(R.id.guided_review_card).isShown());
        assertFalse(SessionStore.isRunning(activity.preferences()));
        assertFalse(activity.findViewById(R.id.plan_save).isShown());

        activity.findViewById(R.id.guided_pause).performClick();
        assertFalse(activity.findViewById(R.id.guided_open).isEnabled());
        assertFalse(activity.findViewById(R.id.guided_complete).isEnabled());
        activity.findViewById(R.id.guided_pause).performClick();
        assertTrue(activity.findViewById(R.id.guided_complete).isEnabled());

        activity.findViewById(R.id.guided_complete).performClick();
        ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_NEGATIVE)
                .performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(activity.guidedReviewInProgress());
        activity.findViewById(R.id.guided_complete).performClick();
        ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE)
                .performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertFalse(activity.guidedReviewInProgress());
        assertTrue(activity.findViewById(R.id.plan_save).isShown());
        assertEquals(0, TaskStatsStore.snapshot(activity.preferences()).completedVideoTasks);
        assertFalse(SessionStore.isRunning(activity.preferences()));
    }

    @Test
    public void startingWithoutTheAccessibilityServiceDoesNotCreateASession() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        activity.performPrimaryAction();
        assertFalse(SessionStore.isRunning(activity.preferences()));
    }

    @Test
    public void notificationStopClearsAPersistedSession() {
        Context context = RuntimeEnvironment.getApplication();
        SharedPreferences preferences = context.getSharedPreferences(SessionKeys.PREFS,
                Context.MODE_PRIVATE);
        SessionStore.start(preferences, Collections.singletonList("tv.danmaku.bili"), 2,
                System.currentTimeMillis(), ContentTargeting.Config.disabled(), "");
        assertTrue(SessionStore.isRunning(preferences));

        new SessionCommandReceiver().onReceive(context,
                new Intent(context, SessionCommandReceiver.class)
                        .setAction(SessionCommandReceiver.ACTION_STOP));

        assertFalse(SessionStore.isRunning(preferences));
        assertEquals(context.getString(R.string.summary_stopped_from_notification),
                preferences.getString(SessionKeys.SESSION_SUMMARY, ""));
    }
}

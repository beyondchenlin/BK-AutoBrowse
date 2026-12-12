package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.IntentFilter;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Looper;
import android.provider.Settings;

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
    public void homeNoLongerShowsUsageStepsAndSettingsOptionOpensThem() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        android.widget.Button permission = activity.findViewById(R.id.home_permission);
        android.widget.Button entry = activity.findViewById(R.id.home_entry);
        android.widget.Button configure = activity.findViewById(R.id.home_configure);
        assertFalse(permission.isShown());
        assertFalse(configure.isShown());
        assertFalse(entry.isShown());

        activity.navigateTo(MainActivity.Page.RUNTIME);
        android.widget.Button usage = activity.findViewById(R.id.settings_usage);
        assertTrue(usage.isShown());
        assertEquals(activity.getString(R.string.workflow_title), usage.getText().toString());
        usage.performClick();
        assertEquals(MainActivity.Page.GUIDE, activity.currentPage());
        assertTrue(permission.isShown());
        assertTrue(configure.isShown());
        assertTrue(entry.isShown());
        assertFalse(activity.findViewById(R.id.settings_usage).isShown());

        assertEquals(activity.getString(R.string.primary_enable_service), permission.getText().toString());
        permission.performClick();
        AlertDialog disclosure = ShadowAlertDialog.getLatestAlertDialog();
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        disclosure.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertFalse(activity.preferences().getBoolean(SessionKeys.ACCESSIBILITY_CONSENT, false));
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        permission.performClick();
        ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(activity.preferences().getBoolean(SessionKeys.ACCESSIBILITY_CONSENT, false));
        Intent next = Shadows.shadowOf(activity).getNextStartedActivity();
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, next.getAction());

        configure.performClick();
        assertEquals(MainActivity.Page.TASK, activity.currentPage());

        activity.navigateTo(MainActivity.Page.GUIDE);
        assertEquals(activity.getString(R.string.clean_browse_start), entry.getText().toString());
        entry.performClick();
        assertEquals(MainActivity.Page.TASK, activity.currentPage());
        assertTrue(activity.findViewById(R.id.plan_start).isShown());
        assertFalse(activity.findViewById(R.id.plan_start).isEnabled());
        assertTrue(activity.findViewById(R.id.plan_manual_open).isShown());
        assertFalse(activity.findViewById(R.id.plan_manual_open).isEnabled());
        assertFalse(SessionStore.isRunning(activity.preferences()));
    }

    @Test
    @SuppressWarnings("deprecation")
    public void usageStepsPageReturnsToSettingsOnBack() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        activity.navigateTo(MainActivity.Page.RUNTIME);
        activity.findViewById(R.id.settings_usage).performClick();
        assertEquals(MainActivity.Page.GUIDE, activity.currentPage());
        activity.onBackPressed();
        assertEquals(MainActivity.Page.RUNTIME, activity.currentPage());
        activity.onBackPressed();
        assertEquals(MainActivity.Page.HOME, activity.currentPage());
        assertFalse(activity.isFinishing());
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

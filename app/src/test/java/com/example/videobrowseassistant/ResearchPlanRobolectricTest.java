package com.example.videobrowseassistant;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Looper;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.NumberPicker;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ResearchPlanRobolectricTest {
    @Test
    public void editorSavesIndependentPlanAndDoesNotStartSession() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        activity.navigateTo(MainActivity.Page.TASK);
        ((CheckBox) activity.findViewById(R.id.plan_douyin)).setChecked(true);
        ((CheckBox) activity.findViewById(R.id.plan_bilibili)).setChecked(true);
        activity.findViewById(R.id.quota_douyin).performClick();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        ((NumberPicker) dialog.findViewById(R.id.plan_quota_picker)).setValue(9);
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        ((EditText) activity.findViewById(R.id.plan_terms)).setText("camera");
        assertEquals(0, ResearchPlan.load(activity.preferences()).total());
        activity.findViewById(R.id.plan_save).performClick();
        assertEquals(MainActivity.Page.TASK, activity.currentPage());
        ResearchPlan saved = ResearchPlan.load(activity.preferences());
        assertEquals(14, saved.total());
        assertEquals(9, saved.quota(Platform.DOUYIN.packageName));
        assertEquals(5, saved.quota(Platform.BILIBILI.packageName));
        assertEquals("camera", activity.preferences().getString(ContentTargeting.KEY_INCLUDE_TERMS, ""));
        activity.performPrimaryAction();
        assertFalse(SessionStore.isRunning(activity.preferences()));
    }

    @Test
    public void targetingExclusionAndKeywordsShareTheExplicitSaveBoundary() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        activity.navigateTo(MainActivity.Page.TASK);
        EditText include = activity.findViewById(R.id.plan_terms);
        EditText exclude = activity.findViewById(R.id.plan_exclude_terms);
        assertTrue(exclude.isShown());
        assertTrue(activity.findViewById(R.id.plan_targeting_switch).isShown());
        include.setText("camera");
        exclude.setText("ads");
        assertEquals("", activity.preferences().getString(ContentTargeting.KEY_INCLUDE_TERMS, ""));
        assertEquals("", activity.preferences().getString(ContentTargeting.KEY_EXCLUDE_TERMS, ""));
        assertFalse(activity.findViewById(R.id.plan_start).isEnabled());
        activity.findViewById(R.id.plan_save).performClick();
        assertEquals("camera", activity.preferences().getString(ContentTargeting.KEY_INCLUDE_TERMS, ""));
        assertEquals("ads", activity.preferences().getString(ContentTargeting.KEY_EXCLUDE_TERMS, ""));
        activity.navigateTo(MainActivity.Page.TASK);
        include.setText("other");
        exclude.setText("changed");
        activity.findViewById(R.id.plan_discard).performClick();
        assertEquals("camera", include.getText().toString());
        assertEquals("ads", exclude.getText().toString());
    }

    @Test
    public void discardRestoresLastSavedPlanAndKeywords() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        activity.navigateTo(MainActivity.Page.TASK);
        CheckBox check = activity.findViewById(R.id.plan_douyin);
        check.setChecked(true);
        ((EditText) activity.findViewById(R.id.plan_terms)).setText("camera");
        assertTrue(check.isChecked());
        activity.findViewById(R.id.plan_discard).performClick();
        assertFalse(check.isChecked());
        assertEquals("", ((EditText) activity.findViewById(R.id.plan_terms)).getText().toString());
        assertEquals(0, ResearchPlan.load(activity.preferences()).total());
        assertTrue(((TextView) activity.findViewById(R.id.plan_summary)).getText().length() > 0);
    }
}

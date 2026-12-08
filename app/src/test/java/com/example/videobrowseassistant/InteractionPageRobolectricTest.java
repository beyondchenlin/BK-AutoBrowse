package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.Switch;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class InteractionPageRobolectricTest {
    @Test
    public void enablingCommentAssistRequiresAndRecordsExplicitConsent() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        activity.navigateTo(MainActivity.Page.INTERACTION);
        Switch commentSwitch = findText(activity.getWindow().getDecorView(),
                Switch.class, activity.getString(R.string.comment_switch));
        assertNotNull(commentSwitch);

        commentSwitch.setChecked(true);
        assertFalse(activity.preferences().getBoolean(
                InteractionSession.KEY_COMMENT_ASSIST_ENABLED, false));
        assertFalse(activity.preferences().getBoolean(
                InteractionSession.KEY_COMMENT_DISCLOSURE_ACCEPTED, false));

        AlertDialog consent = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(consent);
        consent.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertTrue(activity.preferences().getBoolean(
                InteractionSession.KEY_COMMENT_ASSIST_ENABLED, false));
        assertTrue(activity.preferences().getBoolean(
                InteractionSession.KEY_COMMENT_DISCLOSURE_ACCEPTED, false));
        activity.finish();
    }

    @Test
    public void cancellingCommentConsentLeavesAssistanceDisabled() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        activity.navigateTo(MainActivity.Page.INTERACTION);
        Switch commentSwitch = findText(activity.getWindow().getDecorView(),
                Switch.class, activity.getString(R.string.comment_switch));
        assertNotNull(commentSwitch);

        commentSwitch.setChecked(true);
        AlertDialog consent = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(consent);
        consent.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertFalse(activity.preferences().getBoolean(
                InteractionSession.KEY_COMMENT_ASSIST_ENABLED, false));
        assertFalse(activity.preferences().getBoolean(
                InteractionSession.KEY_COMMENT_DISCLOSURE_ACCEPTED, false));
        activity.finish();
    }

    @Test
    public void candidateGenerationRequiresPauseAndSelectionNeverSends() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        long now = System.currentTimeMillis();
        activity.preferences().edit()
                .putBoolean(InteractionSession.KEY_COMMENT_ASSIST_ENABLED, true)
                .putBoolean(InteractionSession.KEY_COMMENT_DISCLOSURE_ACCEPTED, true)
                .putString(InteractionSession.KEY_COMMENT_CONTEXT,
                        "今天分享如何把学习计划拆成每周都能完成的小目标，避免一开始定得太满。")
                .putLong(InteractionSession.KEY_COMMENT_CONTEXT_CAPTURED_AT, now)
                .putString(InteractionSession.KEY_COMMENT_KEYWORDS, "学习计划")
                .putString(InteractionSession.KEY_COMMENT_DIRECTION,
                        CommentAssistant.Direction.ADD_VALUE.name())
                .apply();
        activity.navigateTo(MainActivity.Page.INTERACTION);

        Button generate = findText(activity.getWindow().getDecorView(),
                Button.class, activity.getString(R.string.action_generate_candidates));
        assertNotNull(generate);
        generate.performClick();
        assertFalse(activity.preferences().contains(InteractionSession.KEY_COMMENT_DRAFT));

        activity.preferences().edit()
                .putBoolean(InteractionSession.KEY_COMMENT_PAUSED, true)
                .apply();
        activity.refreshAll();
        generate.performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        List<Button> selections = findButtons(activity.getWindow().getDecorView(),
                activity.getString(R.string.action_select_candidate));
        assertEquals(3, selections.size());
        selections.get(0).performClick();

        assertTrue(activity.preferences().getString(
                InteractionSession.KEY_COMMENT_DRAFT, "").length() > 0);
        assertFalse(activity.preferences().contains(InteractionSession.KEY_COMMENT_FILL_REQUEST_ID));
        assertTrue(InteractionSession.isPaused(activity.preferences()));

        Button resume = findText(activity.getWindow().getDecorView(),
                Button.class, activity.getString(R.string.action_resume_browsing));
        assertNotNull(resume);
        resume.performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertFalse(InteractionSession.isPaused(activity.preferences()));
        assertFalse(activity.preferences().contains(InteractionSession.KEY_COMMENT_CONTEXT));
        assertFalse(activity.preferences().contains(InteractionSession.KEY_COMMENT_DRAFT));
        activity.finish();
    }

    private static <T extends View> T findText(View root, Class<T> type, String text) {
        if (type.isInstance(root) && root instanceof TextView
                && text.contentEquals(((TextView) root).getText())) {
            return type.cast(root);
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int index = 0; index < group.getChildCount(); index++) {
                T found = findText(group.getChildAt(index), type, text);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static List<Button> findButtons(View root, String text) {
        List<Button> result = new ArrayList<>();
        collectButtons(root, text, result);
        return result;
    }

    private static void collectButtons(View root, String text, List<Button> result) {
        if (root instanceof Button && text.contentEquals(((Button) root).getText())) {
            result.add((Button) root);
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int index = 0; index < group.getChildCount(); index++) {
                collectButtons(group.getChildAt(index), text, result);
            }
        }
    }
}

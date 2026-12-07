package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Looper;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ShareImportRobolectricTest {
    private static Intent share(String text) {
        return new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, text);
    }

    @Test
    public void coldShareWaitsForConfirmation() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class,
                share("A photography study https://xhslink.com/example")).setup().get();
        assertEquals(MainActivity.Page.HOME, activity.currentPage());
        assertEquals("", ((EditText) activity.findViewById(R.id.research_notes)).getText().toString());
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(MainActivity.Page.INTERACTION, activity.currentPage());
        assertEquals("A photography study",
                ((EditText) activity.findViewById(R.id.research_notes)).getText().toString());
        assertFalse(((CheckBox) activity.findViewById(R.id.research_confirmed)).isChecked());
        assertFalse(SessionStore.isRunning(activity.preferences()));
        assertEquals(Intent.ACTION_MAIN, activity.getIntent().getAction());
    }

    @Test
    public void cancelledSharePreservesPriorNotes() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        activity.navigateTo(MainActivity.Page.INTERACTION);
        EditText notes = activity.findViewById(R.id.research_notes);
        notes.setText("An existing item");
        activity.onNewIntent(share("Another item"));
        ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals("An existing item", notes.getText().toString());
    }

    @Test
    public void confirmedNewShareClearsOldConfirmationAndNeverStartsSession() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        activity.navigateTo(MainActivity.Page.INTERACTION);
        EditText notes = activity.findViewById(R.id.research_notes);
        CheckBox confirmed = activity.findViewById(R.id.research_confirmed);
        notes.setText("An existing item");
        confirmed.setChecked(true);
        assertTrue(confirmed.isChecked());
        activity.onNewIntent(share("https://v.douyin.com/example"));
        ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals("", notes.getText().toString());
        assertFalse(confirmed.isChecked());
        TextView source = activity.findViewById(R.id.research_share_source);
        assertTrue(source.getText().toString().contains(activity.getString(R.string.share_link_only)));
        assertFalse(SessionStore.isRunning(activity.preferences()));
    }
}

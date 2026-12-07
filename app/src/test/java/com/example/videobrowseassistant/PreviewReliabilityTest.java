package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.LocaleManager;
import android.os.LocaleList;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;

import java.time.Duration;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PreviewReliabilityTest {
    @Test
    public void chineseIsDefaultAndEnglishChoiceIsRespected() {
        try (ActivityController<MainActivity> controller =
                     Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            assertEquals("zh", activity.getResources().getConfiguration().getLocales().get(0).getLanguage());
            assertEquals("设置", activity.getString(R.string.clean_settings));
            LocaleManager manager = activity.getSystemService(LocaleManager.class);
            manager.setApplicationLocales(LocaleList.forLanguageTags("en"));
            assertEquals(AppLanguage.ENGLISH, AppLanguage.current(activity));
            assertEquals("Settings", AppLanguage.wrap(activity).getString(R.string.clean_settings));
        }
    }

    @Test
    public void localeNormalizationIsBoundedToSupportedLanguages() {
        assertEquals(AppLanguage.CHINESE, AppLanguage.normalize(null));
        assertEquals(AppLanguage.CHINESE, AppLanguage.normalize("fr"));
        assertEquals(AppLanguage.CHINESE, AppLanguage.normalize("zh-Hant"));
        assertEquals(AppLanguage.ENGLISH, AppLanguage.normalize("en-US"));
    }

    @Test
    public void backgroundRevokesDraftConfirmationButPreservesNotes() {
        try (ActivityController<MainActivity> controller =
                     Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            activity.navigateTo(MainActivity.Page.INTERACTION);
            EditText notes = activity.findViewById(R.id.research_notes);
            CheckBox confirmed = activity.findViewById(R.id.research_confirmed);
            notes.setText("Photography composition and natural light");
            confirmed.setChecked(true);
            Button generate = activity.findViewById(R.id.research_generate);
            assertTrue(generate.isEnabled());
            generate.performClick();
            Button copy = activity.findViewById(R.id.research_copy);
            assertTrue(copy.isEnabled());
            controller.pause();
            assertFalse(confirmed.isChecked());
            assertFalse(copy.isEnabled());
            assertEquals("Photography composition and natural light", notes.getText().toString());
        }
    }

    @Test
    public void visibleReviewConfirmationExpiresWithoutManualRefresh() {
        try (ActivityController<MainActivity> controller =
                     Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            activity.navigateTo(MainActivity.Page.INTERACTION);
            EditText notes = activity.findViewById(R.id.research_notes);
            CheckBox confirmed = activity.findViewById(R.id.research_confirmed);
            notes.setText("Photography composition and natural light");
            confirmed.setChecked(true);
            Button generate = activity.findViewById(R.id.research_generate);
            assertTrue(generate.isEnabled());
            ShadowSystemClock.advanceBy(Duration.ofMinutes(10));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertFalse(confirmed.isChecked());
            assertFalse(generate.isEnabled());
        }
    }

    @Test
    public void visibleProbeClearsExpiredResult() {
        PageProbeState state = ReadOnlyPageProbeService.STATE;
        try (ActivityController<MainActivity> controller =
                     Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            state.connect();
            activity.navigateTo(MainActivity.Page.CHECK);
            long now = SystemClock.elapsedRealtime();
            String own = activity.getPackageName();
            assertTrue(state.arm(own, own, now));
            PageProbeState.Request request = state.take(own, PageProbeDemoActivity.class.getName(), now);
            PageStructure.Builder builder = new PageStructure.Builder();
            builder.add("android.widget.Button", 0, 0, false, false);
            builder.observeControl("播放视频", null);
            builder.observeControl("查看评论", null);
            builder.observeControl("已点赞", null);
            state.finish(request, builder.build(own, "1 (1)", true), now);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
            TextView status = activity.findViewById(R.id.probe_capture_state);
            assertEquals(activity.getString(R.string.probe_captured), status.getText().toString());
            ShadowSystemClock.advanceBy(Duration.ofMillis(PageProbeState.RESULT_MS));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(activity.getString(R.string.probe_expired), status.getText().toString());
            TextView like = activity.findViewById(R.id.probe_like_result);
            assertEquals(activity.getString(R.string.observation_unknown), like.getText().toString());
        } finally {
            state.disconnect();
        }
    }
}

package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class InteractionSessionTest {
    @Test
    public void contextAndDraftAreAvailableOnlyWithinTheirTimeToLive() {
        InMemoryPreferences preferences = new InMemoryPreferences();
        preferences.edit()
                .putString(InteractionSession.KEY_COMMENT_CONTEXT, "用户确认的视频要点")
                .putLong(InteractionSession.KEY_COMMENT_CONTEXT_CAPTURED_AT, 1_000L)
                .putString(InteractionSession.KEY_COMMENT_CAPTURE_RESULT, "已读取")
                .putString(InteractionSession.KEY_COMMENT_DRAFT, "围绕视频要点提出问题")
                .putLong(InteractionSession.KEY_COMMENT_DRAFT_CREATED_AT, 1_000L)
                .apply();

        assertTrue(InteractionSession.hasFreshContext(preferences,
                1_000L + InteractionSession.CONTEXT_TTL_MS));
        assertEquals("用户确认的视频要点", InteractionSession.freshContext(preferences,
                1_000L + InteractionSession.CONTEXT_TTL_MS));
        assertFalse(InteractionSession.hasFreshContext(preferences,
                1_001L + InteractionSession.CONTEXT_TTL_MS));
        assertEquals("", InteractionSession.freshContext(preferences,
                1_001L + InteractionSession.CONTEXT_TTL_MS));

        assertTrue(InteractionSession.hasFreshDraft(preferences,
                1_000L + InteractionSession.DRAFT_TTL_MS));
        assertEquals("围绕视频要点提出问题", InteractionSession.freshDraft(preferences,
                1_000L + InteractionSession.DRAFT_TTL_MS));
        assertFalse(InteractionSession.hasFreshDraft(preferences,
                1_001L + InteractionSession.DRAFT_TTL_MS));
        assertEquals("", InteractionSession.freshDraft(preferences,
                1_001L + InteractionSession.DRAFT_TTL_MS));
    }

    @Test
    public void expiredContextAndDraftAreRemovedWithoutClearingUserPreferences() {
        InMemoryPreferences preferences = new InMemoryPreferences();
        preferences.edit()
                .putString(InteractionSession.KEY_COMMENT_CONTEXT, "过期的视频文字")
                .putLong(InteractionSession.KEY_COMMENT_CONTEXT_CAPTURED_AT, 1_000L)
                .putString(InteractionSession.KEY_COMMENT_CAPTURE_RESULT, "已读取")
                .putString(InteractionSession.KEY_COMMENT_DRAFT, "过期草稿")
                .putLong(InteractionSession.KEY_COMMENT_DRAFT_CREATED_AT, 1_000L)
                .putString(InteractionSession.KEY_COMMENT_FILL_REQUEST_ID, "request")
                .putBoolean(InteractionSession.KEY_COMMENT_ASSIST_ENABLED, true)
                .putString(InteractionSession.KEY_COMMENT_KEYWORDS, "摄影")
                .apply();

        InteractionSession.clearExpired(preferences,
                2_000L + InteractionSession.DRAFT_TTL_MS);

        for (String key : new String[]{
                InteractionSession.KEY_COMMENT_CONTEXT,
                InteractionSession.KEY_COMMENT_CONTEXT_CAPTURED_AT,
                InteractionSession.KEY_COMMENT_CAPTURE_RESULT,
                InteractionSession.KEY_COMMENT_DRAFT,
                InteractionSession.KEY_COMMENT_DRAFT_CREATED_AT,
                InteractionSession.KEY_COMMENT_FILL_REQUEST_ID}) {
            assertFalse(key + " must expire", preferences.contains(key));
        }
        assertTrue(preferences.getBoolean(InteractionSession.KEY_COMMENT_ASSIST_ENABLED, false));
        assertEquals("摄影", preferences.getString(InteractionSession.KEY_COMMENT_KEYWORDS, ""));
    }

    @Test
    public void clearingEphemeralStatePreservesConsentAndCommentPreferences() {
        InMemoryPreferences preferences = new InMemoryPreferences();
        preferences.edit()
                .putBoolean(InteractionSession.KEY_COMMENT_ASSIST_ENABLED, true)
                .putBoolean(InteractionSession.KEY_COMMENT_DISCLOSURE_ACCEPTED, true)
                .putBoolean(InteractionSession.KEY_COMMENT_PAUSED, true)
                .putString(InteractionSession.KEY_COMMENT_CAPTURE_REQUEST_ID, "capture")
                .putString(InteractionSession.KEY_COMMENT_CAPTURE_RESULT, "已读取")
                .putString(InteractionSession.KEY_COMMENT_CONTEXT, "临时视频文字")
                .putLong(InteractionSession.KEY_COMMENT_CONTEXT_CAPTURED_AT, 1_000L)
                .putString(InteractionSession.KEY_COMMENT_KEYWORDS, "摄影")
                .putString(InteractionSession.KEY_COMMENT_DIRECTION, "QUESTION")
                .putString(InteractionSession.KEY_COMMENT_DRAFT, "临时草稿")
                .putLong(InteractionSession.KEY_COMMENT_DRAFT_CREATED_AT, 1_000L)
                .putString(InteractionSession.KEY_COMMENT_FILL_REQUEST_ID, "fill")
                .apply();

        android.content.SharedPreferences.Editor editor = preferences.edit();
        InteractionSession.clearEphemeral(editor);
        editor.apply();

        for (String key : new String[]{
                InteractionSession.KEY_COMMENT_PAUSED,
                InteractionSession.KEY_COMMENT_CAPTURE_REQUEST_ID,
                InteractionSession.KEY_COMMENT_CAPTURE_RESULT,
                InteractionSession.KEY_COMMENT_CONTEXT,
                InteractionSession.KEY_COMMENT_CONTEXT_CAPTURED_AT,
                InteractionSession.KEY_COMMENT_DRAFT,
                InteractionSession.KEY_COMMENT_DRAFT_CREATED_AT,
                InteractionSession.KEY_COMMENT_FILL_REQUEST_ID}) {
            assertFalse(key + " must be cleared", preferences.contains(key));
        }
        assertTrue(preferences.getBoolean(InteractionSession.KEY_COMMENT_ASSIST_ENABLED, false));
        assertTrue(preferences.getBoolean(InteractionSession.KEY_COMMENT_DISCLOSURE_ACCEPTED, false));
        assertEquals("摄影", preferences.getString(InteractionSession.KEY_COMMENT_KEYWORDS, ""));
        assertEquals("QUESTION", preferences.getString(InteractionSession.KEY_COMMENT_DIRECTION, ""));
    }

    @Test
    public void normalizationBoundsAndCompactsUserProvidedText() {
        assertEquals("第一行 第二行", InteractionSession.normalize(" 第一行\n 第二行 ", 80));
        assertEquals("abcd", InteractionSession.normalize("abcdef", 4));
        assertEquals("", InteractionSession.normalize(null, 80));
        assertEquals("", InteractionSession.normalize("内容", 0));
    }
}

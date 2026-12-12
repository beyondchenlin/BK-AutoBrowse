package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;

import org.junit.Test;

public class EngagementSessionTest {
    @Test
    public void likeAndFavoriteDefaultOnAndCommentRequiresOptIn() {
        InMemoryPreferences preferences = new InMemoryPreferences();
        assertTrue(EngagementSession.isLikeEnabled(preferences));
        assertTrue(EngagementSession.isFavoriteEnabled(preferences));
        assertFalse(EngagementSession.isCommentEnabled(preferences));
        preferences.edit().putBoolean("auto_comment_enabled", true).apply();
        assertFalse(EngagementSession.isCommentEnabled(preferences));
        preferences.edit().putBoolean(EngagementSession.KEY_AUTO_COMMENT_ENABLED, true).apply();
        assertTrue(EngagementSession.isCommentEnabled(preferences));
    }

    @Test
    public void togglesAndCountsPersist() {
        InMemoryPreferences preferences = new InMemoryPreferences();
        preferences.edit().putBoolean(EngagementSession.KEY_AUTO_LIKE_ENABLED, false).apply();
        assertFalse(EngagementSession.isLikeEnabled(preferences));
        EngagementSession.incrementLike(preferences);
        EngagementSession.incrementFavorite(preferences);
        EngagementSession.incrementComment(preferences);
        assertEquals(1, EngagementSession.likeCount(preferences));
        assertEquals(1, EngagementSession.favoriteCount(preferences));
        assertEquals(1, EngagementSession.commentCount(preferences));
        SharedPreferences.Editor editor = preferences.edit();
        EngagementSession.clearSessionCounts(editor);
        editor.apply();
        assertEquals(0, EngagementSession.likeCount(preferences));
        assertEquals(0, EngagementSession.favoriteCount(preferences));
        assertEquals(0, EngagementSession.commentCount(preferences));
    }

    @Test
    public void resolveDraftFallsBackToDefault() {
        InMemoryPreferences preferences = new InMemoryPreferences();
        String draft = EngagementSession.resolveCommentDraft(preferences, System.currentTimeMillis(), 0);
        assertEquals(EngagementSession.DEFAULT_COMMENT_DRAFTS[0], draft);
        assertEquals(EngagementSession.DEFAULT_COMMENT_DRAFTS[1],
                EngagementSession.resolveCommentDraft(preferences, System.currentTimeMillis(), 1));
    }
}

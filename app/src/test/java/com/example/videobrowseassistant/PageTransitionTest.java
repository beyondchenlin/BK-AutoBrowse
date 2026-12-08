package com.example.videobrowseassistant;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PageTransitionTest {
    @Test
    public void requiresTwoVerifiedDistinctContentIdentities() {
        assertTrue(PageTransition.isConfirmed("video-A", "video-B"));
        assertFalse(PageTransition.isConfirmed("video-A", "video-A"));
        assertFalse(PageTransition.isConfirmed("video-A", ""));
        assertFalse(PageTransition.isConfirmed("", "video-B"));
        assertFalse(PageTransition.isConfirmed(null, "video-B"));
        assertFalse(PageTransition.isConfirmed("video-A", null));
        assertFalse(PageTransition.isConfirmed("video-A", "  "));
    }
}

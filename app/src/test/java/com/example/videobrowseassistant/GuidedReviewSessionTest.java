package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GuidedReviewSessionTest {
    private static ResearchPlan plan() {
        return ResearchPlan.empty().withSelected(Platform.DOUYIN.packageName, true)
                .withQuota(Platform.DOUYIN.packageName, 7)
                .withSelected(Platform.KUAISHOU.packageName, true)
                .withQuota(Platform.KUAISHOU.packageName, 3);
    }

    @Test
    public void startsFrozenPlanAndRequiresExplicitMatchingCompletion() {
        GuidedReviewSession review = new GuidedReviewSession();
        ResearchPlan original = plan();
        assertTrue(review.start(original, "camera", "ads"));
        assertFalse(review.start(original, "", ""));
        assertEquals(7, review.referenceQuota());
        assertEquals("camera", review.includeTerms());
        assertEquals("ads", review.excludeTerms());
        ResearchPlan edited = original.withQuota(Platform.DOUYIN.packageName, 10);
        assertEquals(10, edited.quota(Platform.DOUYIN.packageName));
        assertEquals(7, review.referenceQuota());
        assertFalse(review.completeCurrent(Platform.KUAISHOU.packageName));
        assertEquals(0, review.completed());
        assertTrue(review.completeCurrent(Platform.DOUYIN.packageName));
        assertEquals(1, review.completed());
        assertEquals(3, review.referenceQuota());
        assertFalse(review.completeCurrent(Platform.DOUYIN.packageName));
        assertTrue(review.completeCurrent(Platform.KUAISHOU.packageName));
        assertEquals(GuidedReviewSession.Status.COMPLETED, review.status());
        assertFalse(review.resume());
    }

    @Test
    public void pauseAndStopDoNotAdvanceOrReplay() {
        GuidedReviewSession review = new GuidedReviewSession();
        assertFalse(review.start(ResearchPlan.empty(), "", ""));
        assertTrue(review.start(plan(), "", ""));
        assertTrue(review.pause());
        assertFalse(review.completeCurrent(Platform.DOUYIN.packageName));
        assertEquals(0, review.completed());
        assertTrue(review.resume());
        assertTrue(review.stop());
        assertFalse(review.resume());
        assertFalse(review.completeCurrent(Platform.DOUYIN.packageName));
        assertTrue(review.start(plan(), "", ""));
        assertEquals(0, review.completed());
    }

    @Test
    public void restoresOnlyPausedOrTerminalStatesAndRejectsMalformedPlans() {
        GuidedReviewSession review = new GuidedReviewSession();
        review.restore(plan().encode(), "camera", "ads", 1, "ACTIVE");
        assertEquals(GuidedReviewSession.Status.PAUSED, review.status());
        assertEquals(Platform.KUAISHOU.packageName, review.currentPackage());
        assertFalse(review.completeCurrent(Platform.KUAISHOU.packageName));
        assertTrue(review.resume());
        assertTrue(review.completeCurrent(Platform.KUAISHOU.packageName));
        assertEquals(2, review.completed());
        GuidedReviewSession invalid = new GuidedReviewSession();
        invalid.restore(plan().encode(), "", "", 2, "ACTIVE");
        assertEquals(GuidedReviewSession.Status.IDLE, invalid.status());
    }
}

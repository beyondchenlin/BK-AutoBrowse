package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ManualReviewPolicyTest {
    private static final String NOTES = "这条视频介绍了摄影构图与自然光的使用方法。";
    private static final String DRAFT = "请问拍摄时怎样选择构图和光线？";
    private static final String PLATFORM = "com.ss.android.ugc.aweme";

    @Test
    public void statusIsUnknownUntilUserConfirms() {
        assertEquals(ManualReviewPolicy.Observation.UNKNOWN, ManualReviewPolicy.reportedStatus(false, 1));
        assertEquals(ManualReviewPolicy.Observation.UNKNOWN, ManualReviewPolicy.reportedStatus(false, 2));
    }

    @Test
    public void onlyExplicitlyReportedStatusesAreRecognized() {
        assertEquals(ManualReviewPolicy.Observation.PRESENT, ManualReviewPolicy.reportedStatus(true, 1));
        assertEquals(ManualReviewPolicy.Observation.ABSENT, ManualReviewPolicy.reportedStatus(true, 2));
        assertEquals(ManualReviewPolicy.Observation.UNKNOWN, ManualReviewPolicy.reportedStatus(true, 0));
        assertEquals(ManualReviewPolicy.Observation.UNKNOWN, ManualReviewPolicy.reportedStatus(true, 99));
    }

    @Test
    public void confirmationAndContentAreRequiredForDrafts() {
        assertFalse(ManualReviewPolicy.canReview(PLATFORM, NOTES, false));
        assertFalse(ManualReviewPolicy.canReview(PLATFORM, "短", true));
        assertFalse(ManualReviewPolicy.canReview("unknown.app", NOTES, true));
        assertTrue(ManualReviewPolicy.canReview(PLATFORM, NOTES, true));
    }

    @Test
    public void deferredWechatDraftReviewIsUnavailable() {
        assertFalse(ManualReviewPolicy.canReview("com.tencent.mm", NOTES, true));
        assertFalse(ManualReviewPolicy.canCopyDraft("com.tencent.mm", NOTES, true, DRAFT));
        assertTrue(ManualReviewPolicy.canReview("tv.danmaku.bili", NOTES, true));
    }

    @Test
    public void draftCopyIsNotAvailableWithoutValidConfirmation() {
        assertTrue(ManualReviewPolicy.canCopyDraft(PLATFORM, NOTES, true, DRAFT));
        assertFalse(ManualReviewPolicy.canCopyDraft(PLATFORM, NOTES, false, DRAFT));
        assertFalse(ManualReviewPolicy.canCopyDraft(PLATFORM, NOTES, true, ""));
        assertFalse(ManualReviewPolicy.canCopyDraft(PLATFORM, NOTES, true, null));
    }
}

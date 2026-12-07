package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CurrentContentDraftTest {
    private static final String TARGET = "com.ss.android.ugc.aweme";
    private static final String NOTES = "摄影时利用自然光和构图提高照片层次";
    private static final String DRAFT = "请问怎样选择自然光方向？";

    @Test
    public void draftUsesConfirmedContentWithoutClaimingExperience() {
        String text = CurrentContentDraft.suggest(NOTES);
        assertTrue(text.contains(NOTES));
        assertTrue(text.endsWith("？"));
        assertTrue(text.length() <= InteractionSession.MAX_DRAFT_CHARS);
        assertEquals("", CurrentContentDraft.suggest("太短"));
    }

    @Test
    public void approvalOnlyWorksOnce() {
        CurrentContentDraft.Approval a = new CurrentContentDraft.Approval(TARGET, NOTES, DRAFT, 1, 100);
        assertTrue(a.consume(TARGET, NOTES, DRAFT, 1, true, 101));
        assertFalse(a.consume(TARGET, NOTES, DRAFT, 1, true, 102));
    }

    @Test
    public void approvalRejectsChangedContentOrRevision() {
        assertFalse(new CurrentContentDraft.Approval(TARGET, NOTES, DRAFT, 1, 100)
                .consume(TARGET, NOTES + "。", DRAFT, 1, true, 101));
        assertFalse(new CurrentContentDraft.Approval(TARGET, NOTES, DRAFT, 1, 100)
                .consume(TARGET, NOTES, DRAFT, 2, true, 101));
        assertFalse(new CurrentContentDraft.Approval(TARGET, NOTES, DRAFT, 1, 100)
                .consume("com.tencent.mm", NOTES, DRAFT, 1, true, 101));
    }

    @Test
    public void expiredUnconfirmedOrEditedDraftNeedsFreshApproval() {
        assertFalse(new CurrentContentDraft.Approval(TARGET, NOTES, DRAFT, 1, 100)
                .consume(TARGET, NOTES, DRAFT, 1, true, 60_100));
        assertFalse(new CurrentContentDraft.Approval(TARGET, NOTES, DRAFT, 1, 100)
                .consume(TARGET, NOTES, DRAFT, 1, false, 101));
        assertFalse(new CurrentContentDraft.Approval(TARGET, NOTES, DRAFT, 1, 100)
                .consume(TARGET, NOTES, DRAFT + "补充", 1, true, 101));
    }
}

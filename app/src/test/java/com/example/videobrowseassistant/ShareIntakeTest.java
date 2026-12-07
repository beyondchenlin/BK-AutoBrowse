package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ShareIntakeTest {
    @Test
    public void plainTextWithoutLinksNeedsManualSourceReview() {
        ShareIntake result = ShareIntake.parse("Photography composition and natural light");
        assertEquals(ShareIntake.Kind.TEXT, result.kind);
        assertNull(result.hint);
        assertEquals("Photography composition and natural light", result.note);
    }

    @Test
    public void fourKnownHostHintsDoNotContainLinksInNotes() {
        String[] urls = {"https://v.douyin.com/example/", "https://v.kuaishou.com/example",
                "https://xhslink.com/a/example", "https://channels.weixin.qq.com/example"};
        Platform[] platforms = {Platform.DOUYIN, Platform.KUAISHOU,
                Platform.REDNOTE, Platform.WECHAT_CHANNELS};
        for (int i = 0; i < urls.length; i++) {
            ShareIntake result = ShareIntake.parse("Photo study " + urls[i]);
            assertEquals(platforms[i], result.hint);
            assertEquals("Photo study", result.note);
        }
    }

    @Test
    public void linkOnlyCannotBecomeAContentNote() {
        ShareIntake result = ShareIntake.parse("https://v.douyin.com/abc");
        assertEquals(ShareIntake.Kind.LINK_ONLY, result.kind);
        assertEquals("", result.note);
    }

    @Test
    public void ordinaryWechatLinkIsNotEvidenceOfChannels() {
        assertNull(ShareIntake.parse("https://weixin.qq.com/example").hint);
        assertNull(ShareIntake.parse("https://mp.weixin.qq.com/example").hint);
    }

    @Test
    public void spoofedDomainAndUserInfoDoNotMatch() {
        assertNull(ShareIntake.parse("https://v.douyin.com.evil.example/test").hint);
        assertNull(ShareIntake.parse("https://evil.example@v.douyin.com/test").hint);
        assertNull(ShareIntake.parse("https://v.douyin.com:8080/test").hint);
    }

    @Test
    public void conflictingKnownHostsNeedManualReview() {
        ShareIntake result = ShareIntake.parse("Study https://v.douyin.com/a https://xhslink.com/b");
        assertNull(result.hint);
        assertTrue(result.ambiguous);
    }

    @Test
    public void emptyAndOversizedInputAreRejected() {
        assertEquals(ShareIntake.Kind.EMPTY, ShareIntake.parse(null).kind);
        assertEquals(ShareIntake.Kind.EMPTY, ShareIntake.parse("  ").kind);
        StringBuilder large = new StringBuilder();
        for (int i = 0; i <= ShareIntake.MAX_INPUT; i++) {
            large.append('a');
        }
        assertEquals(ShareIntake.Kind.TOO_LARGE, ShareIntake.parse(large).kind);
    }

    @Test
    public void noteAndPreviewAreBoundedAndControlCharactersRemoved() {
        StringBuilder input = new StringBuilder("Photo\u202egraphy\n");
        for (int i = 0; i < 1200; i++) {
            input.append('a');
        }
        ShareIntake result = ShareIntake.parse(input);
        assertTrue(result.note.length() <= InteractionSession.MAX_CONTEXT_CHARS);
        assertTrue(result.displayText.length() <= 1000);
        assertTrue(result.note.indexOf('\u202e') < 0);
    }
}

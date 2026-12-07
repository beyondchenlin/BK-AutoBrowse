package com.example.videobrowseassistant;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PublicPageObservationTest {
    private static PublicPageObservation.Builder video() {
        PublicPageObservation.Builder builder = new PublicPageObservation.Builder();
        builder.observe("播放视频", null);
        builder.observe("查看评论", null);
        return builder;
    }

    @Test
    public void explicitStatesAreIndependent() {
        PublicPageObservation.Builder b = video();
        b.observe("已点赞", null);
        b.observe("收藏", "未收藏");
        PublicPageObservation out = b.finish(false);
        assertEquals(PublicPageObservation.Page.VIDEO_CANDIDATE, out.page);
        assertEquals(PublicPageObservation.Value.YES, out.like);
        assertEquals(PublicPageObservation.Value.NO, out.favorite);
    }

    @Test
    public void ordinaryActionAndCountDoNotProveState() {
        PublicPageObservation.Builder b = video();
        b.observe("点赞", null);
        b.observe("收藏 100", null);
        assertEquals(PublicPageObservation.Value.UNKNOWN, b.finish(false).like);
        assertEquals(PublicPageObservation.Value.UNKNOWN, b.finish(false).favorite);
    }

    @Test
    public void contradictoryStateIsUnknown() {
        PublicPageObservation.Builder b = video();
        b.observe("已点赞", "未点赞");
        b.observe("已收藏", null);
        b.observe("未收藏", null);
        assertEquals(PublicPageObservation.Value.UNKNOWN, b.finish(false).like);
        assertEquals(PublicPageObservation.Value.UNKNOWN, b.finish(false).favorite);
    }

    @Test
    public void multiplePlaybackControlsAreNotOneContentItem() {
        PublicPageObservation.Builder b = video();
        b.observe("播放视频", null);
        b.observe("已点赞", null);
        assertEquals(PublicPageObservation.Page.UNKNOWN, b.finish(false).page);
        assertEquals(PublicPageObservation.Value.UNKNOWN, b.finish(false).like);
    }

    @Test
    public void sensitiveOrNonVideoEvidenceOverridesPositiveClues() {
        for (String label : new String[]{"登录", "发送消息", "确认支付", "验证码"}) {
            PublicPageObservation.Builder b = video();
            b.observe("已点赞", null);
            b.observe(label, null);
            assertEquals(PublicPageObservation.Page.NON_VIDEO, b.finish(false).page);
            assertEquals(PublicPageObservation.Value.UNKNOWN, b.finish(false).like);
        }
    }

    @Test
    public void incompleteTreeDoesNotYieldStates() {
        PublicPageObservation.Builder b = video();
        b.observe("已点赞", null);
        assertEquals(PublicPageObservation.Page.UNKNOWN, b.finish(true).page);
        assertEquals(PublicPageObservation.Value.UNKNOWN, b.finish(true).like);
    }

    @Test
    public void arbitraryTextAndUnrelatedLabelsAreNotProof() {
        PublicPageObservation.Builder b = new PublicPageObservation.Builder();
        b.observe("这条视频播放视频了并且已点赞", null);
        b.observe("已点赞", null);
        assertEquals(PublicPageObservation.Page.UNKNOWN, b.finish(false).page);
    }

    @Test
    public void editableTreeNeverOffersInteractionStates() {
        PageStructure.Builder b = new PageStructure.Builder();
        b.add("android.widget.EditText", 0, 0, true, false);
        b.observeControl("播放视频", null);
        b.observeControl("查看评论", null);
        b.observeControl("已点赞", null);
        PageStructure page = b.build("test", "1", true);
        assertEquals(PublicPageObservation.Page.NON_VIDEO, page.observation.page);
        assertEquals(PublicPageObservation.Value.UNKNOWN, page.observation.like);
    }
}

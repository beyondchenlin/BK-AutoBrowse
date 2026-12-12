package com.example.videobrowseassistant;

import java.util.Random;
import java.util.regex.Pattern;

/** Decisions for reading one public detail reached from a content list. */
final class ListReadingPolicy {
    static final int MAX_ENTRY_CHECKS = 3;
    private static final Pattern COUNTED_HEADING = Pattern.compile(
            "(?:全部评论|评论区|评论)\\s*[,，:：()（）]*\\s*[1-9][0-9]*"
                    + "(?:[.,][0-9]+)*\\s*[万亿]?\\s*(?:条)?[)）]?"
                    + "|共\\s*[1-9][0-9]*\\s*条评论");
    private static final Pattern EMPTY_HEADING = Pattern.compile(
            "(?:全部评论|评论区|评论)\\s*[,，:：()（）]*\\s*0\\s*(?:条)?[)）]?");

    private ListReadingPolicy() {
    }

    static boolean appliesTo(String packageName) {
        return Platform.REDNOTE.packageName.equals(packageName) || Platform.BILIBILI.packageName.equals(packageName);
    }

    static boolean isCommentsHeading(String label) {
        return "全部评论".equals(label) || "评论区".equals(label)
                || (label.startsWith("共") || label.startsWith("全部评论") || label.startsWith("评论区"))
                && COUNTED_HEADING.matcher(label).matches();
    }

    static boolean explicitlyEmpty(String label) {
        return "暂无评论".equals(label) || "还没有评论".equals(label) || EMPTY_HEADING.matcher(label).matches();
    }

    static boolean hasCommentCount(String label) {
        return COUNTED_HEADING.matcher(label).matches();
    }

    static boolean isCloseComments(String label) {
        return "关闭评论".equals(label) || "关闭评论区".equals(label);
    }

    static boolean isPlayback(String label) {
        return "播放".equals(label) || "暂停".equals(label) || "播放视频".equals(label)
                || "暂停视频".equals(label) || "视频播放".equals(label);
    }

    static boolean confirmsDetail(FeedLayoutPolicy.Kind kind, boolean hasBack,
                                  boolean playback, boolean comments, boolean sensitive) {
        return !sensitive && kind != FeedLayoutPolicy.Kind.CARD_GRID && (playback || comments)
                && (hasBack || kind == FeedLayoutPolicy.Kind.FULLSCREEN_PLAYER);
    }

    static int readingSeconds(boolean hasComments, Random random) {
        return hasComments ? 18 + random.nextInt(11) : 10 + random.nextInt(7);
    }
}

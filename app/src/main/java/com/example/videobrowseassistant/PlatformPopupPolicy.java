package com.example.videobrowseassistant;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Pure rules for dismissing common in-app platform popups by button label (AutoJs6-style
 * dismissPopups idea: click listed dismiss texts only). No Android types.
 *
 * <p>Does not stop the session when a dialog is present; the swipe loop decides whether to click
 * and then continues. Labels that would exit the app or send a comment are never treated as
 * dismiss controls. Xiaohongshu's publish sheet ({@code 从相册选择} / {@code 相机} /
 * {@code 写文字} / {@code 取消}) is recognized so only {@code 取消} is clicked.</p>
 */
final class PlatformPopupPolicy {
    /** Exact labels (after {@link #normalizeLabel}) that may be clicked to close a popup. */
    private static final Set<String> DISMISS_LABELS = Collections.unmodifiableSet(
            new LinkedHashSet<>(Arrays.asList(
                    "我知道了",
                    "知道了",
                    "以后再说",
                    "下次再说",
                    "暂不",
                    "暂不更新",
                    "关闭",
                    "跳过",
                    "取消",
                    "忽略",
                    "暂不开启",
                    "暂不升级",
                    "下次提醒我"
            )));

    /**
     * Labels that must never be clicked even if they somehow overlap a dismiss candidate.
     * Kept explicit so "关闭应用" / "发送" style controls stay out of reach.
     */
    private static final Set<String> UNSAFE_LABELS = Collections.unmodifiableSet(
            new LinkedHashSet<>(Arrays.asList(
                    "发送",
                    "发布",
                    "发送评论",
                    "发布评论",
                    "退出",
                    "退出登录",
                    "关闭应用",
                    "结束应用",
                    "立即更新",
                    "马上更新",
                    "去更新",
                    "立即升级",
                    "同意",
                    "同意并继续",
                    "允许",
                    "确定退出"
            )));

    /** Publish-sheet entry points: never click these; only {@code 取消} closes the sheet. */
    private static final Set<String> PUBLISH_ENTRY_LABELS = Collections.unmodifiableSet(
            new LinkedHashSet<>(Arrays.asList(
                    "从相册选择",
                    "相册",
                    "相机",
                    "拍摄与直播",
                    "拍摄",
                    "写文字",
                    "文字",
                    "发图文",
                    "直播"
            )));

    static final int MAX_DISMISS_ATTEMPTS_PER_VIDEO = 2;

    private PlatformPopupPolicy() {
    }

    /** Compact label used for exact matching (trim + collapse whitespace; Chinese kept as-is). */
    static String normalizeLabel(CharSequence raw) {
        if (raw == null || raw.length() == 0 || raw.length() > 24) {
            return "";
        }
        return raw.toString().replace('\u0000', ' ')
                .replaceAll("\\s+", " ")
                .trim();
    }

    /** True when this exact label is on the safe dismiss list and not on the unsafe list. */
    static boolean isDismissLabel(CharSequence raw) {
        String label = normalizeLabel(raw);
        if (label.isEmpty()) {
            return false;
        }
        if (UNSAFE_LABELS.contains(label)
                || UNSAFE_LABELS.contains(label.toLowerCase(Locale.ROOT))) {
            return false;
        }
        if (isPublishEntryLabel(label)) {
            return false;
        }
        if (DISMISS_LABELS.contains(label)) {
            return true;
        }
        // English dismiss buttons that appear on some builds.
        String lower = label.toLowerCase(Locale.ROOT);
        return "ok".equals(lower)
                || "got it".equals(lower)
                || "not now".equals(lower)
                || "later".equals(lower)
                || "skip".equals(lower)
                || "cancel".equals(lower)
                || "close".equals(lower)
                || "dismiss".equals(lower);
    }

    /** Xiaohongshu-style compose entry labels; never clicked. */
    static boolean isPublishEntryLabel(CharSequence raw) {
        String label = normalizeLabel(raw);
        if (label.isEmpty()) {
            return false;
        }
        if (PUBLISH_ENTRY_LABELS.contains(label)) {
            return true;
        }
        String lower = label.toLowerCase(Locale.ROOT);
        return "choose from album".equals(lower)
                || "photo album".equals(lower)
                || "camera".equals(lower)
                || "shoot".equals(lower)
                || "write text".equals(lower)
                || "text".equals(lower)
                || "live".equals(lower);
    }

    /** Cancel / 取消 only — the sole safe close for a publish sheet. */
    static boolean isCancelDismissLabel(CharSequence raw) {
        String label = normalizeLabel(raw);
        if (label.isEmpty() || isPublishEntryLabel(label) || UNSAFE_LABELS.contains(label)) {
            return false;
        }
        if ("取消".equals(label)) {
            return true;
        }
        return "cancel".equals(label.toLowerCase(Locale.ROOT));
    }

    /**
     * Publish compose sheet: cancel plus at least one compose entry (album / camera / text).
     * Ordinary tip dialogs that only show 取消 are not treated as a publish sheet.
     */
    static boolean looksLikePublishSheet(boolean hasCancel, boolean hasAlbumOrCameraOrText) {
        return hasCancel && hasAlbumOrCameraOrText;
    }

    /**
     * Whether the accessibility node should be clicked as a dismiss control.
     * Only the button itself: must be visible, enabled, clickable, and carry a dismiss label.
     * When a publish sheet is showing, only {@code 取消}/{@code cancel} is allowed.
     */
    static boolean shouldClickDismiss(boolean visibleToUser, boolean enabled, boolean clickable,
                                      CharSequence text, CharSequence contentDescription) {
        return shouldClickDismiss(visibleToUser, enabled, clickable, text, contentDescription,
                false);
    }

    static boolean shouldClickDismiss(boolean visibleToUser, boolean enabled, boolean clickable,
                                      CharSequence text, CharSequence contentDescription,
                                      boolean publishSheetVisible) {
        if (!visibleToUser || !enabled || !clickable) {
            return false;
        }
        return hasDismissLabel(text, contentDescription, publishSheetVisible);
    }

    /** Label is a safe dismiss text, ignoring whether this node itself is clickable. */
    static boolean hasDismissLabel(CharSequence text, CharSequence contentDescription,
                                   boolean publishSheetVisible) {
        if (isPublishEntryLabel(text) || isPublishEntryLabel(contentDescription)) {
            return false;
        }
        if (publishSheetVisible) {
            return isCancelDismissLabel(text) || isCancelDismissLabel(contentDescription);
        }
        return isDismissLabel(text) || isDismissLabel(contentDescription);
    }

    /**
     * A non-clickable dismiss label may be clicked through a clickable parent, but not through
     * a parent that covers almost the whole screen (that would tap the video, not the button).
     */
    static boolean ancestorCanReceiveDismissClick(boolean visibleToUser, boolean enabled,
                                                  boolean clickable, int ancestorWidth,
                                                  int ancestorHeight, int screenWidth,
                                                  int screenHeight) {
        if (!visibleToUser || !enabled || !clickable) {
            return false;
        }
        if (screenWidth < 200 || screenHeight < 400 || ancestorWidth <= 0 || ancestorHeight <= 0) {
            return false;
        }
        return ancestorWidth * 100 < screenWidth * 85 || ancestorHeight * 100 < screenHeight * 70;
    }

    /** Whether another dismiss attempt is allowed for the current video. */
    static boolean allowsDismissAttempt(int attemptsSoFar) {
        return attemptsSoFar >= 0 && attemptsSoFar < MAX_DISMISS_ATTEMPTS_PER_VIDEO;
    }

    /**
     * Scan the target app's own windows, and a smaller window from another package that can be
     * a system dialog over the feed. Skip our own overlay and a fullscreen window of another app.
     */
    static boolean mayScanWindowForDismiss(String windowPackage, String targetPackage,
                                           String ownPackage, int windowWidth, int windowHeight,
                                           int screenWidth, int screenHeight) {
        String window = windowPackage == null ? "" : windowPackage;
        String target = targetPackage == null ? "" : targetPackage;
        String own = ownPackage == null ? "" : ownPackage;
        if (!own.isEmpty() && own.equals(window)) {
            return false;
        }
        if (window.isEmpty() || window.equals(target)) {
            return true;
        }
        if (screenWidth < 200 || screenHeight < 400) {
            return false;
        }
        boolean wide = windowWidth * 100 >= screenWidth * 92;
        boolean tall = windowHeight * 100 >= screenHeight * 80;
        return !(wide && tall);
    }

    static Set<String> dismissLabelsForTest() {
        return DISMISS_LABELS;
    }
}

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
 * dismiss controls.</p>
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
                    "取消"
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

    /**
     * Whether the accessibility node should be clicked as a dismiss control.
     * Only the button itself: must be visible, enabled, clickable, and carry a dismiss label.
     */
    static boolean shouldClickDismiss(boolean visibleToUser, boolean enabled, boolean clickable,
                                      CharSequence text, CharSequence contentDescription) {
        if (!visibleToUser || !enabled || !clickable) {
            return false;
        }
        return isDismissLabel(text) || isDismissLabel(contentDescription);
    }

    /** Whether another dismiss attempt is allowed for the current video. */
    static boolean allowsDismissAttempt(int attemptsSoFar) {
        return attemptsSoFar >= 0 && attemptsSoFar < MAX_DISMISS_ATTEMPTS_PER_VIDEO;
    }

    static Set<String> dismissLabelsForTest() {
        return DISMISS_LABELS;
    }
}

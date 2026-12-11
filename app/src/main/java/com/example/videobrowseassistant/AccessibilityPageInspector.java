package com.example.videobrowseassistant;

import android.view.accessibility.AccessibilityNodeInfo;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/** Bounded, read-only page inspection. It never clicks, focuses, types, or retains raw text. */
final class AccessibilityPageInspector {
    private static final int MAX_NODES = 180;
    private static final int MAX_DEPTH = 10;
    private static final int MAX_CHILDREN = 28;
    private static final int MAX_IDENTITY_TEXTS = 10;
    private static final int MAX_LABEL_CHARS = 48;

    private AccessibilityPageInspector() {
    }

    static PageStateClassifier.Result inspect(AccessibilityNodeInfo root, String expectedPackage) {
        if (root == null) {
            return PageStateClassifier.waiting("active accessibility root unavailable during window transition");
        }
        String rootPackage = root.getPackageName() == null ? "" : root.getPackageName().toString();
        if (expectedPackage == null || expectedPackage.isEmpty()
                || !expectedPackage.equals(rootPackage)) {
            return PageStateClassifier.waiting("active root package mismatch during window transition: expected="
                    + expectedPackage + ", actual=" + rootPackage);
        }
        if (!root.isVisibleToUser()) {
            return PageStateClassifier.waiting("active root node is not visible during window transition");
        }
        // getRootInActiveWindow() is already scoped to the active accessibility window.
        // AccessibilityNodeInfo.getWindow() is null on some OEM/system combinations unless
        // interactive-window retrieval is enabled, so do not reject a valid active root for that.
        Collector collector = new Collector(expectedPackage);
        if (!collector.walk(root, 0)) {
            collector.partial = true;
        }
        String contentId = collector.identity();
        PageStateClassifier.Signals signals = new PageStateClassifier.Signals(
                collector.packageMatches, true, collector.partial, collector.dialog,
                collector.login, collector.security, collector.networkError, collector.loading,
                collector.profile, collector.comment, collector.playback, collector.social,
                collector.editable, collector.scrollable, contentId, collector.visited);
        return PageStateClassifier.classify(signals);
    }

    private static final class Collector {
        final String target;
        final StringBuilder shape = new StringBuilder();
        final Set<String> identityTexts = new LinkedHashSet<>();
        int visited;
        int editable;
        int scrollable;
        boolean partial;
        boolean packageMatches = true;
        boolean dialog;
        boolean login;
        boolean security;
        boolean networkError;
        boolean loading;
        boolean profile;
        boolean comment;
        boolean playback;
        boolean social;

        Collector(String target) {
            this.target = target;
        }

        boolean walk(AccessibilityNodeInfo node, int depth) {
            if (node == null || depth > MAX_DEPTH || visited >= MAX_NODES) {
                partial = true;
                return false;
            }
            if (!node.isVisibleToUser()) {
                return true;
            }
            visited++;
            CharSequence packageName = node.getPackageName();
            if (packageName == null || !target.contentEquals(packageName)) {
                packageMatches = false;
                partial = true;
                return false;
            }
            if (node.isPassword()) {
                security = true;
                return true;
            }
            CharSequence className = node.getClassName();
            String classLabel = className == null ? "" : className.toString();
            if (classLabel.contains("AlertDialog") || classLabel.endsWith("Dialog")) {
                dialog = true;
            }
            if (node.isEditable()) {
                editable++;
            }
            if (node.isScrollable()) {
                scrollable++;
            }
            shape.append(bucket(classLabel)).append(':')
                    .append(node.isClickable() ? 'c' : '-')
                    .append(node.isScrollable() ? 's' : '-')
                    .append(node.isEditable() ? 'e' : '-').append(';');

            boolean semanticControl = node.isClickable() || node.isCheckable();
            CharSequence description = semanticControl ? node.getContentDescription() : null;
            CharSequence text = node.isEditable() ? null : node.getText();
            if (semanticControl) {
                observeLabel(description);
                observeLabel(text);
            }
            if (text != null && text.length() <= MAX_LABEL_CHARS) {
                String normalized = normalize(text);
                if (!normalized.isEmpty() && !isControlLabel(normalized)
                        && identityTexts.size() < MAX_IDENTITY_TEXTS) {
                    identityTexts.add(normalized);
                }
            }
            int children = node.getChildCount();
            if (children > MAX_CHILDREN) {
                partial = true;
                return false;
            }
            for (int i = 0; i < children; i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child == null) {
                    partial = true;
                    continue;
                }
                try {
                    if (!walk(child, depth + 1)) {
                        return false;
                    }
                } finally {
                    ContentScanner.recycle(child);
                }
            }
            return true;
        }

        void observeLabel(CharSequence raw) {
            String value = normalize(raw);
            if (value.isEmpty()) {
                return;
            }
            switch (value) {
                case "登录":
                case "注册":
                case "立即登录":
                case "登录后继续":
                case "sign in":
                case "log in":
                    login = true;
                    break;
                case "验证码":
                case "安全验证":
                case "人机验证":
                case "拖动滑块":
                case "完成验证":
                case "captcha":
                case "security check":
                case "verify you're human":
                    security = true;
                    break;
                case "网络错误":
                case "网络异常":
                case "连接失败":
                case "加载失败":
                case "请检查网络":
                case "重试":
                case "network error":
                case "connection failed":
                case "retry":
                    networkError = true;
                    break;
                case "加载中":
                case "正在加载":
                case "刷新中":
                case "loading":
                    loading = true;
                    break;
                case "个人主页":
                case "编辑资料":
                case "个人资料":
                case "我的主页":
                case "my profile":
                case "edit profile":
                    profile = true;
                    break;
                case "评论":
                case "查看评论":
                case "打开评论":
                case "全部评论":
                case "comments":
                case "view comments":
                case "comment":
                    comment = true;
                    break;
                case "播放视频":
                case "暂停视频":
                case "播放":
                case "暂停":
                case "play video":
                case "pause video":
                case "play":
                case "pause":
                    playback = true;
                    break;
                case "点赞":
                case "喜欢":
                case "已点赞":
                case "未点赞":
                case "赞":
                case "分享":
                case "收藏":
                case "已收藏":
                case "未收藏":
                case "like":
                case "liked":
                case "share":
                case "favorite":
                case "saved":
                    social = true;
                    break;
                default:
                    // Real feeds often append counts ("点赞 1.2万", "评论 328").
                    if (startsWithKeyword(value, "评论", "查看评论", "打开评论", "全部评论",
                            "comments", "view comments", "comment")) {
                        comment = true;
                    } else if (startsWithKeyword(value, "点赞", "喜欢", "已点赞", "未点赞", "赞",
                            "分享", "收藏", "已收藏", "未收藏", "like", "liked", "share",
                            "favorite", "saved")) {
                        social = true;
                    } else if (startsWithKeyword(value, "播放视频", "暂停视频", "播放", "暂停",
                            "play video", "pause video", "play", "pause")) {
                        playback = true;
                    }
                    break;
            }
        }

        String identity() {
            // Truncated trees are common on real feeds; keep texts when present.
            if (identityTexts.isEmpty() || !packageMatches) {
                return "";
            }
            StringBuilder value = new StringBuilder(shape);
            for (String text : identityTexts) {
                value.append('|').append(text);
            }
            try {
                byte[] digest = MessageDigest.getInstance("SHA-256")
                        .digest(value.toString().getBytes(StandardCharsets.UTF_8));
                StringBuilder out = new StringBuilder(64);
                for (byte item : digest) {
                    out.append(String.format(Locale.ROOT, "%02x", item & 0xff));
                }
                return out.toString();
            } catch (NoSuchAlgorithmException impossible) {
                return "";
            }
        }
    }

    private static String bucket(String name) {
        if (name.contains("TextView")) {
            return "text";
        }
        if (name.contains("Button")) {
            return "button";
        }
        if (name.contains("EditText")) {
            return "edit";
        }
        if (name.contains("Image")) {
            return "image";
        }
        if (name.contains("RecyclerView") || name.contains("ListView")
                || name.contains("ScrollView")) {
            return "list";
        }
        return "other";
    }

    private static boolean isControlLabel(String value) {
        switch (value) {
            case "播放视频":
            case "暂停视频":
            case "播放":
            case "暂停":
            case "点赞":
            case "喜欢":
            case "已点赞":
            case "未点赞":
            case "评论":
            case "查看评论":
            case "打开评论":
            case "分享":
            case "收藏":
            case "已收藏":
            case "未收藏":
            case "like":
            case "liked":
            case "comment":
            case "comments":
            case "share":
            case "favorite":
            case "saved":
                return true;
            default:
                return false;
        }
    }

    private static boolean startsWithKeyword(String value, String... keywords) {
        for (String keyword : keywords) {
            if (value.equals(keyword)
                    || value.startsWith(keyword + " ")
                    || value.startsWith(keyword + "·")
                    || value.startsWith(keyword + "：")
                    || value.startsWith(keyword + ":")) {
                return true;
            }
        }
        return false;
    }

    private static String normalize(CharSequence raw) {
        if (raw == null || raw.length() > MAX_LABEL_CHARS) {
            return "";
        }
        return raw.toString().trim().toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ");
    }
}

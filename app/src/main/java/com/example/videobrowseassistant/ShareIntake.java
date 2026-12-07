package com.example.videobrowseassistant;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Local, untrusted share text. A link host is a hint, never proof of a video page. */
final class ShareIntake {
    static final int MAX_INPUT = 4096;
    private static final Pattern URL = Pattern.compile(
            "(?i)https?://[^\\s<>\\\"，。！？；、（）【】《》]+");

    enum Kind {
        TEXT,
        LINK_ONLY,
        EMPTY,
        TOO_LARGE,
        DEFERRED_PLATFORM
    }

    final Kind kind;
    final String note;
    final String displayText;
    final Platform hint;
    final boolean ambiguous;

    private ShareIntake(Kind kind, String note, String displayText, Platform hint, boolean ambiguous) {
        this.kind = kind;
        this.note = note;
        this.displayText = displayText;
        this.hint = hint;
        this.ambiguous = ambiguous;
    }

    static ShareIntake parse(CharSequence input) {
        if (input == null || input.length() == 0) {
            return empty(Kind.EMPTY);
        }
        if (input.length() > MAX_INPUT) {
            return empty(Kind.TOO_LARGE);
        }
        String clean = input.toString().replaceAll("[\\p{Cc}\\p{Cf}]", " ").trim();
        if (clean.isEmpty()) {
            return empty(Kind.EMPTY);
        }
        Matcher matcher = URL.matcher(clean);
        Platform found = null;
        boolean conflict = false;
        boolean hasLink = false;
        while (matcher.find()) {
            hasLink = true;
            Platform next = hostHint(matcher.group());
            if (next != null) {
                if (PreviewPlatformPolicy.readiness(next.packageName)
                        == PreviewPlatformPolicy.Readiness.UNSUPPORTED) {
                    return empty(Kind.DEFERRED_PLATFORM);
                }
                if (found != null && found != next) {
                    conflict = true;
                }
                found = next;
            }
        }
        String note = URL.matcher(clean).replaceAll(" ").replaceAll("\\s+", " ").trim();
        note = InteractionSession.normalize(note, InteractionSession.MAX_CONTEXT_CHARS);
        String preview = InteractionSession.normalize(clean, 1000);
        return new ShareIntake(note.isEmpty() && hasLink ? Kind.LINK_ONLY : Kind.TEXT,
                note, preview, conflict ? null : found, conflict);
    }

    private static ShareIntake empty(Kind kind) {
        return new ShareIntake(kind, "", "", null, false);
    }

    private static Platform hostHint(String text) {
        try {
            URI uri = URI.create(text);
            if (uri.getUserInfo() != null || uri.getHost() == null
                    || uri.getPort() != -1 && uri.getPort() != 443) {
                return null;
            }
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            switch (host) {
                case "douyin.com":
                case "www.douyin.com":
                case "v.douyin.com":
                    return Platform.DOUYIN;
                case "kuaishou.com":
                case "www.kuaishou.com":
                case "v.kuaishou.com":
                    return Platform.KUAISHOU;
                case "xiaohongshu.com":
                case "www.xiaohongshu.com":
                case "xhslink.com":
                    return Platform.REDNOTE;
                case "bilibili.com":
                case "www.bilibili.com":
                case "m.bilibili.com":
                case "b23.tv":
                    return Platform.BILIBILI;
                case "channels.weixin.qq.com":
                case "weixin.qq.com":
                case "mp.weixin.qq.com":
                    return Platform.WECHAT_CHANNELS;
                default:
                    return null;
            }
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}

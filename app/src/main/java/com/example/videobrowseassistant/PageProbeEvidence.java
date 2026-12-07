package com.example.videobrowseassistant;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Produces one explicitly user-labelled record for the offline evidence audit, not an approval. */
final class PageProbeEvidence {
    private PageProbeEvidence() {
    }

    static String platformKey(String target) {
        Platform platform = Platform.fromPackage(target);
        if (platform == null) {
            return "";
        }
        switch (platform) {
            case DOUYIN:
                return "douyin";
            case KUAISHOU:
                return "kuaishou";
            case REDNOTE:
                return "xiaohongshu";
            case WECHAT_CHANNELS:
                return "wechat_channels";
            default:
                return "";
        }
    }

    static boolean exportable(PageStructure value) {
        return value != null && !value.synthetic && !value.partial && value.nodes > 0
                && value.nodes <= PageStructure.MAX_NODES && !platformKey(value.target).isEmpty()
                && value.version != null && value.version.matches("[A-Za-z0-9._+() -]{1,80}")
                && value.fingerprint != null && value.fingerprint.matches("[a-f0-9]{64}");
    }

    static String[] kinds(String target) {
        String key = platformKey(target);
        switch (key) {
            case "douyin":
            case "kuaishou":
                return new String[]{"video", "chat", "payment", "login", "system_dialog", "live", "unknown"};
            case "xiaohongshu":
                return new String[]{"video", "chat", "payment", "login", "system_dialog", "non_video", "unknown"};
            case "wechat_channels":
                return new String[]{"video", "chat", "group_chat", "payment", "login", "system_dialog",
                        "moments", "article", "settings", "unknown"};
            default:
                return new String[0];
        }
    }

    static String export(PageStructure value, String kind, boolean userReviewed) throws JSONException {
        if (!userReviewed || !exportable(value)) {
            return "";
        }
        boolean validKind = false;
        for (String allowed : kinds(value.target)) {
            if (allowed.equals(kind)) {
                validKind = true;
                break;
            }
        }
        if (!validKind) {
            return "";
        }
        JSONObject item = new JSONObject();
        item.put("platform", platformKey(value.target));
        item.put("version", value.version);
        item.put("kind", kind);
        item.put("fingerprint", value.fingerprint);
        item.put("origin", "user_attested");
        item.put("reviewed", true);
        return new JSONArray().put(item).toString();
    }
}

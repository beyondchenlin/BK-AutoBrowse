package com.example.videobrowseassistant;

/**
 * Recognizes an OEM "allow this app to open another app" prompt that can sit in front of
 * Xiaohongshu after a switch. Only the allow / open button is a click target, and only when
 * the prompt text is about opening the current target platform.
 *
 * <p>Generic permission prompts (location, notifications) do not match, because they do not
 * say that one app wants to open the target.</p>
 */
final class AssociatedLaunchPromptPolicy {
    private AssociatedLaunchPromptPolicy() {
    }

    static boolean looksLikeOpenTargetPrompt(String visibleText, String targetLabel) {
        if (visibleText == null || targetLabel == null) {
            return false;
        }
        String compact = visibleText.replaceAll("\\s+", "");
        String label = targetLabel.replaceAll("\\s+", "");
        if (compact.isEmpty() || label.isEmpty() || !compact.contains(label)) {
            return false;
        }
        return compact.contains("想要打开")
                || compact.contains("请求打开")
                || compact.contains("关联启动")
                || compact.contains("启动" + label)
                || compact.contains("打开" + label);
    }

    static boolean isAllowOpenButton(String label) {
        if (label == null) {
            return false;
        }
        String normalized = label.replaceAll("\\s+", "").trim();
        return "允许".equals(normalized)
                || "始终允许".equals(normalized)
                || "允许打开".equals(normalized);
    }
}

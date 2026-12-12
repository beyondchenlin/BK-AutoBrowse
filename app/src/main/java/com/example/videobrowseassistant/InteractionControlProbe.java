package com.example.videobrowseassistant;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Pattern;

/** Collects static view metadata for a manually requested, local inspection. */
final class InteractionControlProbe {
    private static final int MAX_CONTROLS = 24;
    private static final Pattern RESOURCE_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]{0,79}");
    private final String prefix;
    private final String target;
    private final Rect window;
    private final Set<String> controls = new LinkedHashSet<>();
    private final Rect bounds = new Rect();
    private boolean limited;

    InteractionControlProbe(String target, Rect window) {
        this.target = target;
        prefix = target + ":id/";
        this.window = new Rect(window);
    }

    void observe(AccessibilityNodeInfo node, CharSequence description, CharSequence state) {
        String viewId = node.getViewIdResourceName();
        if (viewId == null || !viewId.startsWith(prefix)) {
            return;
        }
        String name = viewId.substring(prefix.length());
        if (!RESOURCE_NAME.matcher(name).matches()) {
            return;
        }
        node.getBoundsInScreen(bounds);
        if (window.isEmpty() || !bounds.intersect(window)) {
            return;
        }
        boolean click = node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
        EngagementLabels.Control semantic = EngagementLabels.classifyForPackage(target, description, state);
        String checked = node.isCheckable() ? (node.isChecked() ? "on" : "off") : "-";
        String entry = name + " x=" + percent(bounds.centerX() - window.left, window.width())
                + " y=" + percent(bounds.centerY() - window.top, window.height())
                + " w=" + percent(bounds.width(), window.width())
                + " h=" + percent(bounds.height(), window.height())
                + " click=" + (click ? 1 : 0)
                + " enabled=" + (node.isEnabled() ? 1 : 0)
                + " checked=" + checked + " selected=" + (node.isSelected() ? 1 : 0)
                + " kind=" + semantic.kind + " state=" + semantic.state;
        if (controls.size() < MAX_CONTROLS) {
            controls.add(entry);
        } else if (!controls.contains(entry)) {
            limited = true;
        }
    }

    String describe() {
        return "控件数 " + controls.size() + (limited ? "（已达到采样上限）" : "")
                + "，位置和尺寸为窗口百分比。\n" + String.join("\n", controls);
    }

    private static int percent(int value, int size) {
        return (int) (100L * value / size);
    }
}

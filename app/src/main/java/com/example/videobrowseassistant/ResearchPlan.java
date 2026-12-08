package com.example.videobrowseassistant;

import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Immutable local research plan. Persistence never creates an active session. */
final class ResearchPlan {
    static final String KEY = "research_plan_v1";
    static final int MAX_TOTAL = 100;
    private final List<String> order;
    private final Map<String, Integer> quotas;

    private ResearchPlan(List<String> order, Map<String, Integer> quotas) {
        this.order = Collections.unmodifiableList(new ArrayList<>(order));
        this.quotas = Collections.unmodifiableMap(new LinkedHashMap<>(quotas));
    }

    static ResearchPlan empty() {
        Map<String, Integer> values = new LinkedHashMap<>();
        for (Platform platform : PreviewPlatformPolicy.researchPlatforms()) {
            values.put(platform.packageName, SessionKeys.DEFAULT_VIDEOS_PER_APP);
        }
        return new ResearchPlan(Collections.emptyList(), values);
    }

    static ResearchPlan load(SharedPreferences preferences) {
        Map<String, ?> stored = preferences.getAll();
        if (stored.containsKey(KEY)) {
            Object value = stored.get(KEY);
            return value instanceof String ? decode((String) value) : empty();
        }
        // One-way compatibility: an explicitly empty selection is never replaced by the legacy target.
        Object selection = stored.containsKey(SessionKeys.SELECTED_PACKAGES)
                ? stored.get(SessionKeys.SELECTED_PACKAGES) : stored.get(SessionKeys.TARGET_PACKAGE);
        Object count = stored.get(SessionKeys.TASK_VIDEO_COUNT);
        int quota = count instanceof Integer ? SessionTaskQueue.clampQuota((Integer) count,
                SessionTaskQueue.MIN_TASK_QUOTA, SessionTaskQueue.MAX_TASK_QUOTA)
                : SessionKeys.DEFAULT_VIDEOS_PER_APP;
        ResearchPlan plan = empty();
        for (String name : SessionTaskQueue.parse(selection instanceof String ? (String) selection : "")) {
            if (plan.quotas.containsKey(name)) {
                plan = plan.withQuota(name, quota).withSelected(name, true);
            }
        }
        return plan;
    }

    boolean save(SharedPreferences preferences, String terms) {
        return save(preferences, terms, preferences.getString(ContentTargeting.KEY_EXCLUDE_TERMS, ""));
    }

    boolean save(SharedPreferences preferences, String terms, String excludeTerms) {
        if (!withinBudget()) {
            return false;
        }
        return preferences.edit().putString(KEY, encode())
                .putString(ContentTargeting.KEY_INCLUDE_TERMS, ContentTargeting.sanitizeTerms(terms))
                .putString(ContentTargeting.KEY_EXCLUDE_TERMS, ContentTargeting.sanitizeTerms(excludeTerms))
                .commit();
    }

    List<String> order() {
        return order;
    }

    int quota(String name) {
        Integer value = quotas.get(name);
        return value == null ? 0 : value;
    }

    int total() {
        int result = 0;
        for (String name : order) {
            result += quota(name);
        }
        return result;
    }

    boolean withinBudget() {
        return total() <= MAX_TOTAL;
    }

    ResearchPlan withSelected(String name, boolean selected) {
        if (!quotas.containsKey(name) || order.contains(name) == selected) {
            return this;
        }
        List<String> next = new ArrayList<>(order);
        if (selected) {
            next.add(name);
        } else {
            next.remove(name);
        }
        return new ResearchPlan(next, quotas);
    }

    ResearchPlan withQuota(String name, int quota) {
        if (!quotas.containsKey(name) || quota < SessionTaskQueue.MIN_TASK_QUOTA
                || quota > SessionTaskQueue.MAX_TASK_QUOTA) {
            return this;
        }
        Map<String, Integer> next = new LinkedHashMap<>(quotas);
        next.put(name, quota);
        return new ResearchPlan(order, next);
    }

    ResearchPlan moveFirst(String name) {
        if (!order.contains(name)) {
            return this;
        }
        List<String> next = new ArrayList<>(order);
        next.remove(name);
        next.add(0, name);
        return new ResearchPlan(next, quotas);
    }

    int uniformQuota() {
        if (order.isEmpty()) {
            return 0;
        }
        int first = quota(order.get(0));
        for (String name : order) {
            if (quota(name) != first) {
                return 0;
            }
        }
        return first;
    }

    String encode() {
        List<String> values = new ArrayList<>();
        for (Platform platform : PreviewPlatformPolicy.researchPlatforms()) {
            values.add(platform.packageName + "=" + quota(platform.packageName));
        }
        return "1|" + SessionTaskQueue.serialize(order) + "|" + String.join(",", values);
    }

    static ResearchPlan decode(String raw) {
        if (raw == null || raw.length() > 1024) {
            return empty();
        }
        String[] parts = raw.split("\\|", -1);
        if (parts.length != 3 || !"1".equals(parts[0])) {
            return empty();
        }
        ResearchPlan plan = empty();
        String[] values = parts[2].split(",", -1);
        if (values.length != plan.quotas.size()) {
            return empty();
        }
        Map<String, Integer> counts = new LinkedHashMap<>();
        try {
            for (String value : values) {
                String[] pair = value.split("=", -1);
                if (pair.length != 2 || !plan.quotas.containsKey(pair[0]) || counts.containsKey(pair[0])) {
                    return empty();
                }
                int quota = Integer.parseInt(pair[1]);
                if (quota < SessionTaskQueue.MIN_TASK_QUOTA || quota > SessionTaskQueue.MAX_TASK_QUOTA) {
                    return empty();
                }
                counts.put(pair[0], quota);
            }
        } catch (NumberFormatException invalid) {
            return empty();
        }
        List<String> selected = SessionTaskQueue.parse(parts[1]);
        if (!SessionTaskQueue.serialize(selected).equals(parts[1]) || !counts.keySet().containsAll(selected)) {
            return empty();
        }
        ResearchPlan result = new ResearchPlan(selected, counts);
        return result.withinBudget() ? result : empty();
    }
}

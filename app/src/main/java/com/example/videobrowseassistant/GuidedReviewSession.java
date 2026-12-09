package com.example.videobrowseassistant;

/**
 * User-controlled checklist for reviewing public content. Does not schedule gestures, launch apps,
 * capture pages, count video views, or mutate platform accounts. The plan is frozen at start.
 */
final class GuidedReviewSession {
    enum Status { IDLE, ACTIVE, PAUSED, COMPLETED, STOPPED }

    private ResearchPlan plan = ResearchPlan.empty();
    private Status status = Status.IDLE;
    private int completed;
    private String includeTerms = "";
    private String excludeTerms = "";

    boolean start(ResearchPlan saved, String include, String exclude) {
        if (inProgress() || saved == null || saved.order().isEmpty() || !saved.withinBudget()) {
            return false;
        }
        plan = saved;
        includeTerms = ContentTargeting.sanitizeTerms(include);
        excludeTerms = ContentTargeting.sanitizeTerms(exclude);
        completed = 0;
        status = Status.ACTIVE;
        return true;
    }

    boolean inProgress() {
        return status == Status.ACTIVE || status == Status.PAUSED;
    }

    boolean active() {
        return status == Status.ACTIVE;
    }

    Status status() {
        return status;
    }

    int completed() {
        return completed;
    }

    int platformCount() {
        return plan.order().size();
    }

    String currentPackage() {
        return inProgress() && completed < platformCount() ? plan.order().get(completed) : "";
    }

    int referenceQuota() {
        return plan.quota(currentPackage());
    }

    String includeTerms() {
        return includeTerms;
    }

    String excludeTerms() {
        return excludeTerms;
    }

    boolean pause() {
        if (!active()) {
            return false;
        }
        status = Status.PAUSED;
        return true;
    }

    boolean resume() {
        if (status != Status.PAUSED) {
            return false;
        }
        status = Status.ACTIVE;
        return true;
    }

    boolean completeCurrent(String expectedPackage) {
        if (!active() || expectedPackage == null || !expectedPackage.equals(currentPackage())) {
            return false;
        }
        completed++;
        if (completed == platformCount()) {
            status = Status.COMPLETED;
        }
        return true;
    }

    boolean stop() {
        if (!inProgress()) {
            return false;
        }
        status = Status.STOPPED;
        return true;
    }

    String encodePlan() {
        return plan.encode();
    }

    /** Restored sessions always require a fresh user resume; never replay a launch or inspection. */
    void restore(String encoded, String include, String exclude, int count, String savedStatus) {
        ResearchPlan restored = ResearchPlan.decode(encoded);
        if (restored.order().isEmpty() || count < 0 || count > restored.order().size()) {
            return;
        }
        Status previous;
        try {
            previous = Status.valueOf(savedStatus == null ? "" : savedStatus);
        } catch (IllegalArgumentException invalid) {
            return;
        }
        if (previous == Status.IDLE
                || (previous == Status.COMPLETED) != (count == restored.order().size())) {
            return;
        }
        plan = restored;
        completed = count;
        includeTerms = ContentTargeting.sanitizeTerms(include);
        excludeTerms = ContentTargeting.sanitizeTerms(exclude);
        status = previous == Status.ACTIVE || previous == Status.PAUSED
                ? Status.PAUSED : previous;
    }
}

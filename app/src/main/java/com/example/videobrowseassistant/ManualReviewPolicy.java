package com.example.videobrowseassistant;

/** User-reported observations are not independent observations of an external application. */
final class ManualReviewPolicy {
    enum Observation {
        UNKNOWN,
        PRESENT,
        ABSENT
    }

    private ManualReviewPolicy() {
    }

    static Observation reportedStatus(boolean confirmedCurrentContent, int position) {
        if (!confirmedCurrentContent) {
            return Observation.UNKNOWN;
        }
        if (position == 1) {
            return Observation.PRESENT;
        }
        if (position == 2) {
            return Observation.ABSENT;
        }
        return Observation.UNKNOWN;
    }

    static boolean canReview(String packageName, String notes, boolean confirmed) {
        return confirmed
                && PreviewPlatformPolicy.readiness(packageName) != PreviewPlatformPolicy.Readiness.UNSUPPORTED
                && InteractionSession.normalize(notes, InteractionSession.MAX_CONTEXT_CHARS).length() >= 8;
    }

    static boolean canCopyDraft(String packageName, String notes, boolean confirmed, String draft) {
        String normalized = InteractionSession.normalize(draft, InteractionSession.MAX_DRAFT_CHARS);
        return canReview(packageName, notes, confirmed)
                && draft != null && draft.trim().length() <= InteractionSession.MAX_DRAFT_CHARS
                && !normalized.isEmpty() && !SafetyTerms.isUnsafeForOutput(normalized);
    }
}

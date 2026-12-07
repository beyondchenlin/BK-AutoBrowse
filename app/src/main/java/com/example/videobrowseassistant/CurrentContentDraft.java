package com.example.videobrowseassistant;

/** A single editable question based only on content the user has personally confirmed. */
final class CurrentContentDraft {
    private CurrentContentDraft() {
    }

    static String suggest(String notes) {
        String clean = InteractionSession.normalize(notes, InteractionSession.MAX_CONTEXT_CHARS);
        if (clean.length() < 8 || SafetyTerms.isUnsafeForOutput(clean)) {
            return "";
        }
        String anchor = InteractionSession.normalize(clean, 32);
        if (clean.length() > anchor.length()) {
            anchor += "…";
        }
        String draft = "想请教一下，关于“" + anchor + "”，还有哪些具体细节值得了解？";
        return SafetyTerms.isUnsafeForOutput(draft) ? "" : draft;
    }

    /** Copying is one-time and bound to the exact content, draft, and review generation. */
    static final class Approval {
        private static final long MAX_AGE_MS = 60_000L;
        private final String target;
        private final String notes;
        private final String draft;
        private final long revision;
        private final long created;
        private boolean used;

        Approval(String target, String notes, String draft, long revision, long created) {
            this.target = target;
            this.notes = notes;
            this.draft = draft;
            this.revision = revision;
            this.created = created;
        }

        boolean consume(String currentTarget, String currentNotes, String currentDraft,
                        long currentRevision, boolean confirmed, long now) {
            if (used) {
                return false;
            }
            used = true;
            return now >= created && now - created < MAX_AGE_MS && revision == currentRevision
                    && target.equals(currentTarget) && notes.equals(currentNotes)
                    && draft.equals(currentDraft)
                    && ManualReviewPolicy.canCopyDraft(currentTarget, currentNotes, confirmed, currentDraft);
        }
    }
}

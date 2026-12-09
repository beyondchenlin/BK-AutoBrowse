package com.example.videobrowseassistant;

import android.app.AlertDialog;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Controls a local review checklist; every external app opening requires an explicit tap. */
final class GuidedReviewCard {
    final LinearLayout card;
    private final MainActivity activity;
    private final GuidedReviewSession session;
    private final UiKit ui;
    private final TextView status;
    private final TextView guidance;
    private final Button open;
    private final Button check;
    private final Button complete;
    private final Button pause;
    private final Button stop;

    GuidedReviewCard(MainActivity activity, GuidedReviewSession session) {
        this.activity = activity;
        this.session = session;
        ui = activity.ui();
        card = ui.card();
        card.setId(R.id.guided_review_card);
        card.addView(ui.sectionTitle(R.string.guided_title), ui.matchWrap(0));
        status = ui.text("", 17, R.color.text_primary);
        status.setId(R.id.guided_status);
        status.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        card.addView(status, ui.matchWrap(8));
        guidance = ui.text("", 14, R.color.text_secondary);
        card.addView(guidance, ui.matchWrap(8));
        card.addView(ui.hint(R.string.guided_manual_notice), ui.matchWrap(8));
        open = ui.primaryButton(R.string.guided_open);
        open.setId(R.id.guided_open);
        open.setOnClickListener(v -> activity.openGuidedCurrent());
        card.addView(open, ui.matchWrap(12));
        check = ui.secondaryButton(R.string.guided_check);
        check.setId(R.id.guided_check);
        check.setOnClickListener(v -> activity.checkGuidedCurrent());
        card.addView(check, ui.matchWrap(8));
        complete = ui.secondaryButton(R.string.guided_complete);
        complete.setId(R.id.guided_complete);
        complete.setOnClickListener(v -> confirmCompletion());
        card.addView(complete, ui.matchWrap(8));
        LinearLayout controls = ui.row();
        pause = ui.secondaryButton(R.string.action_pause_browsing);
        pause.setId(R.id.guided_pause);
        pause.setOnClickListener(v -> activity.toggleGuidedPause());
        controls.addView(pause, ui.weighted(8));
        stop = ui.secondaryButton(R.string.action_stop_session);
        stop.setId(R.id.guided_stop);
        stop.setOnClickListener(v -> activity.stopGuidedReview());
        controls.addView(stop, ui.weighted());
        card.addView(controls, ui.matchWrap(8));
        refresh();
    }

    private void confirmCompletion() {
        if (!session.active()) {
            return;
        }
        String current = session.currentPackage();
        new AlertDialog.Builder(activity)
                .setTitle(R.string.guided_complete)
                .setMessage(activity.getString(R.string.guided_complete_confirm,
                        TaskPage.platformName(activity, current)))
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.clean_continue, (dialog, which) ->
                        activity.completeGuidedCurrent(current))
                .show();
    }

    void refresh() {
        boolean active = session.active();
        boolean inProgress = session.inProgress();
        int label;
        switch (session.status()) {
            case ACTIVE:
                label = R.string.guided_active;
                break;
            case PAUSED:
                label = R.string.guided_paused;
                break;
            case COMPLETED:
                label = R.string.guided_completed;
                break;
            case STOPPED:
                label = R.string.guided_stopped;
                break;
            default:
                label = R.string.guided_title;
                break;
        }
        status.setText(activity.getString(R.string.guided_progress,
                activity.getString(label), session.completed(), session.platformCount()));
        if (inProgress) {
            guidance.setText(activity.getString(R.string.guided_current,
                    TaskPage.platformName(activity, session.currentPackage()),
                    session.referenceQuota(),
                    session.includeTerms().isEmpty() ? activity.getString(R.string.guided_no_terms)
                            : session.includeTerms(),
                    session.excludeTerms().isEmpty() ? activity.getString(R.string.guided_no_terms)
                            : session.excludeTerms()));
        } else {
            guidance.setText(R.string.guided_finished_hint);
        }
        UiKit.setVisible(open, inProgress);
        UiKit.setVisible(check, inProgress);
        UiKit.setVisible(complete, inProgress);
        UiKit.setVisible(pause, inProgress);
        UiKit.setVisible(stop, inProgress);
        pause.setText(active ? R.string.action_pause_browsing : R.string.notification_action_resume);
        ui.setEnabledLook(open, active);
        ui.setEnabledLook(check, active);
        ui.setEnabledLook(complete, active);
    }
}

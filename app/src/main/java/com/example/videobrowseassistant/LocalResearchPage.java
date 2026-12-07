package com.example.videobrowseassistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.SystemClock;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

/** A single-content, local research worksheet. No accessibility reads or external clicks. */
final class LocalResearchPage {
    final LinearLayout card;
    private final Activity activity;
    private final PageHost host;
    private final UiKit ui;
    private final Platform[] platforms = PreviewPlatformPolicy.researchPlatforms();
    private final Spinner platform;
    private final EditText notes;
    private final EditText topic;
    private final EditText draft;
    private final CheckBox confirmed;
    private final Spinner like;
    private final Spinner favorite;
    private final TextView observations;
    private final TextView relevance;
    private final TextView shareSource;
    private final Button generate;
    private final Button copy;
    private boolean resetting;
    private long reviewRevision;

    LocalResearchPage(Activity activity, PageHost host) {
        this.activity = activity;
        this.host = host;
        this.ui = host.ui();
        card = ui.card();
        card.addView(ui.sectionTitle(R.string.review_title), ui.matchWrap(0));
        card.addView(ui.hint(R.string.review_intro), ui.matchWrap(7));
        String[] labels = new String[platforms.length];
        for (int i = 0; i < platforms.length; i++) {
            labels[i] = activity.getString(platforms[i].labelRes);
        }
        platform = makeSpinner(labels, R.string.review_platform);
        card.addView(ui.text(R.string.review_platform, 13, R.color.text_secondary), ui.matchWrap(12));
        card.addView(platform, ui.matchWrap(4));
        Button open = ui.secondaryButton(R.string.review_open_platform);
        open.setMinHeight(ui.dp(48));
        open.setOnClickListener(v -> {
            invalidateConfirmation();
            MainActivity.launchPlatform(activity, selectedPlatform());
        });
        card.addView(open, ui.matchWrap(8));
        card.addView(ui.hint(R.string.review_rule_pending), ui.matchWrap(7));
        shareSource = ui.hint(R.string.share_source_none);
        shareSource.setId(R.id.research_share_source);
        card.addView(shareSource, ui.matchWrap(7));

        card.addView(ui.text(R.string.review_note_label, 13, R.color.text_secondary), ui.matchWrap(14));
        notes = ui.editText(R.string.review_note_hint, false);
        notes.setMinLines(3);
        notes.setId(R.id.research_notes);
        notes.setSaveEnabled(false);
        card.addView(notes, ui.matchWrap(4));
        card.addView(ui.text(R.string.review_topic_label, 13, R.color.text_secondary), ui.matchWrap(12));
        topic = ui.editText(R.string.review_topic_hint, true);
        topic.setSaveEnabled(false);
        card.addView(topic, ui.matchWrap(4));
        relevance = ui.hint(R.string.review_match_idle);
        Button match = ui.secondaryButton(R.string.review_match);
        match.setMinHeight(ui.dp(48));
        match.setOnClickListener(v -> {
            ContentTargeting.Decision result = ContentTargeting.decide(notes.getText().toString(),
                    new ContentTargeting.Config(true, topic.getText().toString(), ""));
            relevance.setText(activity.getString(R.string.review_match_result, result.reason));
        });
        card.addView(match, ui.matchWrap(8));
        card.addView(relevance, ui.matchWrap(6));

        confirmed = new CheckBox(activity);
        confirmed.setText(R.string.review_confirm);
        confirmed.setTextColor(ui.color(R.color.text_primary));
        confirmed.setMinHeight(ui.dp(48));
        confirmed.setSaveEnabled(false);
        confirmed.setId(R.id.research_confirmed);
        card.addView(confirmed, ui.matchWrap(12));

        String[] states = new String[]{activity.getString(R.string.review_unknown),
                activity.getString(R.string.review_present), activity.getString(R.string.review_absent)};
        like = makeSpinner(states, R.string.review_like);
        favorite = makeSpinner(states, R.string.review_favorite);
        card.addView(ui.text(R.string.review_like, 13, R.color.text_secondary), ui.matchWrap(12));
        card.addView(like, ui.matchWrap(2));
        card.addView(ui.text(R.string.review_favorite, 13, R.color.text_secondary), ui.matchWrap(8));
        card.addView(favorite, ui.matchWrap(2));
        observations = ui.hint(R.string.review_no_verification);
        card.addView(observations, ui.matchWrap(7));

        card.addView(ui.text(R.string.review_draft_label, 13, R.color.text_secondary), ui.matchWrap(16));
        draft = ui.editText(R.string.review_draft_hint, false);
        draft.setId(R.id.research_draft);
        draft.setMinLines(2);
        draft.setSaveEnabled(false);
        card.addView(draft, ui.matchWrap(4));
        generate = ui.secondaryButton(R.string.review_generate);
        generate.setId(R.id.research_generate);
        generate.setMinHeight(ui.dp(48));
        generate.setOnClickListener(v -> chooseDraft());
        card.addView(generate, ui.matchWrap(8));
        copy = ui.primaryButton(R.string.review_copy);
        copy.setId(R.id.research_copy);
        copy.setMinHeight(ui.dp(48));
        copy.setOnClickListener(v -> reviewCopy());
        card.addView(copy, ui.matchWrap(8));
        Button clear = ui.secondaryButton(R.string.review_clear);
        clear.setMinHeight(ui.dp(48));
        clear.setOnClickListener(v -> clear());
        card.addView(clear, ui.matchWrap(8));

        platform.setOnItemSelectedListener(listener(this::invalidateConfirmation));
        like.setOnItemSelectedListener(listener(this::refresh));
        favorite.setOnItemSelectedListener(listener(this::refresh));
        notes.addTextChangedListener(UiKit.afterChange(value -> invalidateConfirmation()));
        topic.addTextChangedListener(UiKit.afterChange(value -> {
            reviewRevision++;
            relevance.setText(R.string.review_match_idle);
            draft.setText("");
            refresh();
        }));
        draft.addTextChangedListener(UiKit.afterChange(value -> {
            reviewRevision++;
            refresh();
        }));
        confirmed.setOnCheckedChangeListener((button, checked) -> {
            reviewRevision++;
            if (!checked && !resetting) {
                invalidateConfirmation();
            }
            refresh();
        });
        refresh();
    }

    private Spinner makeSpinner(String[] labels, int description) {
        Spinner spinner = new Spinner(activity);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(activity,
                android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setContentDescription(activity.getString(description));
        spinner.setMinimumHeight(ui.dp(48));
        spinner.setSaveEnabled(false);
        return spinner;
    }

    private static AdapterView.OnItemSelectedListener listener(Runnable action) {
        return new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                action.run();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
                action.run();
            }
        };
    }

    private String selectedPlatform() {
        int index = platform.getSelectedItemPosition();
        return index >= 0 && index < platforms.length ? platforms[index].packageName : "";
    }

    private void invalidateConfirmation() {
        if (resetting) {
            return;
        }
        resetting = true;
        reviewRevision++;
        confirmed.setChecked(false);
        like.setSelection(0);
        favorite.setSelection(0);
        draft.setText("");
        relevance.setText(R.string.review_match_idle);
        resetting = false;
        refresh();
    }

    void importShare(ShareIntake intake) {
        // Every new item clears the old note, draft and user-confirmed observations.
        clear();
        if (intake.hint != null) {
            for (int i = 0; i < platforms.length; i++) {
                if (platforms[i] == intake.hint) {
                    platform.setSelection(i);
                    break;
                }
            }
        }
        notes.setText(intake.note);
        invalidateConfirmation();
        String source = intake.hint == null ? activity.getString(R.string.share_source_unknown)
                : activity.getString(R.string.share_source_hint, activity.getString(intake.hint.labelRes));
        shareSource.setText(activity.getString(R.string.share_imported_source, source,
                intake.kind == ShareIntake.Kind.LINK_ONLY
                        ? activity.getString(R.string.share_link_only) : ""));
    }

    void clear() {
        notes.setText("");
        topic.setText("");
        shareSource.setText(R.string.share_source_none);
        invalidateConfirmation();
    }

    private void refresh() {
        if (resetting) {
            return;
        }
        boolean ready = ManualReviewPolicy.canReview(selectedPlatform(),
                notes.getText().toString(), confirmed.isChecked());
        like.setEnabled(ready);
        favorite.setEnabled(ready);
        ManualReviewPolicy.Observation l = ManualReviewPolicy.reportedStatus(ready,
                like.getSelectedItemPosition());
        ManualReviewPolicy.Observation f = ManualReviewPolicy.reportedStatus(ready,
                favorite.getSelectedItemPosition());
        observations.setText(activity.getString(R.string.review_observations,
                label(l), label(f)));
        ui.setEnabledLook(generate, ready);
        ui.setEnabledLook(copy, ManualReviewPolicy.canCopyDraft(selectedPlatform(),
                notes.getText().toString(), confirmed.isChecked(), draft.getText().toString()));
    }

    private String label(ManualReviewPolicy.Observation observation) {
        switch (observation) {
            case PRESENT:
                return activity.getString(R.string.review_present);
            case ABSENT:
                return activity.getString(R.string.review_absent);
            default:
                return activity.getString(R.string.review_unknown);
        }
    }

    private void chooseDraft() {
        if (!ManualReviewPolicy.canReview(selectedPlatform(),
                notes.getText().toString(), confirmed.isChecked())) {
            host.toast(R.string.review_confirm_first, true);
            return;
        }
        String candidate = CurrentContentDraft.suggest(notes.getText().toString());
        if (candidate.isEmpty()) {
            host.toast(R.string.observation_draft_unavailable, true);
            return;
        }
        draft.setText(candidate);
        host.toast(R.string.observation_draft_ready, false);
    }

    private void reviewCopy() {
        String text = draft.getText().toString();
        if (!ManualReviewPolicy.canCopyDraft(selectedPlatform(),
                notes.getText().toString(), confirmed.isChecked(), text)) {
            host.toast(R.string.review_copy_rejected, true);
            return;
        }
        CurrentContentDraft.Approval approval = new CurrentContentDraft.Approval(selectedPlatform(),
                notes.getText().toString(), text, reviewRevision, SystemClock.elapsedRealtime());
        new AlertDialog.Builder(activity).setTitle(R.string.review_copy_title)
                .setMessage(activity.getString(R.string.observation_copy_review,
                        InteractionSession.normalize(notes.getText().toString(),
                                InteractionSession.MAX_CONTEXT_CHARS), text))
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.review_copy, (dialog, which) -> {
                    if (!approval.consume(selectedPlatform(), notes.getText().toString(),
                            draft.getText().toString(), reviewRevision, confirmed.isChecked(),
                            SystemClock.elapsedRealtime())) {
                        host.toast(R.string.review_copy_rejected, true);
                        return;
                    }
                    ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(
                            Context.CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(ClipData.newPlainText(
                                activity.getString(R.string.review_draft_label), text));
                        host.toast(R.string.review_copied, true);
                    } else {
                        host.toast(R.string.toast_clipboard_unavailable, true);
                    }
                }).show();
    }
}

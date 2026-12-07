package com.example.videobrowseassistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.SystemClock;
import android.provider.Settings;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import org.json.JSONException;

/** Explicitly user-initiated structural diagnostics. No automated actions against other apps. */
final class PageProbePage {
    final LinearLayout card;
    private final Activity activity;
    private final PageHost host;
    private final UiKit ui;
    private final PageProbeState state = ReadOnlyPageProbeService.STATE;
    private final Platform[] platforms = PreviewPlatformPolicy.researchPlatforms();
    private final Spinner target;
    private final TextView serviceState;
    private final TextView captureState;
    private final TextView detail;
    private final Button arm;
    private final Button selfTest;
    private final Button negativeTest;
    private final Button export;

    PageProbePage(Activity activity, PageHost host) {
        this.activity = activity;
        this.host = host;
        this.ui = host.ui();
        card = ui.card();
        card.addView(ui.sectionTitle(R.string.probe_title), ui.matchWrap(0));
        card.addView(ui.hint(R.string.probe_intro), ui.matchWrap(7));
        serviceState = ui.badge(R.string.probe_disconnected, 12);
        card.addView(serviceState, ui.matchWrap(8));
        Button settings = ui.secondaryButton(R.string.probe_enable);
        settings.setMinHeight(ui.dp(48));
        settings.setOnClickListener(v -> openSettings());
        card.addView(settings, ui.matchWrap(8));

        String[] labels = new String[platforms.length];
        for (int i = 0; i < platforms.length; i++) {
            labels[i] = activity.getString(platforms[i].labelRes);
        }
        target = new Spinner(activity);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(activity,
                android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        target.setAdapter(adapter);
        target.setMinimumHeight(ui.dp(48));
        target.setContentDescription(activity.getString(R.string.probe_target));
        card.addView(ui.text(R.string.probe_target, 13, R.color.text_secondary), ui.matchWrap(14));
        card.addView(target, ui.matchWrap(4));
        arm = ui.primaryButton(R.string.probe_arm);
        arm.setMinHeight(ui.dp(48));
        arm.setOnClickListener(v -> confirmArm(false, false));
        card.addView(arm, ui.matchWrap(8));
        selfTest = ui.secondaryButton(R.string.probe_selftest);
        selfTest.setMinHeight(ui.dp(48));
        selfTest.setOnClickListener(v -> confirmArm(true, false));
        card.addView(selfTest, ui.matchWrap(8));
        negativeTest = ui.secondaryButton(R.string.observation_negative_test);
        negativeTest.setMinHeight(ui.dp(48));
        negativeTest.setOnClickListener(v -> confirmArm(true, true));
        card.addView(negativeTest, ui.matchWrap(8));
        captureState = ui.badge(R.string.probe_idle, 12);
        card.addView(captureState, ui.matchWrap(12));
        detail = ui.text("", 12, R.color.text_body);
        detail.setTextIsSelectable(true);
        card.addView(detail, ui.matchWrap(6));
        Button refresh = ui.secondaryButton(R.string.probe_refresh);
        refresh.setMinHeight(ui.dp(48));
        refresh.setOnClickListener(v -> refresh());
        card.addView(refresh, ui.matchWrap(8));
        export = ui.secondaryButton(R.string.probe_export);
        export.setMinHeight(ui.dp(48));
        export.setOnClickListener(v -> chooseEvidenceKind());
        card.addView(export, ui.matchWrap(8));
        Button clear = ui.secondaryButton(R.string.probe_clear);
        clear.setMinHeight(ui.dp(48));
        clear.setOnClickListener(v -> clear());
        card.addView(clear, ui.matchWrap(8));
        refresh();
    }

    private void openSettings() {
        try {
            activity.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (ActivityNotFoundException exception) {
            host.toast(R.string.probe_settings_unavailable, true);
        }
    }

    private void confirmArm(boolean synthetic, boolean nonVideo) {
        int index = target.getSelectedItemPosition();
        if (!synthetic && (index < 0 || index >= platforms.length)) {
            return;
        }
        String selected = synthetic ? activity.getPackageName() : platforms[index].packageName;
        new AlertDialog.Builder(activity)
                .setTitle(R.string.probe_confirm_title)
                .setMessage(synthetic ? R.string.probe_selftest_consent : R.string.probe_real_consent)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.probe_confirm, (dialog, which) -> {
                    if (!state.arm(selected, activity.getPackageName(), SystemClock.elapsedRealtime())) {
                        host.toast(R.string.probe_disconnected, true);
                        return;
                    }
                    refresh();
                    if (synthetic) {
                        activity.startActivity(new Intent(activity, PageProbeDemoActivity.class)
                                .putExtra("nonvideo", nonVideo));
                    } else {
                        host.toast(R.string.probe_switch_hint, true);
                    }
                }).show();
    }

    void refresh() {
        long now = SystemClock.elapsedRealtime();
        boolean connected = state.isConnected();
        serviceState.setText(connected ? R.string.probe_connected : R.string.probe_disconnected);
        PageProbeState.Status status = state.status(now);
        switch (status) {
            case ARMED:
            case CAPTURING:
                captureState.setText(R.string.probe_armed);
                break;
            case CAPTURED:
                captureState.setText(R.string.probe_captured);
                break;
            case EXPIRED:
                captureState.setText(R.string.probe_expired);
                break;
            case REJECTED:
                captureState.setText(R.string.probe_rejected);
                break;
            default:
                captureState.setText(R.string.probe_idle);
                break;
        }
        PageStructure result = state.result(now);
        detail.setText(result == null ? "" : describe(result));
        ui.setEnabledLook(arm, connected && status != PageProbeState.Status.ARMED
                && status != PageProbeState.Status.CAPTURING);
        ui.setEnabledLook(selfTest, arm.isEnabled());
        ui.setEnabledLook(negativeTest, arm.isEnabled());
        ui.setEnabledLook(export, connected && PageProbeEvidence.exportable(result));
    }

    private String describe(PageStructure sample) {
        String source = sample.synthetic ? activity.getString(R.string.probe_demo_title)
                : TaskPage.platformName(activity, sample.target);
        String structure = activity.getString(R.string.probe_result, source, sample.version,
                sample.nodes, sample.editable, sample.scrollable, sample.fingerprint,
                activity.getString(sample.partial ? R.string.probe_partial : R.string.probe_complete));
        PublicPageObservation observation = sample.observation;
        int page = observation.page == PublicPageObservation.Page.NON_VIDEO
                ? R.string.observation_nonvideo
                : observation.page == PublicPageObservation.Page.VIDEO_CANDIDATE
                ? R.string.observation_candidate : R.string.observation_unknown;
        return structure + "\n" + activity.getString(R.string.observation_result,
                activity.getString(page), value(observation.like), value(observation.favorite));
    }

    private String value(PublicPageObservation.Value value) {
        return activity.getString(value == PublicPageObservation.Value.YES
                ? R.string.observation_yes : value == PublicPageObservation.Value.NO
                ? R.string.observation_no : R.string.observation_unknown);
    }

    void clear() {
        state.clear();
        refresh();
    }

    private void chooseEvidenceKind() {
        PageStructure sample = state.result(SystemClock.elapsedRealtime());
        if (!PageProbeEvidence.exportable(sample)) {
            host.toast(R.string.probe_export_unavailable, true);
            return;
        }
        String[] kinds = PageProbeEvidence.kinds(sample.target);
        String[] labels = new String[kinds.length];
        for (int i = 0; i < kinds.length; i++) {
            labels[i] = label(kinds[i]);
        }
        new AlertDialog.Builder(activity).setTitle(R.string.probe_label_title)
                .setItems(labels, (dialog, which) -> confirmExport(sample, kinds[which], labels[which]))
                .setNegativeButton(R.string.action_cancel, null).show();
    }

    private void confirmExport(PageStructure sample, String kind, String label) {
        new AlertDialog.Builder(activity).setTitle(R.string.probe_export_title)
                .setMessage(activity.getString(R.string.probe_export_message, label))
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_copy, (dialog, which) -> {
                    if (state.result(SystemClock.elapsedRealtime()) != sample) {
                        host.toast(R.string.probe_export_unavailable, true);
                        return;
                    }
                    try {
                        String json = PageProbeEvidence.export(sample, kind, true);
                        ClipboardManager clipboard = activity.getSystemService(ClipboardManager.class);
                        if (json.isEmpty() || clipboard == null) {
                            host.toast(R.string.probe_export_unavailable, true);
                            return;
                        }
                        clipboard.setPrimaryClip(ClipData.newPlainText(
                                activity.getString(R.string.probe_export_title), json));
                        host.toast(R.string.probe_exported, true);
                    } catch (JSONException exception) {
                        host.toast(R.string.probe_export_unavailable, true);
                    }
                }).show();
    }

    private String label(String kind) {
        int res;
        switch (kind) {
            case "video":
                res = R.string.probe_kind_video;
                break;
            case "chat":
                res = R.string.probe_kind_chat;
                break;
            case "group_chat":
                res = R.string.probe_kind_group;
                break;
            case "payment":
                res = R.string.probe_kind_payment;
                break;
            case "login":
                res = R.string.probe_kind_login;
                break;
            case "system_dialog":
                res = R.string.probe_kind_dialog;
                break;
            case "live":
                res = R.string.probe_kind_live;
                break;
            case "non_video":
                res = R.string.probe_kind_nonvideo;
                break;
            case "moments":
                res = R.string.probe_kind_moments;
                break;
            case "article":
                res = R.string.probe_kind_article;
                break;
            case "settings":
                res = R.string.probe_kind_settings;
                break;
            default:
                res = R.string.probe_kind_unknown;
                break;
        }
        return activity.getString(res);
    }
}

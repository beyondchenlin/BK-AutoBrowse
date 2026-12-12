package com.example.videobrowseassistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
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
    private final PlatformPicker target;
    private final Button settings;
    private final LinearLayout advanced;
    private final TextView pageValue;
    private final TextView likeValue;
    private final TextView favoriteValue;
    private boolean expanded;
    private Boolean shownConnected;
    private PageProbeState.Status shownStatus;
    private PageStructure shownResult;
    private long shownScreenshotRevision = -1L;
    private final TextView screenshotState;
    private final ImageView screenshotPreview;
    private final Button screenshotButton;
    private final Button ocrButton;
    private final TextView ocrResult;
    private final Button useOcrTextButton;
    private final TextView serviceState;
    private final TextView captureState;
    private final Button inspectInteractions;
    private final Button copyInteractions;
    private final TextView detail;
    private final Button arm;
    private final Button selfTest;
    private final Button negativeTest;
    private final Button export;

    PageProbePage(Activity activity, PageHost host) {
        this.activity = activity;
        this.host = host;
        this.ui = host.ui();
        card = ui.column();
        target = new PlatformPicker(activity, ui);
        target.view.setContentDescription(activity.getString(R.string.probe_target));
        card.addView(target.view, ui.matchWrap(0));

        LinearLayout action = ui.card();
        serviceState = ui.text(R.string.probe_disconnected, 13, R.color.text_secondary);
        serviceState.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        action.addView(serviceState, ui.matchWrap(0));
        captureState = ui.text(R.string.probe_idle, 19, R.color.text_primary);
        captureState.setId(R.id.probe_capture_state);
        captureState.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        captureState.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        action.addView(captureState, ui.matchWrap(12));
        settings = ui.secondaryButton(R.string.probe_enable);
        settings.setMinHeight(ui.dp(48));
        settings.setOnClickListener(v -> showPermissionDisclosure());
        action.addView(settings, ui.matchWrap(12));
        arm = ui.primaryButton(R.string.probe_arm);
        arm.setMinHeight(ui.dp(52));
        arm.setOnClickListener(v -> {
            PageProbeState.Status status = state.status(SystemClock.elapsedRealtime());
            if (status == PageProbeState.Status.ARMED || status == PageProbeState.Status.CAPTURING) {
                clear();
            } else {
                confirmArm(false, false);
            }
        });
        action.addView(arm, ui.matchWrap(12));
        inspectInteractions = ui.secondaryButton(R.string.probe_interaction_controls);
        inspectInteractions.setMinHeight(ui.dp(48));
        inspectInteractions.setOnClickListener(v -> confirmInteractionInspection());
        UiKit.setVisible(inspectInteractions, BuildConfig.DEBUG);
        action.addView(inspectInteractions, ui.matchWrap(8));
        screenshotButton = ui.secondaryButton(R.string.probe_screenshot);
        screenshotButton.setMinHeight(ui.dp(48));
        screenshotButton.setOnClickListener(v -> {
            PageProbeState.ScreenshotStatus status = state.screenshotStatus(SystemClock.elapsedRealtime());
            if (status == PageProbeState.ScreenshotStatus.ARMED
                    || status == PageProbeState.ScreenshotStatus.CAPTURING) {
                state.cancelScreenshot();
                refresh();
            } else {
                confirmScreenshot();
            }
        });
        action.addView(screenshotButton, ui.matchWrap(12));
        card.addView(action, ui.matchWrap(16));

        LinearLayout result = ui.card();
        pageValue = addResult(result, R.string.clean_page);
        likeValue = addResult(result, R.string.clean_like);
        likeValue.setId(R.id.probe_like_result);
        favoriteValue = addResult(result, R.string.clean_favorite);
        result.addView(ui.hint(R.string.clean_snapshot_note), ui.matchWrap(8));
        copyInteractions = ui.secondaryButton(R.string.probe_copy_interaction_controls);
        copyInteractions.setMinHeight(ui.dp(48));
        copyInteractions.setOnClickListener(v -> copyInteractionInspection());
        result.addView(copyInteractions, ui.matchWrap(8));
        screenshotState = ui.text(R.string.probe_screenshot_idle, 13, R.color.text_secondary);
        screenshotState.setId(R.id.probe_screenshot_state);
        result.addView(screenshotState, ui.matchWrap(10));
        screenshotPreview = new ImageView(activity);
        screenshotPreview.setAdjustViewBounds(true);
        screenshotPreview.setMaxHeight(ui.dp(360));
        screenshotPreview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        result.addView(screenshotPreview, ui.matchWrap(8));
        UiKit.setVisible(screenshotPreview, false);
        ocrButton = ui.secondaryButton(R.string.probe_ocr_run);
        ocrButton.setMinHeight(ui.dp(48));
        ocrButton.setOnClickListener(v -> runScreenshotOcr());
        result.addView(ocrButton, ui.matchWrap(8));
        ocrResult = ui.text(R.string.probe_ocr_idle, 13, R.color.text_secondary);
        ocrResult.setTextIsSelectable(true);
        ocrResult.setMaxLines(10);
        result.addView(ocrResult, ui.matchWrap(8));
        useOcrTextButton = ui.secondaryButton(R.string.probe_ocr_use_context);
        useOcrTextButton.setMinHeight(ui.dp(48));
        useOcrTextButton.setOnClickListener(v -> useOcrTextForComment());
        result.addView(useOcrTextButton, ui.matchWrap(8));
        card.addView(result, ui.matchWrap(12));
        Button refresh = ui.secondaryButton(R.string.probe_refresh);
        refresh.setMinHeight(ui.dp(48));
        refresh.setOnClickListener(v -> refresh());
        card.addView(refresh, ui.matchWrap(12));

        Button more = ui.secondaryButton(R.string.clean_diagnostic_details);
        more.setMinHeight(ui.dp(48));
        advanced = ui.card();
        more.setOnClickListener(v -> {
            expanded = !expanded;
            UiKit.setVisible(advanced, expanded);
        });
        card.addView(more, ui.matchWrap(8));
        detail = ui.text("", 12, R.color.text_body);
        detail.setTextIsSelectable(true);
        advanced.addView(detail, ui.matchWrap(0));
        selfTest = ui.secondaryButton(R.string.probe_selftest);
        selfTest.setMinHeight(ui.dp(48));
        selfTest.setOnClickListener(v -> confirmArm(true, false));
        advanced.addView(selfTest, ui.matchWrap(8));
        Button screenshotSelfTest = ui.secondaryButton(R.string.probe_screenshot_selftest);
        screenshotSelfTest.setMinHeight(ui.dp(48));
        screenshotSelfTest.setOnClickListener(v -> confirmScreenshotSelfTest());
        advanced.addView(screenshotSelfTest, ui.matchWrap(8));
        negativeTest = ui.secondaryButton(R.string.observation_negative_test);
        negativeTest.setMinHeight(ui.dp(48));
        negativeTest.setOnClickListener(v -> confirmArm(true, true));
        advanced.addView(negativeTest, ui.matchWrap(8));
        export = ui.secondaryButton(R.string.probe_export);
        export.setMinHeight(ui.dp(48));
        export.setOnClickListener(v -> chooseEvidenceKind());
        advanced.addView(export, ui.matchWrap(8));
        Button clear = ui.secondaryButton(R.string.probe_clear);
        clear.setMinHeight(ui.dp(48));
        clear.setOnClickListener(v -> clear());
        advanced.addView(clear, ui.matchWrap(8));
        card.addView(advanced, ui.matchWrap(12));
        UiKit.setVisible(advanced, false);
        target.setOnSelectionChanged(this::clear);
        refresh();
    }

    private void confirmInteractionInspection() {
        new AlertDialog.Builder(activity)
                .setTitle(R.string.probe_interaction_controls)
                .setMessage(R.string.probe_interaction_controls_consent)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.probe_confirm, (dialog, which) -> {
                    selectPlatform(Platform.DOUYIN.packageName);
                    if (!state.arm(Platform.DOUYIN.packageName, activity.getPackageName(),
                            SystemClock.elapsedRealtime(), true)) {
                        host.toast(R.string.probe_disconnected, true);
                        return;
                    }
                    refresh();
                    host.toast(R.string.probe_switch_hint, true);
                }).show();
    }

    private void copyInteractionInspection() {
        PageStructure result = state.result(SystemClock.elapsedRealtime());
        ClipboardManager clipboard = activity.getSystemService(ClipboardManager.class);
        if (result == null || result.interactionControls.isEmpty() || clipboard == null) {
            host.toast(R.string.probe_export_unavailable, true);
            return;
        }
        String report = "抖音 " + result.version + " · Android API " + Build.VERSION.SDK_INT
                + "\n" + result.interactionControls;
        clipboard.setPrimaryClip(ClipData.newPlainText(activity.getString(R.string.probe_copy_interaction_controls),
                report));
        host.toast(R.string.probe_interaction_controls_copied, true);
    }

    void selectPlatform(String packageName) {
        for (int i = 0; i < platforms.length; i++) {
            if (platforms[i].packageName.equals(packageName)) {
                clear();
                target.setSelection(i);
                return;
            }
        }
    }

    private TextView addResult(LinearLayout parent, int label) {
        LinearLayout row = ui.row();
        row.setMinimumHeight(ui.dp(48));
        row.addView(ui.text(label, 15, R.color.text_primary), ui.weighted(8));
        TextView value = ui.text(R.string.observation_unknown, 13, R.color.text_secondary);
        value.setGravity(android.view.Gravity.END);
        row.addView(value, ui.weighted());
        parent.addView(row, ui.matchWrap(0));
        return value;
    }

    void showPermissionDisclosure() {
        new AlertDialog.Builder(activity)
                .setTitle(R.string.probe_enable)
                .setMessage(R.string.probe_intro)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.clean_continue, (dialog, which) -> openSettings())
                .show();
    }

    private void openSettings() {
        try {
            activity.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (ActivityNotFoundException exception) {
            host.toast(R.string.probe_settings_unavailable, true);
        }
    }

    private void runScreenshotOcr() {
        long now = SystemClock.elapsedRealtime();
        byte[] jpeg = state.screenshot(now);
        if (jpeg == null || !state.beginOcr(now)) {
            host.toast(R.string.probe_ocr_requires_screenshot, false);
            return;
        }
        refresh();
        ScreenshotOcr.recognize(jpeg, (text, error) -> {
            state.finishOcr(text, error);
            refresh();
        });
    }

    private void useOcrTextForComment() {
        String text = state.ocrText(SystemClock.elapsedRealtime());
        if (text.length() < 8) {
            host.toast(R.string.probe_ocr_requires_text, false);
            return;
        }
        host.useCapturedCommentContext(text);
    }

    private void confirmScreenshotSelfTest() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            host.toast(R.string.probe_screenshot_unsupported, true);
            return;
        }
        new AlertDialog.Builder(activity)
                .setTitle(R.string.probe_screenshot_title)
                .setMessage(R.string.probe_screenshot_selftest_consent)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.probe_screenshot_confirm, (dialog, which) -> {
                    if (!state.armScreenshot(activity.getPackageName(), activity.getPackageName(),
                            SystemClock.elapsedRealtime())) {
                        host.toast(R.string.probe_disconnected, true);
                        return;
                    }
                    refresh();
                    activity.startActivity(new Intent(activity, PageProbeDemoActivity.class));
                }).show();
    }

    private void confirmScreenshot() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            host.toast(R.string.probe_screenshot_unsupported, true);
            return;
        }
        int index = target.getSelectedItemPosition();
        if (index < 0 || index >= platforms.length) {
            return;
        }
        String selected = platforms[index].packageName;
        new AlertDialog.Builder(activity)
                .setTitle(R.string.probe_screenshot_title)
                .setMessage(R.string.probe_screenshot_consent)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.probe_screenshot_confirm, (dialog, which) -> {
                    if (!state.armScreenshot(selected, activity.getPackageName(),
                            SystemClock.elapsedRealtime())) {
                        host.toast(R.string.probe_disconnected, true);
                        return;
                    }
                    refresh();
                    host.toast(R.string.probe_screenshot_switch_hint, true);
                }).show();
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

    void refreshIfChanged() {
        long now = SystemClock.elapsedRealtime();
        boolean connected = state.isConnected();
        PageProbeState.Status status = state.status(now);
        PageStructure result = state.result(now);
        if (shownConnected == null || shownConnected != connected
                || shownStatus != status || shownResult != result
                || shownScreenshotRevision != state.screenshotRevision()) {
            refresh();
        }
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
        shownConnected = connected;
        shownStatus = status;
        shownResult = result;
        shownScreenshotRevision = state.screenshotRevision();
        detail.setText(result == null ? "" : describe(result));
        PageProbeState.ScreenshotStatus screenshotStatus = state.screenshotStatus(now);
        switch (screenshotStatus) {
            case ARMED:
                screenshotState.setText(R.string.probe_screenshot_armed);
                break;
            case CAPTURING:
                screenshotState.setText(R.string.probe_screenshot_capturing);
                break;
            case CAPTURED:
                screenshotState.setText(R.string.probe_screenshot_captured);
                break;
            case EXPIRED:
                screenshotState.setText(R.string.probe_screenshot_expired);
                break;
            case REJECTED:
                screenshotState.setText(R.string.probe_screenshot_failed);
                break;
            default:
                screenshotState.setText(R.string.probe_screenshot_idle);
                break;
        }
        byte[] screenshot = state.screenshot(now);
        Bitmap preview = screenshot == null ? null
                : BitmapFactory.decodeByteArray(screenshot, 0, screenshot.length);
        screenshotPreview.setImageBitmap(preview);
        UiKit.setVisible(screenshotPreview, preview != null);
        String recognizedText = state.ocrText(now);
        if (state.isOcrRunning()) {
            ocrResult.setText(R.string.probe_ocr_running);
        } else if (!recognizedText.isEmpty()) {
            ocrResult.setText(recognizedText);
        } else if (!state.ocrError(now).isEmpty()) {
            ocrResult.setText(state.ocrError(now));
        } else {
            ocrResult.setText(R.string.probe_ocr_idle);
        }
        ui.setEnabledLook(ocrButton, screenshot != null && !state.isOcrRunning());
        ui.setEnabledLook(useOcrTextButton, recognizedText.length() >= 8);
        UiKit.setVisible(detail, result != null);
        PublicPageObservation observation = result == null ? PublicPageObservation.unknown() : result.observation;
        pageValue.setText(result != null && result.synthetic
                ? activity.getString(R.string.clean_simulated_result, activity.getString(pageLabel(observation)))
                : activity.getString(pageLabel(observation)));
        likeValue.setText(value(observation.like));
        favoriteValue.setText(value(observation.favorite));
        boolean active = status == PageProbeState.Status.ARMED || status == PageProbeState.Status.CAPTURING;
        UiKit.setVisible(copyInteractions,
                BuildConfig.DEBUG && result != null && !result.interactionControls.isEmpty());
        ui.setEnabledLook(inspectInteractions, connected && !active);
        UiKit.setVisible(settings, !connected);
        arm.setText(active ? R.string.clean_cancel_check : R.string.probe_arm);
        ui.setEnabledLook(arm, connected);
        ui.setEnabledLook(screenshotButton, connected && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R);
        ui.setEnabledLook(selfTest, connected && !active);
        ui.setEnabledLook(negativeTest, connected && !active);
        ui.setEnabledLook(export, connected && PageProbeEvidence.exportable(result));
    }

    private String describe(PageStructure sample) {
        String source = sample.synthetic ? activity.getString(R.string.probe_demo_title)
                : TaskPage.platformName(activity, sample.target);
        String structure = activity.getString(R.string.probe_result, source, sample.version,
                sample.nodes, sample.editable, sample.scrollable, sample.fingerprint,
                activity.getString(sample.partial ? R.string.probe_partial : R.string.probe_complete));
        PublicPageObservation observation = sample.observation;
        return structure + "\n" + activity.getString(R.string.observation_result,
                activity.getString(pageLabel(observation)), value(observation.like), value(observation.favorite));
    }

    private int pageLabel(PublicPageObservation observation) {
        return observation.page == PublicPageObservation.Page.NON_VIDEO
                ? R.string.observation_nonvideo
                : observation.page == PublicPageObservation.Page.VIDEO_CANDIDATE
                ? R.string.observation_candidate : R.string.observation_unknown;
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

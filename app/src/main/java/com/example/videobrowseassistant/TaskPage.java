package com.example.videobrowseassistant;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.NumberPicker;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** "任务配置" page: platform queue, per-platform quota, content targeting and the start button. */
@SuppressLint("UseSwitchCompatOrMaterialCode")
final class TaskPage {
    private static final int MIN_VIDEOS = SessionTaskQueue.MIN_TASK_QUOTA;
    private static final int MAX_VIDEOS = SessionTaskQueue.MAX_TASK_QUOTA;

    private final Activity activity;
    private final PageHost host;
    private final UiKit ui;
    private final SharedPreferences preferences;
    private ResearchPlan savedPlan;
    private ResearchPlan draftPlan;

    final LinearLayout settingsCard;
    final LinearLayout targetingCard;
    private static final int[] CHECK_IDS = {R.id.plan_douyin, R.id.plan_kuaishou,
            R.id.plan_bilibili, R.id.plan_xiaohongshu};
    private static final int[] QUOTA_IDS = {R.id.quota_douyin, R.id.quota_kuaishou,
            R.id.quota_bilibili, R.id.quota_xiaohongshu};
    private final List<CheckBox> platformChecks = new ArrayList<>();
    private final List<Button> quotaButtons = new ArrayList<>();
    private TextView planOrder;
    private Button saveButton;
    private Button discardButton;
    private Button orderButton;
    private boolean refreshingChecks;
    private TextView targetSummary;
    private Button primaryActionButton;
    private Button manualOpenButton;
    private TextView workflowHint;
    private Switch targetingSwitch;
    private EditText includeTermsInput;
    private EditText excludeTermsInput;
    private TextView targetingState;
    private boolean restoringTargetingControls;

    TaskPage(Activity activity, PageHost host) {
        this.activity = activity;
        this.host = host;
        this.ui = host.ui();
        this.preferences = host.preferences();
        savedPlan = ResearchPlan.load(preferences);
        draftPlan = savedPlan;
        targetingCard = buildTargetingCard();
        settingsCard = buildSettingsCard();
    }

    // ---- Views -------------------------------------------------------------------------------

    private LinearLayout buildSettingsCard() {
        LinearLayout page = ui.column();
        LinearLayout intro = ui.card();
        intro.addView(ui.sectionTitle(R.string.workflow_step_plan), ui.matchWrap(0));
        intro.addView(ui.hint(R.string.workflow_plan_help), ui.matchWrap(8));
        intro.addView(ui.hint(PreviewPlatformPolicy.hasApprovedResearchPlatform()
                ? R.string.workflow_verified_mode : R.string.workflow_internal_test_mode), ui.matchWrap(6));
        page.addView(intro, ui.matchWrap(0));
        LinearLayout card = ui.card();
        LinearLayout heading = ui.row();
        heading.addView(ui.sectionTitle(R.string.clean_platforms), ui.weighted());
        Button all = ui.compactButton(R.string.clean_select_all);
        all.setMinWidth(ui.dp(56));
        all.setOnClickListener(v -> selectAll());
        heading.addView(all, ui.wrap());
        Button clear = ui.compactButton(R.string.action_clear_selection);
        clear.setMinWidth(ui.dp(48));
        clear.setOnClickListener(v -> clearSelection());
        heading.addView(clear, ui.wrap());
        card.addView(heading, ui.matchWrap(0));
        for (Platform platform : PreviewPlatformPolicy.researchPlatforms()) {
            LinearLayout row = ui.row();
            row.setMinimumHeight(ui.dp(56));
            row.addView(ui.platformIcon(platform, 34), new LinearLayout.LayoutParams(ui.dp(34), ui.dp(34)));
            CheckBox check = new CheckBox(activity);
            check.setId(CHECK_IDS[platformChecks.size()]);
            check.setTextColor(ui.color(R.color.text_primary));
            check.setTextSize(16);
            check.setMinHeight(ui.dp(52));
            check.setButtonTintList(android.content.res.ColorStateList.valueOf(ui.color(R.color.brand_blue)));
            check.setPadding(ui.dp(10), 0, 0, 0);
            boolean installed = isInstalled(activity, platform);
            check.setText(installed ? activity.getString(platform.labelRes)
                    : ui.string(R.string.platform_not_installed, activity.getString(platform.labelRes)));
            check.setChecked(draftPlan.order().contains(platform.packageName));
            check.setOnCheckedChangeListener((button, selected) -> {
                if (!refreshingChecks) {
                    draftPlan = draftPlan.withSelected(platform.packageName, selected);
                    refresh();
                }
            });
            platformChecks.add(check);
            row.addView(check, ui.weighted(8));
            Button quota = ui.secondaryButton(R.string.plan_quota_button);
            quota.setId(QUOTA_IDS[quotaButtons.size()]);
            quota.setMinHeight(ui.dp(48));
            quota.setMinWidth(ui.dp(68));
            quota.setContentDescription(ui.string(R.string.plan_quota_description,
                    activity.getString(platform.labelRes)));
            quota.setOnClickListener(v -> chooseQuota(platform));
            quotaButtons.add(quota);
            row.addView(quota, ui.wrap());
            card.addView(row, ui.matchWrap(4));
        }
        planOrder = ui.text("", 13, R.color.text_secondary);
        card.addView(planOrder, ui.matchWrap(10));
        orderButton = ui.secondaryButton(R.string.plan_move_first);
        orderButton.setId(R.id.plan_move_first);
        orderButton.setOnClickListener(v -> chooseFirst());
        card.addView(orderButton, ui.matchWrap(8));
        targetSummary = ui.text(R.string.task_summary_loading, 13, R.color.text_secondary);
        targetSummary.setId(R.id.plan_summary);
        card.addView(targetSummary, ui.matchWrap(10));
        page.addView(card, ui.matchWrap(12));

        LinearLayout terms = ui.card();
        terms.addView(ui.sectionTitle(R.string.clean_keywords), ui.matchWrap(0));
        includeTermsInput = ui.editText(R.string.targeting_include_hint, true);
        includeTermsInput.setId(R.id.plan_terms);
        includeTermsInput.setText(preferences.getString(ContentTargeting.KEY_INCLUDE_TERMS, ""));
        includeTermsInput.addTextChangedListener(UiKit.afterChange(value -> refreshSummary()));
        terms.addView(includeTermsInput, ui.matchWrap(10));
        page.addView(terms, ui.matchWrap(12));
        page.addView(targetingCard, ui.matchWrap(12));

        LinearLayout interaction = ui.card();
        LinearLayout info = ui.row();
        info.addView(ui.sectionTitle(R.string.clean_interaction_strategy), ui.weighted());
        info.addView(ui.text(R.string.clean_readonly, 13, R.color.text_secondary), ui.wrap());
        interaction.addView(info, ui.matchWrap(0));
        Button check = ui.secondaryButton(R.string.clean_check);
        check.setOnClickListener(v -> host.navigateTo(MainActivity.Page.CHECK));
        interaction.addView(check, ui.matchWrap(10));
        page.addView(interaction, ui.matchWrap(12));

        LinearLayout finish = ui.card();
        finish.addView(ui.sectionTitle(R.string.workflow_step_start), ui.matchWrap(0));
        saveButton = ui.primaryButton(R.string.workflow_save_plan);
        saveButton.setId(R.id.plan_save);
        saveButton.setMinHeight(ui.dp(52));
        saveButton.setOnClickListener(v -> saveDraft());
        finish.addView(saveButton, ui.matchWrap(12));
        discardButton = ui.secondaryButton(R.string.plan_discard);
        discardButton.setId(R.id.plan_discard);
        discardButton.setOnClickListener(v -> discardDraft());
        finish.addView(discardButton, ui.matchWrap(8));
        workflowHint = ui.hint(R.string.workflow_choose_plan);
        finish.addView(workflowHint, ui.matchWrap(12));
        primaryActionButton = ui.primaryButton(R.string.primary_enable_service);
        primaryActionButton.setId(R.id.plan_start);
        primaryActionButton.setMinHeight(ui.dp(52));
        primaryActionButton.setOnClickListener(v -> host.performPrimaryAction());
        finish.addView(primaryActionButton, ui.matchWrap(8));
        manualOpenButton = ui.secondaryButton(R.string.guided_start);
        manualOpenButton.setId(R.id.plan_manual_open);
        manualOpenButton.setMinHeight(ui.dp(48));
        manualOpenButton.setOnClickListener(v -> host.startOrShowGuidedReview());
        finish.addView(manualOpenButton, ui.matchWrap(8));
        page.addView(finish, ui.matchWrap(16));
        return page;
    }

    private LinearLayout buildTargetingCard() {
        LinearLayout card = ui.card();
        card.addView(ui.sectionTitle(R.string.targeting_card_title), ui.matchWrap(0));
        card.addView(ui.hint(R.string.targeting_card_intro), ui.matchWrap(7));

        targetingSwitch = ui.toggle(R.string.targeting_switch,
                preferences.getBoolean(ContentTargeting.KEY_ENABLED, false));
        targetingSwitch.setId(R.id.plan_targeting_switch);
        targetingSwitch.setOnCheckedChangeListener((button, isChecked) -> {
            if (restoringTargetingControls) {
                return;
            }
            if (isChecked && !preferences.getBoolean(ContentTargeting.KEY_DISCLOSURE_ACCEPTED, false)) {
                setTargetingSwitch(false);
                showConsentDialog();
                return;
            }
            preferences.edit().putBoolean(ContentTargeting.KEY_ENABLED, isChecked).apply();
            if (isChecked) {
                host.toast(R.string.toast_targeting_enabled, true);
            }
            refresh();
        });
        card.addView(targetingSwitch, ui.matchWrap(12));

        card.addView(ui.text(R.string.targeting_exclude_label, 13, R.color.text_secondary), ui.matchWrap(10));
        excludeTermsInput = ui.editText(R.string.targeting_exclude_hint, true);
        excludeTermsInput.setId(R.id.plan_exclude_terms);
        excludeTermsInput.setText(preferences.getString(ContentTargeting.KEY_EXCLUDE_TERMS, ""));
        excludeTermsInput.addTextChangedListener(UiKit.afterChange(value -> refreshSummary()));
        card.addView(excludeTermsInput, ui.matchWrap(3));

        targetingState = ui.badge(R.string.content_targeting_disabled, 12);
        card.addView(targetingState, ui.matchWrap(12));
        return card;
    }

    private void setTargetingSwitch(boolean checked) {
        restoringTargetingControls = true;
        targetingSwitch.setChecked(checked);
        restoringTargetingControls = false;
    }

    private void showConsentDialog() {
        new AlertDialog.Builder(activity)
                .setTitle(R.string.targeting_consent_title)
                .setMessage(R.string.targeting_consent_message)
                .setNegativeButton(R.string.action_not_now, null)
                .setPositiveButton(R.string.action_accept_and_enable, (dialog, which) -> {
                    preferences.edit()
                            .putBoolean(ContentTargeting.KEY_DISCLOSURE_ACCEPTED, true)
                            .putBoolean(ContentTargeting.KEY_ENABLED, true)
                            .apply();
                    setTargetingSwitch(true);
                    host.toast(R.string.toast_targeting_consented, true);
                    refresh();
                })
                .show();
    }

    // ---- Platform selection ------------------------------------------------------------------

    static boolean isInstalled(Context context, Platform platform) {
        return context.getPackageManager().getLaunchIntentForPackage(platform.packageName) != null;
    }

    static String platformName(Context context, String packageName) {
        Platform platform = Platform.fromPackage(packageName);
        return platform == null ? context.getString(R.string.platform_unknown)
                : context.getString(platform.labelRes);
    }

    List<String> plannedPackages() {
        return savedPlan.order();
    }

    int plannedTotal() {
        return savedPlan.total();
    }

    int plannedQuota(String name) {
        return savedPlan.quota(name);
    }

    ResearchPlan savedPlan() {
        return savedPlan;
    }

    /** Every selected platform must be available; do not silently drop one. */
    List<String> orderedSelectedPackages() {
        if (!savedPlan.withinBudget()) {
            return new ArrayList<>();
        }
        List<String> installed = new ArrayList<>();
        for (String name : savedPlan.order()) {
            Platform platform = Platform.fromPackage(name);
            if (platform == null || !isInstalled(activity, platform)) {
                return new ArrayList<>();
            }
            installed.add(name);
        }
        return installed;
    }

    private int plannedMaxQuota() {
        int max = 0;
        for (String name : savedPlan.order()) {
            max = Math.max(max, savedPlan.quota(name));
        }
        return max > 0 ? max : SessionKeys.DEFAULT_VIDEOS_PER_APP;
    }

    boolean hasUnsavedChanges() {
        return !savedPlan.encode().equals(draftPlan.encode()) || !ContentTargeting.sanitizeTerms(
                includeTermsInput.getText().toString()).equals(
                preferences.getString(ContentTargeting.KEY_INCLUDE_TERMS, ""))
                || !ContentTargeting.sanitizeTerms(excludeTermsInput.getText().toString()).equals(
                preferences.getString(ContentTargeting.KEY_EXCLUDE_TERMS, ""));
    }

    private void selectAll() {
        for (Platform platform : PreviewPlatformPolicy.researchPlatforms()) {
            draftPlan = draftPlan.withSelected(platform.packageName, true);
        }
        refresh();
    }

    private void clearSelection() {
        for (Platform platform : PreviewPlatformPolicy.researchPlatforms()) {
            draftPlan = draftPlan.withSelected(platform.packageName, false);
        }
        refresh();
    }

    private void chooseQuota(Platform platform) {
        NumberPicker picker = new NumberPicker(activity);
        picker.setId(R.id.plan_quota_picker);
        picker.setMinValue(MIN_VIDEOS);
        picker.setMaxValue(MAX_VIDEOS);
        picker.setWrapSelectorWheel(false);
        picker.setValue(draftPlan.quota(platform.packageName));
        new AlertDialog.Builder(activity)
                .setTitle(ui.string(R.string.plan_quota_description, activity.getString(platform.labelRes)))
                .setView(picker)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.clean_save, (dialog, which) -> {
                    picker.clearFocus();
                    draftPlan = draftPlan.withQuota(platform.packageName, picker.getValue());
                    refresh();
                }).show();
    }

    private void chooseFirst() {
        List<String> order = new ArrayList<>(draftPlan.order());
        if (order.size() < 2) {
            return;
        }
        String[] labels = new String[order.size()];
        for (int i = 0; i < order.size(); i++) {
            labels[i] = platformName(activity, order.get(i));
        }
        new AlertDialog.Builder(activity).setTitle(R.string.plan_move_first)
                .setItems(labels, (dialog, which) -> {
                    draftPlan = draftPlan.moveFirst(order.get(which));
                    refresh();
                }).setNegativeButton(R.string.action_cancel, null).show();
    }

    private void saveDraft() {
        if (!draftPlan.save(preferences, includeTermsInput.getText().toString(),
                excludeTermsInput.getText().toString())) {
            host.toast(draftPlan.withinBudget() ? R.string.plan_save_failed : R.string.review_plan_limit, true);
            return;
        }
        savedPlan = draftPlan;
        host.toast(R.string.plan_saved, false);
        host.refreshAll();
    }

    private void discardDraft() {
        draftPlan = savedPlan;
        includeTermsInput.setText(preferences.getString(ContentTargeting.KEY_INCLUDE_TERMS, ""));
        excludeTermsInput.setText(preferences.getString(ContentTargeting.KEY_EXCLUDE_TERMS, ""));
        refresh();
    }

    /** Release acceptance only. Stays false while the four platforms are UNVERIFIED. */
    boolean automaticPlanApproved() {
        return PreviewPlatformPolicy.isAutomaticTaskApproved(savedPlan.order());
    }

    /** User-started browsing: release-approved, or an internal test of the four phase-one apps. */
    boolean canStartAutomaticBrowsing() {
        return automaticPlanApproved()
                || PreviewPlatformPolicy.isInternalTestTaskExecutable(orderedSelectedPackages());
    }

    boolean canStartGuidedReview() {
        return !SessionStore.isRunning(preferences) && !hasUnsavedChanges()
                && !orderedSelectedPackages().isEmpty();
    }

    // ---- Refresh -----------------------------------------------------------------------------

    void refresh() {
        refreshSummary();
        refreshTargeting();
        refreshPrimaryAction();
    }

    private void refreshSummary() {
        List<String> selected = draftPlan.order();
        refreshingChecks = true;
        Platform[] platforms = PreviewPlatformPolicy.researchPlatforms();
        for (int i = 0; i < platforms.length; i++) {
            Platform platform = platforms[i];
            CheckBox check = platformChecks.get(i);
            boolean installed = isInstalled(activity, platform);
            check.setChecked(selected.contains(platform.packageName));
            check.setText(installed ? activity.getString(platform.labelRes)
                    : ui.string(R.string.platform_not_installed, activity.getString(platform.labelRes)));
            Button quota = quotaButtons.get(i);
            int planned = draftPlan.quota(platform.packageName);
            quota.setText(ui.string(R.string.plan_quota_value, planned));
            quota.setContentDescription(ui.string(R.string.plan_quota_accessible,
                    activity.getString(platform.labelRes), planned));
        }
        refreshingChecks = false;
        List<String> labels = new ArrayList<>();
        for (String name : selected) {
            labels.add(platformName(activity, name));
        }
        planOrder.setText(ui.string(R.string.plan_order, String.join(" → ", labels)));
        UiKit.setVisible(planOrder, !labels.isEmpty());
        ui.setEnabledLook(orderButton, selected.size() >= 2);
        String summary = ui.string(R.string.clean_plan_summary, selected.size(), draftPlan.total());
        if (!draftPlan.withinBudget()) {
            summary += "\n" + ui.string(R.string.review_plan_limit);
        } else if (hasUnsavedChanges()) {
            summary += " · " + ui.string(R.string.plan_unsaved);
        }
        targetSummary.setText(summary);
        ui.setEnabledLook(saveButton, draftPlan.withinBudget());
        UiKit.setVisible(discardButton, hasUnsavedChanges());
        refreshPrimaryAction();
    }

    private void refreshTargeting() {
        ContentTargeting.Config saved = ContentTargeting.savedConfig(preferences);
        if (targetingSwitch.isChecked() != saved.enabled) {
            setTargetingSwitch(saved.enabled);
        }
        boolean sessionTargeting = ContentTargeting.isSessionEnabled(preferences)
                && SessionStore.isRunning(preferences);
        if (!saved.enabled) {
            targetingState.setText(R.string.content_targeting_disabled);
        } else if (!saved.hasIncludeTerms()) {
            targetingState.setText(R.string.content_targeting_missing_terms);
        } else if (!sessionTargeting) {
            targetingState.setText(ui.string(R.string.content_targeting_ready,
                    ContentTargeting.maxScansForQuota(plannedMaxQuota())));
        } else {
            int scans = Math.max(0, preferences.getInt(ContentTargeting.KEY_ACTIVE_SCANS, 0));
            int maximum = Math.max(1, preferences.getInt(ContentTargeting.KEY_SESSION_MAX_SCANS,
                    ContentTargeting.maxScansForQuota(plannedMaxQuota())));
            String decision = preferences.getString(ContentTargeting.KEY_LAST_DECISION, "");
            String reason = preferences.getString(ContentTargeting.KEY_LAST_REASON, "");
            String suffix = decision.isEmpty()
                    ? ui.string(R.string.content_targeting_waiting_text) : reason;
            targetingState.setText(ui.string(R.string.content_targeting_running, scans, maximum, suffix));
        }
    }

    private void refreshPrimaryAction() {
        ContentTargeting.Config targeting = ContentTargeting.savedConfig(preferences);
        int selectedCount = orderedSelectedPackages().size();
        boolean running = SessionStore.isRunning(preferences);
        boolean releaseApproved = automaticPlanApproved();
        boolean internalTest = PreviewPlatformPolicy.isInternalTestTaskExecutable(
                orderedSelectedPackages());
        UiKit.setVisible(primaryActionButton, true);
        UiKit.setVisible(manualOpenButton, !running);
        ui.setEnabledLook(manualOpenButton, !running && canStartGuidedReview());
        workflowHint.setText(running ? R.string.workflow_running_hint
                : hasUnsavedChanges() ? R.string.workflow_save_hint
                : savedPlan.order().isEmpty() ? R.string.workflow_choose_plan
                : releaseApproved ? R.string.workflow_verified_hint
                : internalTest ? R.string.workflow_internal_test_hint
                : canStartGuidedReview() ? R.string.workflow_manual_hint : R.string.workflow_install_hint);
        if (!running) {
            int blocked = 0;
            if (hasUnsavedChanges()) {
                blocked = R.string.plan_save_before_start;
            } else if (savedPlan.order().isEmpty()) {
                blocked = R.string.primary_select_platforms;
            } else if (selectedCount == 0) {
                blocked = R.string.plan_missing_platform;
            } else if (!releaseApproved && !internalTest) {
                blocked = R.string.preview_automatic_pending;
            }
            if (blocked != 0) {
                ui.setEnabledLook(primaryActionButton, false);
                primaryActionButton.setText(blocked);
                return;
            }
        }
        PrimaryAction action = PrimaryAction.resolve(SessionStore.isRunning(preferences),
                host.isAccessibilityServiceEnabled(), selectedCount,
                targeting.enabled, targeting.isReady());
        ui.setEnabledLook(primaryActionButton, action.enabled);
        switch (action) {
            case STOP_SESSION:
                primaryActionButton.setText(R.string.primary_stop);
                break;
            case ENABLE_SERVICE:
                primaryActionButton.setText(R.string.primary_enable_service);
                break;
            case SELECT_PLATFORMS:
                primaryActionButton.setText(R.string.primary_select_platforms);
                break;
            case FILL_TARGETING_TERMS:
                primaryActionButton.setText(R.string.primary_fill_terms);
                break;
            case START_TARGETED:
                primaryActionButton.setText(ui.string(R.string.primary_start_targeted, selectedCount));
                break;
            case START_PLAIN:
            default:
                primaryActionButton.setText(ui.string(R.string.primary_start_plain, selectedCount));
                break;
        }
    }
}

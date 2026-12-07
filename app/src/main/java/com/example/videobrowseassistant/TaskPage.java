package com.example.videobrowseassistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** "任务配置" page: platform queue, per-platform quota, content targeting and the start button. */
final class TaskPage {
    private static final int MIN_VIDEOS = SessionTaskQueue.MIN_TASK_QUOTA;
    private static final int MAX_VIDEOS = SessionTaskQueue.MAX_TASK_QUOTA;

    private final Activity activity;
    private final PageHost host;
    private final UiKit ui;
    private final SharedPreferences preferences;
    private final Set<String> checkedPackages = new LinkedHashSet<>();

    final LinearLayout settingsCard;
    final LinearLayout targetingCard;
    private final List<CheckBox> platformChecks = new ArrayList<>();
    private boolean refreshingChecks;
    private TextView targetSummary;
    private SeekBar quotaSeekBar;
    private TextView quotaValue;
    private Button primaryActionButton;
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
        restoreSelection();
        settingsCard = buildSettingsCard();
        targetingCard = buildTargetingCard();
    }

    // ---- Views -------------------------------------------------------------------------------

    private LinearLayout buildSettingsCard() {
        LinearLayout page = ui.column();
        LinearLayout card = ui.card();
        LinearLayout heading = ui.row();
        heading.addView(ui.sectionTitle(R.string.clean_platforms), ui.weighted());
        Button all = ui.compactButton(R.string.clean_select_all);
        all.setMinWidth(ui.dp(56));
        all.setOnClickListener(v -> selectGroup(false));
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
            check.setTextColor(ui.color(R.color.text_primary));
            check.setTextSize(16);
            check.setMinHeight(ui.dp(52));
            check.setButtonTintList(android.content.res.ColorStateList.valueOf(ui.color(R.color.brand_blue)));
            check.setPadding(ui.dp(10), 0, 0, 0);
            boolean installed = isInstalled(activity, platform);
            check.setText(installed ? activity.getString(platform.labelRes)
                    : ui.string(R.string.platform_not_installed, activity.getString(platform.labelRes)));
            check.setChecked(installed && checkedPackages.contains(platform.packageName));
            check.setEnabled(installed);
            check.setOnCheckedChangeListener((button, selected) -> {
                if (refreshingChecks) {
                    return;
                }
                Set<String> next = new LinkedHashSet<>(checkedPackages);
                if (selected && isInstalled(activity, platform)) {
                    next.add(platform.packageName);
                } else {
                    next.remove(platform.packageName);
                }
                applySelection(next);
            });
            platformChecks.add(check);
            row.addView(check, ui.weighted());
            card.addView(row, ui.matchWrap(4));
        }
        targetSummary = ui.text(R.string.task_summary_loading, 12, R.color.text_secondary);
        card.addView(targetSummary, ui.matchWrap(8));
        page.addView(card, ui.matchWrap(0));

        LinearLayout quota = ui.card();
        LinearLayout quotaHeader = ui.row();
        quotaHeader.addView(ui.sectionTitle(R.string.clean_quota), ui.weighted());
        quotaValue = ui.text("", 16, R.color.text_primary);
        quotaHeader.addView(quotaValue, ui.wrap());
        quota.addView(quotaHeader, ui.matchWrap(0));

        quotaSeekBar = new SeekBar(activity);
        quotaSeekBar.setMax(MAX_VIDEOS - MIN_VIDEOS);
        quotaSeekBar.setContentDescription(activity.getString(R.string.clean_quota));
        int savedQuota = SessionTaskQueue.clampQuota(
                preferences.getInt(SessionKeys.TASK_VIDEO_COUNT, SessionKeys.DEFAULT_VIDEOS_PER_APP),
                MIN_VIDEOS, MAX_VIDEOS);
        quotaSeekBar.setProgress(savedQuota - MIN_VIDEOS);
        quotaValue.setText(ui.string(R.string.videos_per_app, savedQuota));
        quotaSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int videos = MIN_VIDEOS + progress;
                quotaValue.setText(ui.string(R.string.videos_per_app, videos));
                if (fromUser) {
                    preferences.edit().putInt(SessionKeys.TASK_VIDEO_COUNT, videos).apply();
                    refresh();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        quota.addView(quotaSeekBar, ui.matchWrap(10));
        quota.addView(ui.text(R.string.task_quota_range, 12, R.color.text_secondary), ui.matchWrap(0));
        page.addView(quota, ui.matchWrap(12));

        LinearLayout terms = ui.card();
        terms.addView(ui.sectionTitle(R.string.clean_keywords), ui.matchWrap(0));
        includeTermsInput = termsInput(R.string.targeting_include_hint, ContentTargeting.KEY_INCLUDE_TERMS);
        terms.addView(includeTermsInput, ui.matchWrap(10));
        page.addView(terms, ui.matchWrap(12));

        LinearLayout interaction = ui.card();
        LinearLayout info = ui.row();
        info.addView(ui.sectionTitle(R.string.clean_interaction_strategy), ui.weighted());
        info.addView(ui.text(R.string.clean_readonly, 13, R.color.text_secondary), ui.wrap());
        interaction.addView(info, ui.matchWrap(0));
        Button check = ui.secondaryButton(R.string.clean_check);
        check.setOnClickListener(v -> host.navigateTo(MainActivity.Page.CHECK));
        interaction.addView(check, ui.matchWrap(10));
        page.addView(interaction, ui.matchWrap(12));

        primaryActionButton = ui.secondaryButton(R.string.primary_enable_service);
        primaryActionButton.setMinHeight(ui.dp(52));
        primaryActionButton.setOnClickListener(v -> host.performPrimaryAction());
        page.addView(primaryActionButton, ui.matchWrap(16));
        Button openFirst = ui.secondaryButton(R.string.action_open_first_platform);
        openFirst.setMinHeight(ui.dp(48));
        openFirst.setOnClickListener(v -> openFirstSelected());
        page.addView(openFirst, ui.matchWrap(8));
        Button save = ui.primaryButton(R.string.clean_save);
        save.setMinHeight(ui.dp(52));
        save.setOnClickListener(v -> {
            persistSelection();
            host.navigateTo(MainActivity.Page.HOME);
        });
        page.addView(save, ui.matchWrap(12));
        return page;
    }

    private LinearLayout buildTargetingCard() {
        LinearLayout card = ui.card();
        card.addView(ui.sectionTitle(R.string.targeting_card_title), ui.matchWrap(0));
        card.addView(ui.hint(R.string.targeting_card_intro), ui.matchWrap(7));

        targetingSwitch = ui.toggle(R.string.targeting_switch,
                preferences.getBoolean(ContentTargeting.KEY_ENABLED, false));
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
        excludeTermsInput = termsInput(R.string.targeting_exclude_hint,
                ContentTargeting.KEY_EXCLUDE_TERMS);
        card.addView(excludeTermsInput, ui.matchWrap(3));

        targetingState = ui.badge(R.string.content_targeting_disabled, 12);
        card.addView(targetingState, ui.matchWrap(12));
        return card;
    }

    private EditText termsInput(int hintRes, String preferenceKey) {
        EditText input = ui.editText(hintRes, true);
        input.setText(preferences.getString(preferenceKey, ""));
        input.addTextChangedListener(UiKit.afterChange(value -> {
            preferences.edit().putString(preferenceKey, ContentTargeting.sanitizeTerms(value)).apply();
            refresh();
        }));
        return input;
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

    /** Restores the saved queue order, migrating the 0.2.x single-target key on first run. */
    private void restoreSelection() {
        List<String> saved = SessionTaskQueue.parse(
                preferences.getString(SessionKeys.SELECTED_PACKAGES, ""));
        if (saved.isEmpty()) {
            String legacyTarget = preferences.getString(SessionKeys.TARGET_PACKAGE, "");
            if (!legacyTarget.isEmpty()) {
                saved.add(legacyTarget);
            } else {
                // First run keeps domestic platforms selected; international ones are opt-in.
                for (Platform platform : PreviewPlatformPolicy.researchPlatforms()) {
                    if (isInstalled(activity, platform)) {
                        saved.add(platform.packageName);
                    }
                }
            }
        }
        checkedPackages.clear();
        for (String packageName : saved) {
            Platform platform = Platform.fromPackage(packageName);
            if (platform != null && PreviewPlatformPolicy.readiness(packageName)
                    != PreviewPlatformPolicy.Readiness.UNSUPPORTED && isInstalled(activity, platform)) {
                checkedPackages.add(packageName);
            }
        }
        persistSelection();
    }

    private void persistSelection() {
        preferences.edit()
                .putString(SessionKeys.SELECTED_PACKAGES,
                        SessionTaskQueue.serialize(orderedSelectedPackages()))
                .apply();
    }

    /** Installed, checked packages in the user's saved order (new picks appended). */
    List<String> orderedSelectedPackages() {
        List<String> savedOrder = SessionTaskQueue.parse(
                preferences.getString(SessionKeys.SELECTED_PACKAGES, ""));
        List<String> checked = new ArrayList<>();
        for (Platform platform : PreviewPlatformPolicy.researchPlatforms()) {
            if (checkedPackages.contains(platform.packageName) && isInstalled(activity, platform)) {
                checked.add(platform.packageName);
            }
        }
        return SessionTaskQueue.orderSelected(savedOrder, checked);
    }

    private void applySelection(Set<String> packages) {
        checkedPackages.clear();
        checkedPackages.addAll(packages);
        persistSelection();
        refresh();
    }

    private void selectGroup(boolean international) {
        Set<String> next = new LinkedHashSet<>(checkedPackages);
        for (Platform platform : PreviewPlatformPolicy.researchPlatforms()) {
            if (!international && isInstalled(activity, platform)) {
                next.add(platform.packageName);
            }
        }
        applySelection(next);
        host.toast(international ? R.string.toast_selected_international
                : R.string.toast_selected_domestic, false);
    }

    private void clearSelection() {
        applySelection(new LinkedHashSet<>());
        host.toast(R.string.toast_selection_cleared, false);
    }

    private void openFirstSelected() {
        List<String> selected = orderedSelectedPackages();
        if (selected.isEmpty()) {
            Diagnostics.error(activity, "无法打开平台：没有勾选已安装的平台。");
            host.toast(R.string.toast_select_platform_first, false);
            return;
        }
        MainActivity.launchPlatform(activity, selected.get(0));
    }

    int videosPerApp() {
        return MIN_VIDEOS + quotaSeekBar.getProgress();
    }

    // ---- Refresh -----------------------------------------------------------------------------

    void refresh() {
        refreshSummary();
        refreshTargeting();
        refreshPrimaryAction();
    }

    private void refreshSummary() {
        List<String> selected = orderedSelectedPackages();
        refreshingChecks = true;
        Platform[] platforms = PreviewPlatformPolicy.researchPlatforms();
        for (int i = 0; i < platforms.length; i++) {
            Platform platform = platforms[i];
            CheckBox check = platformChecks.get(i);
            boolean installed = isInstalled(activity, platform);
            check.setEnabled(installed);
            check.setChecked(installed && checkedPackages.contains(platform.packageName));
            check.setText(installed ? activity.getString(platform.labelRes)
                    : ui.string(R.string.platform_not_installed, activity.getString(platform.labelRes)));
        }
        refreshingChecks = false;
        int planned = selected.size() * videosPerApp();
        String summary = ui.string(R.string.clean_plan_summary, selected.size(), planned);
        if (planned > 100) {
            summary += "\n" + ui.string(R.string.review_plan_limit);
        }
        targetSummary.setText(summary);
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
                    ContentTargeting.maxScansForQuota(videosPerApp())));
        } else {
            int scans = Math.max(0, preferences.getInt(ContentTargeting.KEY_ACTIVE_SCANS, 0));
            int maximum = Math.max(1, preferences.getInt(ContentTargeting.KEY_SESSION_MAX_SCANS,
                    ContentTargeting.maxScansForQuota(videosPerApp())));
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
        if (!SessionStore.isRunning(preferences)
                && !PreviewPlatformPolicy.isAutomaticTaskApproved(orderedSelectedPackages())) {
            ui.setEnabledLook(primaryActionButton, false);
            primaryActionButton.setText(R.string.preview_automatic_pending);
            return;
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

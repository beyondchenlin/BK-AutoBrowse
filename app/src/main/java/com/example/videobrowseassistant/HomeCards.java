package com.example.videobrowseassistant;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Home overview. Data is read from the existing task and statistics stores. */
final class HomeCards {
    final LinearLayout card;
    /** "使用步骤" block; shown as its own page opened from the settings option. */
    final LinearLayout guide;
    private final PageHost host;
    private final UiKit ui;
    private final Button start;
    private final Button permission;
    private final TextView permissionStatus;
    private final TextView actionHint;
    private final TextView plan;
    private TaskPage taskPage;
    private final TextView videos;
    private final TextView batches;
    private final TextView platforms;

    HomeCards(Activity activity, PageHost host) {
        this.host = host;
        ui = host.ui();
        card = ui.column();
        guide = ui.card();
        guide.addView(ui.sectionTitle(R.string.workflow_title), ui.matchWrap(0));
        guide.addView(ui.hint(PreviewPlatformPolicy.hasApprovedResearchPlatform()
                ? R.string.workflow_verified_mode : R.string.workflow_internal_test_mode), ui.matchWrap(8));
        guide.addView(ui.sectionTitle(R.string.workflow_step_permission), ui.matchWrap(16));
        permissionStatus = ui.text(R.string.service_disabled, 14, R.color.text_secondary);
        guide.addView(permissionStatus, ui.matchWrap(6));
        permission = ui.secondaryButton(R.string.primary_enable_service);
        permission.setId(R.id.home_permission);
        permission.setMinHeight(ui.dp(48));
        permission.setOnClickListener(v -> host.openAccessibilitySettings());
        guide.addView(permission, ui.matchWrap(8));
        guide.addView(ui.hint(R.string.workflow_permission_help), ui.matchWrap(8));
        guide.addView(ui.sectionTitle(R.string.workflow_step_plan), ui.matchWrap(16));
        plan = ui.text("", 14, R.color.text_secondary);
        guide.addView(plan, ui.matchWrap(6));
        Button edit = ui.secondaryButton(R.string.clean_task_edit);
        edit.setId(R.id.home_configure);
        edit.setMinHeight(ui.dp(48));
        edit.setOnClickListener(v -> host.navigateTo(MainActivity.Page.TASK));
        guide.addView(edit, ui.matchWrap(8));
        guide.addView(ui.sectionTitle(R.string.workflow_step_start), ui.matchWrap(16));
        actionHint = ui.hint(R.string.workflow_choose_plan);
        guide.addView(actionHint, ui.matchWrap(6));
        start = ui.primaryButton(R.string.clean_browse_start);
        start.setId(R.id.home_entry);
        start.setMinHeight(ui.dp(54));
        start.setOnClickListener(v -> {
            if (SessionStore.isRunning(host.preferences())) {
                host.stopSession();
            } else if (host.guidedReviewInProgress()) {
                host.navigateTo(MainActivity.Page.TASK);
            } else if (taskPage != null && taskPage.canStartAutomaticBrowsing()) {
                if (taskPage.hasUnsavedChanges() || taskPage.orderedSelectedPackages().isEmpty()) {
                    host.navigateTo(MainActivity.Page.TASK);
                } else {
                    host.performPrimaryAction();
                }
            } else if (taskPage != null && taskPage.canStartGuidedReview()) {
                host.startOrShowGuidedReview();
            } else {
                host.navigateTo(MainActivity.Page.TASK);
            }
        });
        guide.addView(start, ui.matchWrap(8));

        LinearLayout shortcuts = ui.row();
        for (Platform platform : PreviewPlatformPolicy.researchPlatforms()) {
            LinearLayout tile = ui.card();
            tile.setPadding(ui.dp(3), ui.dp(12), ui.dp(3), ui.dp(12));
            tile.setGravity(Gravity.CENTER);
            tile.setClickable(true);
            tile.setFocusable(true);
            tile.setContentDescription(activity.getString(platform.labelRes));
            tile.setOnClickListener(v -> MainActivity.launchPlatform(activity, platform.packageName));
            tile.addView(ui.platformIcon(platform, 40), new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
            TextView label = ui.text(platform.labelRes, 12, R.color.text_primary);
            label.setGravity(Gravity.CENTER);
            tile.addView(label, ui.matchWrap(8));
            LinearLayout.LayoutParams cell = ui.weighted(platform == Platform.REDNOTE ? 0 : 6);
            shortcuts.addView(tile, cell);
        }
        LinearLayout quick = ui.column();
        quick.addView(ui.sectionTitle(R.string.clean_task), ui.matchWrap(0));
        quick.addView(shortcuts, ui.matchWrap(8));
        card.addView(quick, ui.matchWrap(0));

        LinearLayout summary = ui.card();
        LinearLayout header = ui.row();
        header.addView(ui.sectionTitle(R.string.clean_records), ui.weighted());
        Button history = ui.secondaryButton(R.string.clean_progress);
        history.setOnClickListener(v -> host.navigateTo(MainActivity.Page.STATS));
        header.addView(history, ui.wrap());
        summary.addView(header, ui.matchWrap(0));
        LinearLayout metrics = ui.row();
        videos = addMetric(metrics, R.string.clean_video_records);
        batches = addMetric(metrics, R.string.clean_batches);
        platforms = addMetric(metrics, R.string.clean_platform_records);
        summary.addView(metrics, ui.matchWrap(16));
        card.addView(summary, ui.matchWrap(16));

        Button check = ui.secondaryButton(R.string.clean_check);
        check.setOnClickListener(v -> host.navigateTo(MainActivity.Page.CHECK));
        card.addView(check, ui.matchWrap(18));
    }

    private TextView addMetric(LinearLayout row, int labelRes) {
        LinearLayout cell = ui.column();
        cell.setGravity(Gravity.CENTER);
        TextView value = ui.text("0", 25, R.color.text_primary);
        value.setTypeface(Typeface.DEFAULT_BOLD);
        value.setGravity(Gravity.CENTER);
        cell.addView(value, ui.matchWrap(0));
        TextView label = ui.text(labelRes, 12, R.color.text_secondary);
        label.setGravity(Gravity.CENTER);
        cell.addView(label, ui.matchWrap(6));
        row.addView(cell, ui.weighted());
        return value;
    }

    void refreshAuthorization() {
        boolean enabled = host.isAccessibilityServiceEnabled();
        permissionStatus.setText(enabled ? R.string.service_enabled : R.string.service_disabled);
        permissionStatus.setTextColor(ui.color(enabled ? R.color.status_ok_text : R.color.text_secondary));
        permission.setText(enabled ? R.string.home_service_view_settings : R.string.primary_enable_service);
    }

    void refresh(TaskPage task) {
        taskPage = task;
        refreshAuthorization();
        TaskStatsStore.Snapshot data = TaskStatsStore.snapshot(host.preferences());
        videos.setText(String.valueOf(data.completedVideoTasks));
        batches.setText(String.valueOf(data.completedBatches));
        platforms.setText(String.valueOf(data.completedPlatformTasks));
        plan.setText(ui.string(R.string.clean_plan_summary, task.plannedPackages().size(), task.plannedTotal()));
        boolean running = SessionStore.isRunning(host.preferences());
        if (running) {
            actionHint.setText(R.string.workflow_running_hint);
            start.setText(R.string.primary_stop);
        } else if (host.guidedReviewInProgress()) {
            actionHint.setText(R.string.guided_home_in_progress);
            start.setText(R.string.guided_view);
        } else if (task.hasUnsavedChanges()) {
            actionHint.setText(R.string.workflow_save_hint);
            start.setText(R.string.clean_task_edit);
        } else if (task.plannedPackages().isEmpty()) {
            actionHint.setText(R.string.workflow_choose_plan);
            start.setText(R.string.clean_browse_start);
        } else if (task.canStartAutomaticBrowsing()) {
            actionHint.setText(task.automaticPlanApproved()
                    ? R.string.workflow_verified_hint : R.string.workflow_internal_test_hint);
            start.setText(host.isAccessibilityServiceEnabled()
                    ? R.string.workflow_start_saved : R.string.primary_enable_service);
        } else if (task.canStartGuidedReview()) {
            actionHint.setText(R.string.workflow_manual_hint);
            start.setText(R.string.guided_start);
        } else {
            actionHint.setText(R.string.workflow_install_hint);
            start.setText(R.string.clean_task_edit);
        }
    }
}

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
    private final PageHost host;
    private final UiKit ui;
    private final Button start;
    private final TextView plan;
    private final TextView videos;
    private final TextView batches;
    private final TextView platforms;

    HomeCards(Activity activity, PageHost host) {
        this.host = host;
        ui = host.ui();
        card = ui.column();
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
        card.addView(shortcuts, ui.matchWrap(0));

        start = ui.primaryButton(R.string.clean_browse_start);
        start.setMinHeight(ui.dp(54));
        start.setOnClickListener(v -> {
            if (SessionStore.isRunning(host.preferences())) {
                host.stopSession();
            } else {
                host.navigateTo(MainActivity.Page.TASK);
            }
        });
        card.addView(start, ui.matchWrap(24));

        LinearLayout task = ui.card();
        task.addView(ui.sectionTitle(R.string.clean_task), ui.matchWrap(0));
        plan = ui.text("", 14, R.color.text_secondary);
        task.addView(plan, ui.matchWrap(12));
        Button edit = ui.secondaryButton(R.string.clean_task_edit);
        edit.setOnClickListener(v -> host.navigateTo(MainActivity.Page.TASK));
        task.addView(edit, ui.matchWrap(14));
        card.addView(task, ui.matchWrap(24));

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

    void refresh(TaskPage task) {
        TaskStatsStore.Snapshot data = TaskStatsStore.snapshot(host.preferences());
        videos.setText(String.valueOf(data.completedVideoTasks));
        batches.setText(String.valueOf(data.completedBatches));
        platforms.setText(String.valueOf(data.completedPlatformTasks));
        plan.setText(ui.string(R.string.clean_plan_summary, task.plannedPackages().size(), task.plannedTotal()));
        start.setText(SessionStore.isRunning(host.preferences())
                ? R.string.primary_stop : R.string.clean_browse_start);
    }
}

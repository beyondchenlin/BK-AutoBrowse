package com.example.videobrowseassistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.view.Gravity;
import android.text.format.DateFormat;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.Date;

/** "统计与记录" page; its compact summary line is also shown on the home page. */
final class StatsPage {
    private final Activity activity;
    private final PageHost host;
    private final UiKit ui;
    private final SharedPreferences preferences;

    final LinearLayout card;
    private final TextView homeSummary;
    final TextView detailSummary;
    final LinearLayout historyContainer;
    final Button clearButton;
    private final TextView progressCount;
    private final TextView progressCaption;
    private final ProgressRing ring;
    private final LinearLayout platformRows;
    private final LinearLayout historySection;
    private boolean historyExpanded;

    StatsPage(Activity activity, PageHost host) {
        this.activity = activity;
        this.host = host;
        this.ui = host.ui();
        this.preferences = host.preferences();
        card = ui.column();
        LinearLayout progress = ui.card();
        FrameLayout dial = new FrameLayout(activity);
        ring = new ProgressRing(activity);
        FrameLayout.LayoutParams ringParams = new FrameLayout.LayoutParams(ui.dp(164), ui.dp(164));
        ringParams.gravity = Gravity.CENTER;
        dial.addView(ring, ringParams);
        LinearLayout value = ui.column();
        value.setGravity(Gravity.CENTER);
        progressCount = ui.text("0 / 0", 27, R.color.text_primary);
        progressCount.setTypeface(Typeface.DEFAULT_BOLD);
        progressCount.setGravity(Gravity.CENTER);
        value.addView(progressCount, ui.matchWrap(0));
        progressCaption = ui.text(R.string.session_idle, 12, R.color.text_secondary);
        progressCaption.setGravity(Gravity.CENTER);
        value.addView(progressCaption, ui.matchWrap(6));
        FrameLayout.LayoutParams valueParams = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        dial.addView(value, valueParams);
        progress.addView(dial, new LinearLayout.LayoutParams(-1, ui.dp(190)));
        homeSummary = ui.text(R.string.stats_empty_compact, 13, R.color.text_secondary);
        homeSummary.setGravity(Gravity.CENTER);
        progress.addView(homeSummary, ui.matchWrap(8));
        card.addView(progress, ui.matchWrap(0));

        platformRows = ui.card();
        card.addView(platformRows, ui.matchWrap(14));

        historySection = ui.card();
        Button history = ui.secondaryButton(R.string.clean_history);
        history.setMinHeight(ui.dp(48));
        history.setOnClickListener(v -> {
            historyExpanded = !historyExpanded;
            UiKit.setVisible(historySection, historyExpanded);
        });
        card.addView(history, ui.matchWrap(14));
        detailSummary = ui.text(R.string.stats_loading, 13, R.color.text_primary);
        detailSummary.setLineSpacing(0f, 1.18f);
        historySection.addView(detailSummary, ui.matchWrap(0));
        historyContainer = ui.column();
        historySection.addView(historyContainer, ui.matchWrap(10));
        clearButton = ui.secondaryButton(R.string.action_clear_stats);
        clearButton.setMinHeight(ui.dp(48));
        clearButton.setOnClickListener(v -> confirmClear());
        historySection.addView(clearButton, ui.matchWrap(10));
        card.addView(historySection, ui.matchWrap(12));
        UiKit.setVisible(historySection, false);
    }

    void setDetailed(boolean detailed) {
        UiKit.setVisible(historySection, detailed && historyExpanded);
    }

    void refreshProgress(TaskPage task) {
        boolean running = SessionStore.isRunning(preferences);
        SessionStore.Progress current = SessionStore.progress(preferences);
        java.util.List<String> queue = running && !current.isEmpty()
                ? current.queue : task.plannedPackages();
        int total = running && !current.isEmpty() ? current.total() : task.plannedTotal();
        int count = running ? Math.min(total, TaskStatsStore.activeVideoRecords(preferences)) : 0;
        progressCount.setText(ui.string(R.string.clean_progress_value, count, total));
        progressCaption.setText(running ? R.string.clean_recorded_progress
                : total == 0 ? R.string.session_idle : R.string.plan_not_started);
        ring.setFraction(total == 0 ? 0f : count / (float) total);
        platformRows.removeAllViews();
        for (Platform platform : PreviewPlatformPolicy.researchPlatforms()) {
            LinearLayout line = ui.row();
            line.addView(ui.platformIcon(platform, 32),
                    new LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)));
            LinearLayout body = ui.column();
            body.setPadding(ui.dp(10), 0, 0, 0);
            LinearLayout header = ui.row();
            header.addView(ui.text(platform.labelRes, 15, R.color.text_primary), ui.weighted());
            int index = queue.indexOf(platform.packageName);
            int quota = running && !current.isEmpty()
                    ? current.quotaFor(platform.packageName) : task.plannedQuota(platform.packageName);
            boolean known = !running || index >= current.activeIndex;
            int completed = running && index == current.activeIndex ? current.activeVideos : 0;
            String status = index < 0 ? ui.string(R.string.clean_not_selected)
                    : known ? ui.string(R.string.clean_progress_value, completed, quota)
                    : ui.string(R.string.clean_progress_unknown, quota);
            header.addView(ui.text(status, 13, R.color.text_secondary), ui.wrap());
            body.addView(header, ui.matchWrap(0));
            ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(Math.max(1, quota));
            bar.setProgress(index < 0 || !known ? 0 : completed);
            bar.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            body.addView(bar, new LinearLayout.LayoutParams(-1, ui.dp(8)));
            line.addView(body, ui.weighted());
            line.setMinimumHeight(ui.dp(58));
            platformRows.addView(line, ui.matchWrap(5));
        }
    }

    private void confirmClear() {
        new AlertDialog.Builder(activity)
                .setTitle(R.string.stats_clear_title)
                .setMessage(R.string.stats_clear_message)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_clear, (dialog, which) -> {
                    TaskStatsStore.clearHistory(preferences);
                    refresh();
                    host.toast(R.string.toast_stats_cleared, false);
                })
                .show();
    }

    private String formatTime(long epochMs) {
        return DateFormat.getMediumDateFormat(activity).format(new Date(epochMs)) + " "
                + DateFormat.getTimeFormat(activity).format(new Date(epochMs));
    }

    void refresh() {
        TaskStatsStore.Snapshot snapshot = TaskStatsStore.snapshot(preferences);
        if (snapshot.totalBatches == 0) {
            homeSummary.setText(R.string.stats_empty_compact);
            detailSummary.setText(R.string.stats_empty_detail);
        } else {
            homeSummary.setText(ui.string(R.string.stats_compact, snapshot.completedBatches,
                    snapshot.completedPlatformTasks, snapshot.completedVideoTasks,
                    snapshot.skippedPlatformTasks));
            int completionRate = Math.round(snapshot.completedBatches * 100f
                    / Math.max(1, snapshot.totalBatches));
            String last = snapshot.lastEndedAt <= 0L
                    ? ui.string(R.string.stats_none) : formatTime(snapshot.lastEndedAt);
            detailSummary.setText(ui.string(R.string.stats_detail,
                    snapshot.completedBatches, snapshot.totalBatches, completionRate,
                    snapshot.completedPlatformTasks, snapshot.completedVideoTasks,
                    snapshot.skippedPlatformTasks, last,
                    snapshot.lastReason.isEmpty() ? ui.string(R.string.stats_no_result)
                            : snapshot.lastReason));
        }
        historyContainer.removeAllViews();
        if (snapshot.history.isEmpty()) {
            historyContainer.addView(ui.text(R.string.stats_no_history, 12, R.color.text_secondary),
                    ui.matchWrap(0));
            return;
        }
        for (int index = snapshot.history.size() - 1; index >= 0; index--) {
            TaskStatsStore.HistoryEntry entry = TaskStatsStore.parseHistoryEntry(snapshot.history.get(index));
            if (entry == null) {
                continue;
            }
            TextView row = ui.text(ui.string(R.string.stats_history_row, formatTime(entry.endedAt),
                    entry.completedPlatforms, entry.completedVideos, entry.skippedPlatforms,
                    entry.reason), 12, R.color.text_body);
            row.setLineSpacing(0f, 1.12f);
            row.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));
            row.setBackgroundResource(R.drawable.bg_badge);
            historyContainer.addView(row, ui.matchWrap(6));
        }
    }
}

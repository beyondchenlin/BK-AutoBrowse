package com.example.videobrowseassistant;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.util.List;

/**
 * Assembles the pages, owns navigation, lifecycle, permissions and session start/stop. Page
 * content lives in {@link TaskPage}, {@link InteractionPage}, {@link RuntimePage},
 * {@link StatsPage} and {@link StatusCards}.
 */
public class MainActivity extends Activity implements PageHost {
    enum Page {
        HOME(R.string.page_home),
        TASK(R.string.page_task),
        INTERACTION(R.string.page_interaction),
        RUNTIME(R.string.page_runtime),
        STATS(R.string.page_stats),
        CHECK(R.string.clean_check),
        DIAGNOSTICS(R.string.diagnostics_card_title),
        GUIDE(R.string.workflow_title);

        final int titleRes;

        Page(int titleRes) {
            this.titleRes = titleRes;
        }
    }

    private static final String STATE_PAGE = "main.page";
    /** Literal instead of Manifest.permission.POST_NOTIFICATIONS (API 33) to avoid InlinedApi. */
    private static final String POST_NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS";
    private static final int NOTIFICATION_PERMISSION_REQUEST = 41;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean foreground;
    private final Runnable reviewPulse = new Runnable() {
        @Override
        public void run() {
            if (!foreground) {
                return;
            }
            if (currentPage == Page.HOME) {
                homeCards.refreshAuthorization();
            } else if (currentPage == Page.CHECK) {
                pageProbePage.refreshIfChanged();
            } else if (currentPage == Page.INTERACTION) {
                localResearchPage.expireReview();
            } else {
                return;
            }
            mainHandler.postDelayed(this, 1000L);
        }
    };
    private SharedPreferences preferences;
    private UiKit ui;
    private Page currentPage = Page.HOME;
    private TextView pageTitle;
    private ImageButton backButton;
    private HomeCards homeCards;
    private final GuidedReviewSession guidedReview = new GuidedReviewSession();
    private GuidedReviewCard guidedReviewCard;
    private ScrollView contentScroll;
    private ImageButton settingsButton;
    private Button[] navigationButtons;
    private final Page[] navigationPages = {Page.HOME, Page.TASK, Page.INTERACTION, Page.RUNTIME};
    private StatusCards statusCards;
    private TaskPage taskPage;
    private InteractionPage interactionPage;
    private LocalResearchPage localResearchPage;
    private RuntimePage runtimePage;
    private PageProbePage pageProbePage;
    private StatsPage statsPage;
    private Boolean lastKnownServiceEnabled;
    private boolean startPendingNotificationPermission;
    private Object backCallback;
    private AlertDialog shareDialog;

    private final SharedPreferences.OnSharedPreferenceChangeListener preferenceListener =
            (sharedPreferences, key) -> {
                // UI refresh only; the service is driven by SessionCommands, not by this listener.
                if (Diagnostics.KEY_ENTRIES.equals(key)) {
                    runOnUiThread(() -> runtimePage.refreshDiagnostics());
                } else if (key != null && isUiKey(key)) {
                    runOnUiThread(this::refreshAll);
                }
            };

    private static boolean isUiKey(String key) {
        return SessionKeys.SESSION_RUNNING.equals(key)
                || SessionKeys.ACTIVE_TASK_INDEX.equals(key)
                || SessionKeys.ACTIVE_TASK_VIDEO_COUNT.equals(key)
                || SessionKeys.COMPLETED_TASK_COUNT.equals(key)
                || SessionKeys.SESSION_SUMMARY.equals(key)
                || key.startsWith("stats_")
                || key.startsWith("content_targeting_active")
                || key.startsWith("content_targeting_last")
                || key.startsWith("comment_capture")
                || key.startsWith("comment_context")
                || key.equals(InteractionSession.KEY_COMMENT_PAUSED);
    }

    // ---- Lifecycle ---------------------------------------------------------------------------

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(AppLanguage.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        preferences = getSharedPreferences(SessionKeys.PREFS, MODE_PRIVATE);
        ui = new UiKit(this);
        Diagnostics.initialize(this);
        if (savedInstanceState != null) {
            currentPage = pageFrom(savedInstanceState.getString(STATE_PAGE));
            guidedReview.restore(savedInstanceState.getString("guided.plan"),
                    savedInstanceState.getString("guided.include", ""),
                    savedInstanceState.getString("guided.exclude", ""),
                    savedInstanceState.getInt("guided.completed", -1),
                    savedInstanceState.getString("guided.status"));
        }
        setContentView(buildContent());
        interactionPage.restoreState(savedInstanceState);
        preferences.registerOnSharedPreferenceChangeListener(preferenceListener);
        normalizeSessionState();
        applyPageVisibility();
        refreshAll();
        if (savedInstanceState == null) {
            offerShareImport(getIntent());
        }
        AppLanguage.migrateLegacySelection(this);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        offerShareImport(intent);
    }

    private void offerShareImport(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) {
            return;
        }
        // Never replay an external request on rotation or process restoration.
        setIntent(new Intent(this, MainActivity.class).setAction(Intent.ACTION_MAIN));
        if (shareDialog != null) {
            shareDialog.dismiss();
            shareDialog = null;
        }
        if (!"text/plain".equalsIgnoreCase(intent.getType())) {
            toast(R.string.share_invalid, true);
            return;
        }
        ShareIntake intake;
        try {
            intake = ShareIntake.parse(intent.getCharSequenceExtra(Intent.EXTRA_TEXT));
        } catch (RuntimeException malformedInput) {
            toast(R.string.share_invalid, true);
            return;
        }
        if (intake.kind == ShareIntake.Kind.DEFERRED_PLATFORM) {
            toast(R.string.platform_deferred, true);
            return;
        }
        if (intake.kind == ShareIntake.Kind.EMPTY || intake.kind == ShareIntake.Kind.TOO_LARGE) {
            toast(intake.kind == ShareIntake.Kind.TOO_LARGE ? R.string.share_too_large
                    : R.string.share_invalid, true);
            return;
        }
        String source = intake.hint == null ? getString(R.string.share_source_unknown)
                : getString(R.string.share_source_hint, getString(intake.hint.labelRes));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.share_import_title)
                .setMessage(getString(R.string.share_import_message, source, intake.displayText))
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.share_import_confirm, (selected, which) -> {
                    if (selected != shareDialog || isFinishing()) {
                        return;
                    }
                    navigateTo(Page.INTERACTION);
                    localResearchPage.importShare(intake);
                }).create();
        shareDialog = dialog;
        dialog.setOnDismissListener(dismissed -> {
            if (shareDialog == dismissed) {
                shareDialog = null;
            }
        });
        dialog.show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        foreground = true;
        normalizeSessionState();
        refreshAll();
        scheduleReviewPulse();
    }

    @Override
    protected void onPause() {
        foreground = false;
        mainHandler.removeCallbacks(reviewPulse);
        if (currentPage == Page.INTERACTION && localResearchPage != null) {
            localResearchPage.revokeReview();
        }
        super.onPause();
    }

    private void scheduleReviewPulse() {
        mainHandler.removeCallbacks(reviewPulse);
        if (foreground && (currentPage == Page.HOME
                || currentPage == Page.CHECK || currentPage == Page.INTERACTION)) {
            mainHandler.post(reviewPulse);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_PAGE, currentPage.name());
        interactionPage.saveState(outState);
        outState.putString("guided.plan", guidedReview.encodePlan());
        outState.putString("guided.include", guidedReview.includeTerms());
        outState.putString("guided.exclude", guidedReview.excludeTerms());
        outState.putInt("guided.completed", guidedReview.completed());
        outState.putString("guided.status", guidedReview.status().name());
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacksAndMessages(null);
        if (shareDialog != null) {
            shareDialog.dismiss();
        }
        interactionPage.shutdown();
        pageProbePage.clear();
        unregisterBackCallback();
        preferences.unregisterOnSharedPreferenceChangeListener(preferenceListener);
        super.onDestroy();
    }

    /** Pre-Android 13 back handling; API 33+ uses {@link OnBackInvokedDispatcher}. */
    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (currentPage != Page.HOME) {
            navigateTo(backDestination());
            return;
        }
        super.onBackPressed();
    }

    /** Visible for Robolectric tests. */
    Page currentPage() {
        return currentPage;
    }

    private static Page pageFrom(String name) {
        if (name != null) {
            for (Page page : Page.values()) {
                if (page.name().equals(name)) {
                    return page;
                }
            }
        }
        return Page.HOME;
    }

    // ---- Layout ------------------------------------------------------------------------------

    private LinearLayout buildContent() {
        LinearLayout shell = ui.column();
        shell.setBackgroundColor(ui.color(R.color.surface));
        LinearLayout pageHeader = ui.row();
        pageHeader.setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(12));
        backButton = ui.iconButton(R.string.clean_back, R.drawable.ic_nav_back);
        backButton.setContentDescription(getString(R.string.action_back_home));
        backButton.setOnClickListener(v -> navigateTo(backDestination()));
        pageHeader.addView(backButton, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        pageTitle = ui.text(currentPage.titleRes, 26, R.color.text_primary);
        pageTitle.setTypeface(Typeface.DEFAULT_BOLD);
        pageHeader.addView(pageTitle, ui.weighted());
        settingsButton = ui.iconButton(R.string.clean_settings, R.drawable.ic_nav_settings);
        settingsButton.setOnClickListener(v -> navigateTo(Page.RUNTIME));
        pageHeader.addView(settingsButton, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        shell.addView(pageHeader, ui.matchWrap(0));

        LinearLayout root = ui.column();
        root.setPadding(ui.dp(18), ui.dp(4), ui.dp(18), ui.dp(24));
        contentScroll = new ScrollView(this);
        contentScroll.setFillViewport(true);
        contentScroll.setClipToPadding(false);
        contentScroll.setVerticalScrollBarEnabled(false);
        contentScroll.addView(root, new ScrollView.LayoutParams(-1, -2));
        shell.addView(contentScroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        homeCards = new HomeCards(this, this);
        statusCards = new StatusCards(this, this);
        taskPage = new TaskPage(this, this);
        guidedReviewCard = new GuidedReviewCard(this, guidedReview);
        interactionPage = new InteractionPage(this, this);
        localResearchPage = new LocalResearchPage(this, this);
        runtimePage = new RuntimePage(this, this);
        pageProbePage = new PageProbePage(this, this);
        statsPage = new StatsPage(this, this);

        root.addView(homeCards.card, ui.matchWrap(0));
        root.addView(homeCards.guide, ui.matchWrap(0));
        root.addView(runtimePage.usageEntry, ui.matchWrap(0));
        root.addView(statusCards.serviceCard, ui.matchWrap(12));
        root.addView(guidedReviewCard.card, ui.matchWrap(0));
        root.addView(taskPage.settingsCard, ui.matchWrap(0));
        root.addView(localResearchPage.card, ui.matchWrap(0));
        root.addView(interactionPage.commentCard, ui.matchWrap(12));
        root.addView(interactionPage.gateway.card, ui.matchWrap(12));
        root.addView(pageProbePage.card, ui.matchWrap(0));
        root.addView(statsPage.card, ui.matchWrap(0));
        root.addView(statusCards.sessionCard, ui.matchWrap(12));
        root.addView(runtimePage.settingsCard, ui.matchWrap(0));
        root.addView(runtimePage.diagnosticsCard, ui.matchWrap(0));

        LinearLayout navigation = ui.row();
        navigation.setBackgroundColor(ui.color(R.color.card));
        navigation.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(4));
        int[] labels = {R.string.clean_overview, R.string.clean_browse, R.string.clean_drafts,
                R.string.clean_settings};
        int[] icons = {R.drawable.ic_nav_home, R.drawable.ic_nav_play, R.drawable.ic_nav_draft,
                R.drawable.ic_nav_settings};
        navigationButtons = new Button[navigationPages.length];
        for (int i = 0; i < navigationPages.length; i++) {
            Page destination = navigationPages[i];
            Button button = ui.navButton(labels[i], icons[i]);
            button.setOnClickListener(v -> navigateTo(destination));
            navigationButtons[i] = button;
            navigation.addView(button, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        View navigationDivider = new View(this);
        navigationDivider.setBackgroundColor(ui.color(R.color.border));
        shell.addView(navigationDivider, new LinearLayout.LayoutParams(-1, ui.dp(1)));
        shell.addView(navigation, ui.matchWrap(0));
        SystemBarLayout.install(this, shell, pageHeader, navigation);
        return shell;
    }

    // ---- Navigation --------------------------------------------------------------------------

    @Override
    public void useCapturedCommentContext(String text) {
        interactionPage.loadCapturedContext(text);
        navigateTo(Page.INTERACTION);
    }

    @Override
    public void navigateTo(Page page) {
        if (currentPage == Page.INTERACTION && page != Page.INTERACTION) {
            localResearchPage.clear();
        }
        if (currentPage == Page.CHECK && page != Page.CHECK) {
            pageProbePage.clear();
        }
        currentPage = page == null ? Page.HOME : page;
        applyPageVisibility();
        contentScroll.post(() -> contentScroll.scrollTo(0, 0));
        refreshAll();
        scheduleReviewPulse();
    }

    private void applyPageVisibility() {
        boolean home = currentPage == Page.HOME;
        pageTitle.setText(home ? R.string.clean_app_title : currentPage.titleRes);
        UiKit.setVisible(backButton, currentPage == Page.TASK || currentPage == Page.CHECK
                || currentPage == Page.STATS || currentPage == Page.DIAGNOSTICS
                || currentPage == Page.GUIDE);
        UiKit.setVisible(settingsButton, home);
        UiKit.setVisible(homeCards.card, home);
        UiKit.setVisible(homeCards.guide, currentPage == Page.GUIDE);
        UiKit.setVisible(statusCards.serviceCard, currentPage == Page.RUNTIME);
        UiKit.setVisible(statusCards.sessionCard, currentPage == Page.STATS
                && SessionStore.isRunning(preferences));
        UiKit.setVisible(runtimePage.usageEntry, currentPage == Page.RUNTIME);
        UiKit.setVisible(runtimePage.settingsCard, currentPage == Page.RUNTIME);
        UiKit.setVisible(pageProbePage.card, currentPage == Page.CHECK);
        UiKit.setVisible(runtimePage.diagnosticsCard, currentPage == Page.DIAGNOSTICS);
        refreshGuidedVisibility();
        UiKit.setVisible(interactionPage.commentCard, currentPage == Page.INTERACTION);
        UiKit.setVisible(interactionPage.gateway.card, currentPage == Page.RUNTIME);
        UiKit.setVisible(localResearchPage.card, currentPage == Page.INTERACTION);
        UiKit.setVisible(statsPage.card, currentPage == Page.STATS);
        statsPage.setDetailed(currentPage == Page.STATS);
        for (int i = 0; i < navigationPages.length; i++) {
            boolean selected = currentPage == navigationPages[i]
                    || (navigationPages[i] == Page.TASK
                        && (currentPage == Page.CHECK || currentPage == Page.STATS))
                    || (navigationPages[i] == Page.RUNTIME
                        && (currentPage == Page.DIAGNOSTICS || currentPage == Page.GUIDE));
            ui.selectNav(navigationButtons[i], selected);
        }
        updateBackCallback();
    }

    /** Back returns to the overview, except the "使用步骤" page, which returns to settings. */
    private Page backDestination() {
        return currentPage == Page.GUIDE ? Page.RUNTIME : Page.HOME;
    }

    /** On API 33+ intercept back only while a sub-page is shown, so home still exits normally. */
    private void updateBackCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return;
        }
        if (currentPage == Page.HOME) {
            unregisterBackCallback();
        } else if (backCallback == null) {
            registerBackCallback();
        }
    }

    private void registerBackCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return;
        }
        OnBackInvokedCallback callback = () -> navigateTo(backDestination());
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
        backCallback = callback;
    }

    private void unregisterBackCallback() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && backCallback != null) {
            unregisterBackCallbackApi33();
        }
    }

    private void unregisterBackCallbackApi33() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return;
        }
        getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback((OnBackInvokedCallback) backCallback);
        backCallback = null;
    }

    // ---- PageHost ----------------------------------------------------------------------------

    @Override
    public SharedPreferences preferences() {
        return preferences;
    }

    @Override
    public UiKit ui() {
        return ui;
    }

    @Override
    public void toast(int stringRes, boolean longDuration, Object... args) {
        Toast.makeText(this, ui.string(stringRes, args),
                longDuration ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show();
    }

    @Override
    public void refreshAll() {
        if (statusCards == null) {
            return;
        }
        boolean serviceEnabled = isAccessibilityServiceEnabled();
        if (lastKnownServiceEnabled == null || lastKnownServiceEnabled != serviceEnabled) {
            Diagnostics.info(this, serviceEnabled
                    ? "无障碍执行服务状态：已开启。发行验收仍未通过，仅可由你主动启动内部测试。"
                    : "无障碍执行服务状态：未开启；请通过系统设置开启自动滑动服务。打开应用不会自动开始浏览。");
            lastKnownServiceEnabled = serviceEnabled;
        }
        InteractionSession.clearExpired(preferences, System.currentTimeMillis());
        statusCards.refresh(serviceEnabled, SessionStore.isRunning(preferences),
                StatusCards.sessionSummary(this, preferences));
        taskPage.refresh();
        interactionPage.refresh();
        runtimePage.refresh();
        pageProbePage.refresh();
        statsPage.refresh();
        statsPage.refreshProgress(taskPage);
        homeCards.refresh(taskPage);
        guidedReviewCard.refresh();
        refreshGuidedVisibility();
        UiKit.setVisible(statusCards.sessionCard, currentPage == Page.STATS
                && SessionStore.isRunning(preferences));
    }

    @Override
    public boolean isAccessibilityServiceEnabled() {
        AccessibilityManager manager = getSystemService(AccessibilityManager.class);
        if (manager == null) {
            return false;
        }
        ComponentName expected = new ComponentName(this, AutoSwipeAccessibilityService.class);
        List<AccessibilityServiceInfo> enabled = manager.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
        for (AccessibilityServiceInfo info : enabled) {
            if (info.getResolveInfo() == null) {
                continue;
            }
            ServiceInfo serviceInfo = info.getResolveInfo().serviceInfo;
            if (serviceInfo != null && expected.equals(
                    new ComponentName(serviceInfo.packageName, serviceInfo.name))) {
                return true;
            }
        }
        return false;
    }

    private void refreshGuidedVisibility() {
        UiKit.setVisible(guidedReviewCard.card, currentPage == Page.TASK
                && guidedReview.status() != GuidedReviewSession.Status.IDLE);
        UiKit.setVisible(taskPage.settingsCard, currentPage == Page.TASK
                && !guidedReview.inProgress());
    }

    @Override
    public boolean guidedReviewInProgress() {
        return guidedReview.inProgress();
    }

    @Override
    public void startOrShowGuidedReview() {
        if (guidedReview.inProgress()) {
            navigateTo(Page.TASK);
            return;
        }
        if (SessionStore.isRunning(preferences) || startPendingNotificationPermission
                || taskPage.hasUnsavedChanges() || taskPage.orderedSelectedPackages().isEmpty()) {
            toast(R.string.guided_start_blocked, true);
            return;
        }
        if (!guidedReview.start(taskPage.savedPlan(),
                preferences.getString(ContentTargeting.KEY_INCLUDE_TERMS, ""),
                preferences.getString(ContentTargeting.KEY_EXCLUDE_TERMS, ""))) {
            toast(R.string.guided_start_blocked, true);
            return;
        }
        navigateTo(Page.TASK);
    }

    void openGuidedCurrent() {
        if (!guidedReview.active()) {
            return;
        }
        pageProbePage.clear();
        if (!launchPlatform(this, guidedReview.currentPackage())) {
            guidedReview.pause();
            refreshAll();
        }
    }

    void checkGuidedCurrent() {
        if (!guidedReview.active()) {
            return;
        }
        String current = guidedReview.currentPackage();
        navigateTo(Page.CHECK);
        pageProbePage.selectPlatform(current);
    }

    void toggleGuidedPause() {
        if (guidedReview.active()) {
            guidedReview.pause();
            pageProbePage.clear();
        } else {
            guidedReview.resume();
        }
        refreshAll();
    }

    void stopGuidedReview() {
        if (guidedReview.stop()) {
            pageProbePage.clear();
            refreshAll();
        }
    }

    void completeGuidedCurrent(String expected) {
        if (guidedReview.completeCurrent(expected)) {
            pageProbePage.clear();
            refreshAll();
        }
    }

    @Override
    public void requestPageProbeAuthorization() {
        if (ReadOnlyPageProbeService.STATE.isConnected()) {
            navigateTo(Page.CHECK);
        } else {
            pageProbePage.showPermissionDisclosure();
        }
    }

    @Override
    public void openAccessibilitySettings() {
        if (!preferences.getBoolean(SessionKeys.ACCESSIBILITY_CONSENT, false)) {
            showAccessibilityDisclosure(this::openAccessibilitySettings);
            return;
        }
        String registrationIssue = StatusCards.registrationIssue(this);
        if (registrationIssue != null) {
            Diagnostics.error(this, "无法引导开启无障碍服务：" + registrationIssue);
            toast(R.string.toast_service_config_failed, true);
            return;
        }
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            Diagnostics.info(this, "已打开系统“无障碍”总页面。请在已安装的服务中开启“BK 智能浏览助手无障碍服务”。开启后不会自动开始浏览。");
            toast(R.string.toast_find_service, true);
        } catch (ActivityNotFoundException exception) {
            Diagnostics.error(this, "无法打开系统无障碍设置：" + exception.getClass().getSimpleName() + "。");
            toast(R.string.toast_open_accessibility_failed, true);
        }
    }

    private void showAccessibilityDisclosure(Runnable onConsent) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.browse_accessibility_consent_title)
                .setMessage(R.string.browse_accessibility_consent_message)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.browse_accessibility_consent_accept, (dialog, which) -> {
                    preferences.edit().putBoolean(SessionKeys.ACCESSIBILITY_CONSENT, true).apply();
                    onConsent.run();
                })
                .show();
    }

    @Override
    public void openAppDetailsSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.parse("package:" + getPackageName())));
            Diagnostics.info(this, "已打开本应用详情。若服务未显示或开关不可点，请在右上角更多菜单中查找“允许受限设置”，完成后返回无障碍页面重试。");
            toast(R.string.toast_restricted_settings, true);
        } catch (ActivityNotFoundException exception) {
            Diagnostics.error(this, "无法打开本应用详情：" + exception.getClass().getSimpleName() + "。");
            toast(R.string.toast_open_details_failed, true);
        }
    }

    @Override
    public boolean areNotificationsEnabled() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        return manager != null && manager.areNotificationsEnabled();
    }

    @Override
    public void requestNotificationAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
                && shouldAskNotificationPermission()) {
            requestPermissions(new String[]{POST_NOTIFICATIONS},
                    NOTIFICATION_PERMISSION_REQUEST);
            return;
        }
        // Permission was denied permanently or notifications are blocked in settings.
        try {
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        } catch (ActivityNotFoundException exception) {
            openAppDetailsSettings();
        }
    }

    /** The system dialog can be shown before the first answer and after a single denial. */
    private boolean shouldAskNotificationPermission() {
        String key = "notification_permission_requested";
        boolean askedBefore = preferences.getBoolean(key, false);
        preferences.edit().putBoolean(key, true).apply();
        return !askedBefore || shouldShowRequestPermissionRationale(POST_NOTIFICATIONS);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != NOTIFICATION_PERMISSION_REQUEST) {
            return;
        }
        boolean granted = grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        Diagnostics.info(this, granted ? "通知权限已授予。" : "通知权限未授予；通知栏的停止和评论入口不可用。");
        if (!granted) {
            toast(R.string.toast_notifications_denied, true);
        }
        if (startPendingNotificationPermission) {
            startPendingNotificationPermission = false;
            // Start regardless of the answer; the session works without the notification.
            startSession(false);
        }
        refreshAll();
    }

    // ---- Session -----------------------------------------------------------------------------

    @Override
    public void performPrimaryAction() {
        if (SessionStore.isRunning(preferences)) {
            stopSession();
        } else {
            startSession(true);
        }
    }

    /**
     * @param allowPermissionPrompt {@code false} when called back from the permission result, so
     *                              a denial never leads to a second prompt for the same start.
     */
    private void startSession(boolean allowPermissionPrompt) {
        if (guidedReview.inProgress()) {
            navigateTo(Page.TASK);
            return;
        }
        if (taskPage.hasUnsavedChanges()) {
            toast(R.string.plan_save_before_start, false);
            return;
        }
        if (taskPage.plannedPackages().isEmpty()) {
            toast(R.string.toast_select_platform_first, false);
            return;
        }
        if (taskPage.orderedSelectedPackages().isEmpty()) {
            toast(R.string.plan_missing_platform, true);
            return;
        }
        if (!PreviewPlatformPolicy.isInternalTestTaskExecutable(taskPage.orderedSelectedPackages())) {
            toast(R.string.preview_automatic_pending, true);
            return;
        }
        if (!isAccessibilityServiceEnabled()) {
            Diagnostics.error(this, "无法启动会话：无障碍服务未开启。");
            toast(R.string.toast_enable_service_first, true);
            openAccessibilitySettings();
            return;
        }
        if (!preferences.getBoolean(SessionKeys.ACCESSIBILITY_CONSENT, false)) {
            showAccessibilityDisclosure(() -> startSession(allowPermissionPrompt));
            return;
        }
        if (!SessionCommands.isConnected()) {
            toast(R.string.summary_service_disconnected, true);
            return;
        }
        List<String> queue = taskPage.orderedSelectedPackages();
        if (queue.isEmpty()) {
            Diagnostics.error(this, "无法启动会话：没有勾选可用的平台。");
            toast(R.string.toast_select_platform_first, true);
            return;
        }
        ContentTargeting.Config targeting = ContentTargeting.savedConfig(preferences);
        if (targeting.enabled && !preferences.getBoolean(ContentTargeting.KEY_DISCLOSURE_ACCEPTED, false)) {
            Diagnostics.error(this, "无法启动内容定向：尚未完成内容读取披露确认。");
            toast(R.string.toast_targeting_consent_required, true);
            return;
        }
        if (targeting.enabled && !targeting.isReady()) {
            Diagnostics.error(this, "无法启动内容定向：未填写可用的想看方向。");
            toast(R.string.toast_targeting_terms_required, true);
            return;
        }
        // Ask for notification permission before launching the target app; otherwise the
        // permission dialog and the target app compete for the foreground and the user loses
        // the notification controls for the first session.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
                && allowPermissionPrompt
                && shouldAskNotificationPermission()) {
            startPendingNotificationPermission = true;
            Diagnostics.info(this, "启动前请求通知权限，授权结果返回后再启动会话。");
            requestPermissions(new String[]{POST_NOTIFICATIONS},
                    NOTIFICATION_PERMISSION_REQUEST);
            return;
        }
        interactionPage.cancelPendingGatewayRequest();
        ResearchPlan plan = taskPage.savedPlan();
        long startedAt = System.currentTimeMillis();
        SessionStore.start(preferences, plan, startedAt, targeting,
                getString(targeting.isReady() ? R.string.summary_starting_targeted
                        : R.string.summary_starting));
        if (!SessionCommands.dispatch(SessionCommands.Command.SESSION_STARTED)
                || !SessionStore.isRunning(preferences)) {
            if (SessionStore.isRunning(preferences)) {
                SessionStore.stop(preferences, getString(R.string.summary_service_disconnected),
                        false, System.currentTimeMillis());
            }
            refreshAll();
            return;
        }
        String first = queue.get(0);
        boolean commentEnabled = EngagementSession.isCommentEnabled(preferences);
        Diagnostics.info(this, "多平台会话已创建：" + queue.size() + " 个平台，计划共 "
                + plan.total() + " 条，独立配额已冻结。"
                + (SessionStore.hasTimeLimit(preferences) ? "整批限时 30 分钟。" : "整批不限时。")
                + (targeting.isReady() ? "内容定向已冻结。" : "普通浏览模式。")
                + EngagementPlan.describe(EngagementPlan.loadOrCreate(preferences), commentEnabled)
                + "互动开关：点赞" + (EngagementSession.isLikeEnabled(preferences) ? "开" : "关")
                + "、收藏" + (EngagementSession.isFavoriteEnabled(preferences) ? "开" : "关")
                + "、评论" + (commentEnabled ? "开" : "关") + "。"
                + "正在打开 " + Platform.labelFor(first) + "。");
        if (!launchPlatform(this, first)) {
            SessionStore.stop(preferences, getString(R.string.summary_start_failed), false,
                    System.currentTimeMillis());
            SessionCommands.dispatch(SessionCommands.Command.SESSION_STOPPED);
            Diagnostics.error(this, "会话已取消：第一个平台无法打开。请确认应用未被停用或受系统限制。");
            toast(R.string.toast_first_platform_failed, true);
            refreshAll();
            return;
        }
        toast(R.string.toast_session_started, false);
        navigateTo(Page.HOME);
    }

    @Override
    public void stopSession() {
        interactionPage.cancelPendingGatewayRequest();
        SessionStore.stop(preferences, getString(R.string.summary_stopped_by_user), false,
                System.currentTimeMillis());
        SessionCommands.dispatch(SessionCommands.Command.SESSION_STOPPED);
        interactionPage.clearTransientUi();
        Diagnostics.info(this, "用户在应用内停止了多平台任务。");
        toast(R.string.toast_session_stopped, false);
        refreshAll();
    }

    /** Launches a supported platform's main activity; returns {@code false} when it cannot. */
    static boolean launchPlatform(Context context, String packageName) {
        if (PreviewPlatformPolicy.readiness(packageName) == PreviewPlatformPolicy.Readiness.UNSUPPORTED) {
            Toast.makeText(context, R.string.platform_deferred, Toast.LENGTH_SHORT).show();
            return false;
        }
        Intent launch = PlatformLaunchIntent.forPackage(context.getPackageManager(), packageName);
        if (launch == null) {
            launch = PlatformLaunchIntent.xhsHomeFallback(packageName);
        }
        if (launch == null) {
            Diagnostics.error(context, "无法打开 " + Platform.labelFor(packageName) + "：系统没有提供启动入口。");
            Toast.makeText(context, R.string.toast_no_launch_entry, Toast.LENGTH_SHORT).show();
            return false;
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(launch);
            Diagnostics.info(context, "已请求打开平台：" + Platform.labelFor(packageName) + "。");
            return true;
        } catch (ActivityNotFoundException | SecurityException exception) {
            Diagnostics.error(context, "无法打开 " + Platform.labelFor(packageName) + "："
                    + exception.getClass().getSimpleName() + "。");
            Toast.makeText(context, R.string.toast_open_platform_failed, Toast.LENGTH_LONG).show();
            return false;
        }
    }

    /** Stops a persisted session that can no longer be running (expired or service disabled). */
    private void normalizeSessionState() {
        if (!SessionStore.isRunning(preferences)) {
            return;
        }
        boolean expired = SessionStore.isExpired(preferences, System.currentTimeMillis());
        SessionRunner restored = SessionRunner.restore(preferences);
        if (!expired && isAccessibilityServiceEnabled() && SessionCommands.isConnected() && restored != null
                && PreviewPlatformPolicy.isInternalTestTaskExecutable(restored.queue())) {
            return;
        }
        int summaryId = R.string.summary_service_off;
        if (expired) {
            summaryId = SessionStore.hasTimeLimit(preferences)
                    ? R.string.summary_expired : R.string.summary_invalid_session_time;
        }
        String summary = getString(summaryId);
        Diagnostics.error(this, "会话已停止：" + summary + "。");
        SessionStore.stop(preferences, summary, false, System.currentTimeMillis());
        SessionCommands.dispatch(SessionCommands.Command.SESSION_STOPPED);
        interactionPage.clearTransientUi();
    }
}

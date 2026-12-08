package com.example.videobrowseassistant;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Own-app synthetic page, deliberately not a real platform adapter. */
public final class PageProbeDemoActivity extends Activity {
    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(AppLanguage.wrap(base));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        UiKit ui = new UiKit(this);
        LinearLayout root = ui.column();
        root.setPadding(ui.dp(24), ui.dp(48), ui.dp(24), ui.dp(24));
        root.addView(ui.sectionTitle(R.string.probe_demo_title), ui.matchWrap(0));
        TextView description = ui.hint(R.string.probe_demo_body);
        root.addView(description, ui.matchWrap(12));
        if (getIntent().getBooleanExtra("nonvideo", false)) {
            EditText mockInput = new EditText(this);
            mockInput.setHint(R.string.observation_demo_input);
            mockInput.setFocusable(false);
            mockInput.setFocusableInTouchMode(false);
            root.addView(mockInput, ui.matchWrap(8));
        } else {
            addControl(root, ui, R.string.observation_demo_player, "播放视频");
            addControl(root, ui, R.string.observation_demo_comments, "查看评论");
            addControl(root, ui, R.string.observation_demo_liked, "已点赞");
            addControl(root, ui, R.string.observation_demo_unsaved, "未收藏");
        }
        Button close = ui.primaryButton(R.string.probe_demo_return);
        close.setMinHeight(ui.dp(48));
        close.setOnClickListener(v -> finish());
        root.addView(close, ui.matchWrap(24));
        SystemBarLayout.install(this, root, root, null);
        setContentView(root);
    }

    private void addControl(LinearLayout root, UiKit ui, int resId, String description) {
        Button button = ui.secondaryButton(resId);
        button.setContentDescription(description);
        button.setClickable(true);
        button.setMinHeight(ui.dp(44));
        root.addView(button, ui.matchWrap(4));
    }
}

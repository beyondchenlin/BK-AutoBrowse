package com.example.videobrowseassistant;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Own-app synthetic page, deliberately not a real platform adapter. */
public final class PageProbeDemoActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        UiKit ui = new UiKit(this);
        LinearLayout root = ui.column();
        root.setPadding(ui.dp(24), ui.dp(48), ui.dp(24), ui.dp(24));
        root.addView(ui.sectionTitle(R.string.probe_demo_title), ui.matchWrap(0));
        TextView description = ui.hint(R.string.probe_demo_body);
        root.addView(description, ui.matchWrap(12));
        Button close = ui.primaryButton(R.string.probe_demo_return);
        close.setMinHeight(ui.dp(48));
        close.setOnClickListener(v -> finish());
        root.addView(close, ui.matchWrap(24));
        setContentView(root);
    }
}

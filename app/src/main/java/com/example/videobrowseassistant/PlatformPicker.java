package com.example.videobrowseassistant;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Compact native platform selector; phase-one policy is the sole source of options. */
final class PlatformPicker {
    final LinearLayout view;
    private final UiKit ui;
    private final Platform[] platforms = PreviewPlatformPolicy.researchPlatforms();
    private final LinearLayout[] tiles = new LinearLayout[platforms.length];
    private int selection;
    private Runnable changed;

    PlatformPicker(Activity activity, UiKit ui) {
        this.ui = ui;
        view = ui.row();
        for (int i = 0; i < platforms.length; i++) {
            final int index = i;
            Platform platform = platforms[i];
            LinearLayout tile = ui.column();
            tile.setGravity(Gravity.CENTER);
            tile.setMinimumHeight(ui.dp(88));
            tile.setPadding(ui.dp(2), ui.dp(10), ui.dp(2), ui.dp(10));
            tile.setClickable(true);
            tile.setFocusable(true);
            tile.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            tile.setContentDescription(activity.getString(platform.labelRes));
            tile.setOnClickListener(v -> setSelection(index));
            tile.addView(ui.platformIcon(platform, 34), new LinearLayout.LayoutParams(ui.dp(34), ui.dp(34)));
            TextView label = ui.text(platform.labelRes, 12, R.color.text_primary);
            label.setGravity(Gravity.CENTER);
            label.setTypeface(Typeface.DEFAULT_BOLD);
            label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            tile.addView(label, ui.matchWrap(7));
            tiles[i] = tile;
            view.addView(tile, ui.weighted(i == platforms.length - 1 ? 0 : 6));
        }
        renderSelection();
    }

    int getSelectedItemPosition() {
        return selection;
    }

    void setOnSelectionChanged(Runnable listener) {
        changed = listener;
    }

    void setSelection(int index) {
        if (index < 0 || index >= platforms.length || index == selection) {
            return;
        }
        selection = index;
        renderSelection();
        if (changed != null) {
            changed.run();
        }
    }

    private void renderSelection() {
        for (int i = 0; i < tiles.length; i++) {
            LinearLayout tile = tiles[i];
            boolean selected = i == selection;
            GradientDrawable shape = new GradientDrawable();
            shape.setCornerRadius(ui.dp(14));
            shape.setColor(ui.color(selected ? R.color.brand_blue_light : R.color.card));
            shape.setStroke(ui.dp(1), ui.color(selected ? R.color.brand_blue : R.color.border));
            tile.setBackground(shape);
            tile.setSelected(selected);
        }
    }
}

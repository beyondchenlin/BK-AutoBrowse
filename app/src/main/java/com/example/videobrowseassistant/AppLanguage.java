package com.example.videobrowseassistant;

import android.app.Activity;
import android.app.LocaleManager;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.os.LocaleList;

/** Chinese is the product default; explicit Android app-language choices take precedence. */
final class AppLanguage {
    private static final String PREFS = "bk_language";
    private static final String KEY = "selected";
    static final String CHINESE = "zh-CN";
    static final String ENGLISH = "en";

    private AppLanguage() {
    }

    static String normalize(String tag) {
        return tag != null && java.util.Locale.forLanguageTag(tag).getLanguage().equals("en")
                ? ENGLISH : CHINESE;
    }

    static String current(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            LocaleManager manager = context.getSystemService(LocaleManager.class);
            if (manager != null) {
                LocaleList locales = manager.getApplicationLocales();
                if (!locales.isEmpty()) {
                    return normalize(locales.get(0).toLanguageTag());
                }
            }
        }
        return normalize(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, CHINESE));
    }

    static Context wrap(Context base) {
        Configuration override = new Configuration(base.getResources().getConfiguration());
        override.setLocales(LocaleList.forLanguageTags(current(base)));
        return base.createConfigurationContext(override);
    }

    static void migrateLegacySelection(Activity activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return;
        }
        android.content.SharedPreferences stored = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        LocaleManager manager = activity.getSystemService(LocaleManager.class);
        if (manager != null && stored.contains(KEY)) {
            if (manager.getApplicationLocales().isEmpty()) {
                manager.setApplicationLocales(LocaleList.forLanguageTags(normalize(stored.getString(KEY, CHINESE))));
            }
            stored.edit().remove(KEY).apply();
        }
    }

    static void select(Activity activity, String tag) {
        String selected = normalize(tag);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            LocaleManager manager = activity.getSystemService(LocaleManager.class);
            if (manager != null) {
                manager.setApplicationLocales(LocaleList.forLanguageTags(selected));
                return;
            }
        }
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, selected).apply();
        activity.recreate();
    }
}

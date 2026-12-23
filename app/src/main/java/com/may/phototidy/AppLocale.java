package com.may.phototidy;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import java.util.Locale;

/** Persists an optional in-app language override ("", "en", or "zh"). */
final class AppLocale {
  private static final String PREFS = "app_settings";
  private static final String KEY = "language";

  private AppLocale() {}

  static String get(Context context) {
    return prefs(context).getString(KEY, "");
  }

  static void set(Context context, String tag) {
    prefs(context).edit().putString(KEY, tag == null ? "" : tag).apply();
  }

  static Context wrap(Context base) {
    String tag = get(base);
    if (tag.isEmpty()) return base;
    Locale locale = Locale.forLanguageTag(tag);
    Configuration config = new Configuration(base.getResources().getConfiguration());
    config.setLocale(locale);
    return base.createConfigurationContext(config);
  }

  private static SharedPreferences prefs(Context context) {
    return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
  }
}

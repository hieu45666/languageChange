package com.hieudm.languagechange;

import android.app.Activity;
import android.app.LocaleManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.LocaleList;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Main activity demonstrating Android 13+ (API 33+) per-app language APIs:
 * 1) {@link LocaleManager} for changing this app's own language.
 * 2) {@link Settings#ACTION_APP_LOCALE_SETTINGS} for opening system per-app language settings.
 */
public class MainActivity extends Activity {

    private static final String[][] SUPPORTED_LANGUAGES = {
        { "", "System" },
        { "vi", "Tiếng Việt" },
        { "en", "English" },
        { "ja", "日本語" },
        { "ko", "한국어" },
        { "zh-CN", "中文 (简体)" },
        { "fr", "Français" }
    };

    private LocaleManager localeManager;
    private TextView tvCurrentLanguage;
    private final List<AppEntry> allApps = new ArrayList<>();
    private final List<AppEntry> filteredApps = new ArrayList<>();
    private AppListAdapter adapter;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        localeManager = getSystemService(LocaleManager.class);
        tvCurrentLanguage = findViewById(R.id.tvCurrentLanguage);

        setupLanguageButtons();
        updateCurrentLanguageLabel();
        setupAppList();
        loadInstalledLauncherApps();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }

    private void setupLanguageButtons() {
        LinearLayout container = findViewById(R.id.llLanguageButtons);
        int marginEnd = dpToPx(8);

        for (int i = 0; i < SUPPORTED_LANGUAGES.length; i++) {
            final String tag = SUPPORTED_LANGUAGES[i][0];
            final String label = (i == 0) ? getString(R.string.system_default) : SUPPORTED_LANGUAGES[i][1];

            Button button = new Button(this);
            button.setText(label);
            button.setAllCaps(false);

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            );
            params.setMarginEnd(marginEnd);
            button.setLayoutParams(params);

            button.setOnClickListener(v -> applyAppLocale(tag, label));
            container.addView(button);
        }
    }

    private void applyAppLocale(String languageTag, String displayLabel) {
        if (localeManager == null) {
            return;
        }
        LocaleList locales = languageTag.isEmpty()
            ? LocaleList.getEmptyLocaleList()
            : LocaleList.forLanguageTags(languageTag);

        localeManager.setApplicationLocales(locales);
        Toast.makeText(this, getString(R.string.language_updated, displayLabel), Toast.LENGTH_SHORT).show();
        updateCurrentLanguageLabel();
    }

    private void updateCurrentLanguageLabel() {
        if (localeManager == null) {
            return;
        }
        LocaleList current = localeManager.getApplicationLocales();
        String label;
        if (current.isEmpty()) {
            label = getString(R.string.system_default);
        } else {
            Locale locale = current.get(0);
            label = locale.getDisplayName(locale) + " (" + locale.toLanguageTag() + ")";
        }
        tvCurrentLanguage.setText(getString(R.string.current_language_label, label));
    }

    private void setupAppList() {
        ListView lvApps = findViewById(R.id.lvApps);
        adapter = new AppListAdapter(filteredApps);
        lvApps.setAdapter(adapter);
        lvApps.setOnItemClickListener((parent, view, position, id) -> {
            AppEntry entry = filteredApps.get(position);
            openPerAppLanguageSettings(entry.packageName);
        });

        EditText etSearch = findViewById(R.id.etSearch);
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                filterApps(s == null ? "" : s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) { }
        });
    }

    private void loadInstalledLauncherApps() {
        executor.execute(() -> {
            PackageManager pm = getPackageManager();
            Intent mainIntent = new Intent(Intent.ACTION_MAIN);
            mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);

            List<ResolveInfo> resolveInfos = pm.queryIntentActivities(
                mainIntent,
                PackageManager.ResolveInfoFlags.of(0)
            );

            Set<String> seenPackages = new LinkedHashSet<>();
            List<AppEntry> loaded = new ArrayList<>();
            for (ResolveInfo info : resolveInfos) {
                String pkg = info.activityInfo.packageName;
                if (!seenPackages.add(pkg)) {
                    continue;
                }
                String label = info.loadLabel(pm).toString();
                Drawable icon = info.loadIcon(pm);
                loaded.add(new AppEntry(label, pkg, icon));
            }

            Collections.sort(loaded, (a, b) -> a.label.compareToIgnoreCase(b.label));

            runOnUiThread(() -> {
                allApps.clear();
                allApps.addAll(loaded);
                filterApps("");
            });
        });
    }

    private void filterApps(String query) {
        String lower = query.trim().toLowerCase(Locale.ROOT);
        filteredApps.clear();
        for (AppEntry entry : allApps) {
            if (lower.isEmpty()
                || entry.label.toLowerCase(Locale.ROOT).contains(lower)
                || entry.packageName.toLowerCase(Locale.ROOT).contains(lower)) {
                filteredApps.add(entry);
            }
        }
        adapter.notifyDataSetChanged();
    }

    private void openPerAppLanguageSettings(String packageName) {
        Intent intent = new Intent(Settings.ACTION_APP_LOCALE_SETTINGS);
        intent.setData(Uri.fromParts("package", packageName, null));
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.open_settings_error, Toast.LENGTH_SHORT).show();
        }
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private static final class AppEntry {
        final String label;
        final String packageName;
        final Drawable icon;

        AppEntry(String label, String packageName, Drawable icon) {
            this.label = label;
            this.packageName = packageName;
            this.icon = icon;
        }
    }

    private final class AppListAdapter extends ArrayAdapter<AppEntry> {

        AppListAdapter(List<AppEntry> items) {
            super(MainActivity.this, 0, items);
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout row;
            ImageView iconView;
            TextView titleView;
            TextView subtitleView;

            if (convertView == null) {
                row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                int pad = dpToPx(10);
                row.setPadding(pad, pad, pad, pad);

                iconView = new ImageView(MainActivity.this);
                int iconSize = dpToPx(40);
                LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(iconSize, iconSize);
                iconParams.setMarginEnd(dpToPx(12));
                iconView.setLayoutParams(iconParams);

                LinearLayout textCol = new LinearLayout(MainActivity.this);
                textCol.setOrientation(LinearLayout.VERTICAL);
                textCol.setLayoutParams(new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                ));

                titleView = new TextView(MainActivity.this);
                titleView.setTextSize(15f);

                subtitleView = new TextView(MainActivity.this);
                subtitleView.setTextSize(12f);

                textCol.addView(titleView);
                textCol.addView(subtitleView);
                row.addView(iconView);
                row.addView(textCol);

                row.setTag(new ViewHolder(iconView, titleView, subtitleView));
            } else {
                row = (LinearLayout) convertView;
                ViewHolder holder = (ViewHolder) row.getTag();
                iconView = holder.icon;
                titleView = holder.title;
                subtitleView = holder.subtitle;
            }

            AppEntry item = getItem(position);
            if (item != null) {
                iconView.setImageDrawable(item.icon);
                titleView.setText(item.label);
                subtitleView.setText(item.packageName);
            }
            return row;
        }
    }

    private static final class ViewHolder {
        final ImageView icon;
        final TextView title;
        final TextView subtitle;

        ViewHolder(ImageView icon, TextView title, TextView subtitle) {
            this.icon = icon;
            this.title = title;
            this.subtitle = subtitle;
        }
    }
}

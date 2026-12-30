package dev.cardnudge;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckedTextView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public final class MainActivity extends Activity {
    private static final class Item {
        final String key;
        final String label;
        final Drawable icon;

        Item(String key, String label, Drawable icon) {
            this.key = key;
            this.label = label;
            this.icon = icon;
        }
    }

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Settings settings;
    private CardOverlay preview;
    private Switch power;
    private TextView powerNote;
    private LinearLayout setup;
    private Button appsButton;
    private Button decksButton;
    private EditText min;
    private EditText max;
    private boolean refreshing;
    private final SharedPreferences.OnSharedPreferenceChangeListener changed = (p, k) -> {
        if ("running".equals(k)) refresh();
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        settings = new Settings(this);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(16), dp(20), dp(32));

        power = new Switch(this);
        power.setText("Show cards while I use my apps");
        power.setTextSize(18);
        power.setMinHeight(dp(56));
        power.setOnCheckedChangeListener((v, on) -> { if (!refreshing) toggle(on); });
        page.addView(power);
        powerNote = text(page, "", 14);

        heading(page, "Permissions");
        setup = new LinearLayout(this);
        setup.setOrientation(LinearLayout.VERTICAL);
        page.addView(setup);

        heading(page, "Where cards appear");
        appsButton = action(page, v -> pickApps());

        heading(page, "Decks to study");
        decksButton = action(page, v -> pickDecks());

        heading(page, "Time between pop-ups");
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        text(row, "From ", 16);
        min = number(row, settings.min(), "Minimum minutes");
        text(row, " to ", 16);
        max = number(row, settings.max(), "Maximum minutes");
        text(row, " minutes", 16);
        page.addView(row);
        text(page, "Each wait is random within this range. Use the same number twice for a fixed "
                + "interval. Only time spent in your chosen apps counts.", 14);
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            @Override public void onTextChanged(CharSequence s, int a, int c, int d) {}
            @Override public void afterTextChanged(Editable e) { saveInterval(); }
        };
        min.addTextChangedListener(watcher);
        max.addTextChangedListener(watcher);

        heading(page, "Each pop-up");
        Button count = action(page, null);
        count.setText(countLabel(settings.perPopup()));
        count.setOnClickListener(v -> {
            int next = settings.perPopup() % 5 + 1;
            settings.perPopup(next);
            count.setText(countLabel(next));
        });
        Switch later = new Switch(this);
        later.setText("Allow \"Later\" (asks again after 2 minutes)");
        later.setTextSize(16);
        later.setMinHeight(dp(52));
        later.setChecked(settings.allowLater());
        later.setOnCheckedChangeListener((v, on) -> settings.allowLater(on));
        page.addView(later);
        action(page, v -> showSample()).setText("Try a sample card");

        ScrollView scroll = new ScrollView(this);
        scroll.addView(page);
        setContentView(scroll);
    }

    @Override protected void onResume() {
        super.onResume();
        settings.prefs.registerOnSharedPreferenceChangeListener(changed);
        refresh();
    }

    @Override protected void onPause() {
        settings.prefs.unregisterOnSharedPreferenceChangeListener(changed);
        closePreview();
        super.onPause();
    }

    @Override protected void onDestroy() {
        worker.shutdown();
        super.onDestroy();
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        refresh();
        boolean denied = results.length > 0 && results[0] != PackageManager.PERMISSION_GRANTED;
        if (denied && !shouldShowRequestPermissionRationale(names[0])) {
            // Android no longer shows the prompt, so go to the app's own settings page.
            open(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, self()));
        }
    }

    // ---- State ----

    private void refresh() {
        refreshing = true;
        power.setChecked(settings.running());
        refreshing = false;
        String missing = missing();
        powerNote.setText(settings.running()
                ? (missing == null ? "On. Open one of your chosen apps." : "On, but " + missing)
                : (missing == null ? "Ready to turn on." : "Before turning on: " + missing));

        int apps = settings.apps().size();
        appsButton.setText(apps == 0 ? "Choose apps" : apps + (apps == 1 ? " app" : " apps") + " chosen");
        int decks = settings.decks().size();
        decksButton.setText(decks == 0 ? "Choose decks" : decks + (decks == 1 ? " deck" : " decks") + " chosen");

        setup.removeAllViews();
        permission("Read and grade AnkiDroid cards", AnkiApi.allowed(this), v -> askAnki());
        permission("See which app is open", ForegroundApp.allowed(this),
                v -> open(new Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        permission("Display over other apps", android.provider.Settings.canDrawOverlays(this),
                v -> open(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, self())));
        if (Build.VERSION.SDK_INT >= 33) {
            permission("Show a status notification (optional)",
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                            == PackageManager.PERMISSION_GRANTED,
                    v -> requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 2));
        }
        permission("Run without battery limits (recommended)",
                getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()),
                v -> open(new Intent(
                        android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
    }

    private String missing() {
        if (!AnkiApi.installed(this)) return "install AnkiDroid, then reinstall Card Nudge.";
        if (!AnkiApi.allowed(this)) return "allow access to AnkiDroid.";
        if (!ForegroundApp.allowed(this)) return "allow it to see which app is open.";
        if (!android.provider.Settings.canDrawOverlays(this)) return "allow display over other apps.";
        if (settings.apps().isEmpty()) return "choose at least one app.";
        if (settings.decks().isEmpty()) return "choose at least one deck.";
        return null;
    }

    private void toggle(boolean on) {
        String missing = missing();
        if (on && missing != null) {
            Toast.makeText(this, "First, " + missing, Toast.LENGTH_LONG).show();
            refresh();
            return;
        }
        settings.running(on);
        if (on) NudgeService.start(this);
        else stopService(new Intent(this, NudgeService.class));
        refresh();
    }

    private void saveInterval() {
        int a = parse(min);
        int b = parse(max);
        min.setError(a < 1 ? "At least 1" : null);
        max.setError(b < Math.max(a, 1) ? "Must be at least the first number" : null);
        if (a >= 1 && b >= a) settings.interval(a, b);
    }

    private static int parse(EditText e) {
        try {
            return Integer.parseInt(e.getText().toString().trim());
        } catch (NumberFormatException x) {
            return 0;
        }
    }

    // ---- Actions ----

    private void askAnki() {
        if (!AnkiApi.installed(this)) {
            Toast.makeText(this, "Install AnkiDroid first, then reinstall Card Nudge.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        requestPermissions(new String[]{AnkiApi.PERMISSION}, 1);
    }

    private void showSample() {
        if (!android.provider.Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "First, allow display over other apps.", Toast.LENGTH_LONG).show();
            return;
        }
        closePreview();
        AnkiCard card = new AnkiCard();
        card.question = "<div style='font-size:44px'>漫画</div>";
        card.answer = card.question + "<hr>まんが<br>manga, comic";
        card.nextTimes = new String[]{"<1m", "<6m", "<10m", "4d"};
        preview = new CardOverlay(this, true, new CardOverlay.Listener() {
            @Override public void onGrade(AnkiCard c, int ease, long ms) { closePreview(); }
            @Override public void onLater() { closePreview(); }
        });
        preview.show(card);
    }

    private void closePreview() {
        if (preview != null) preview.dismiss();
        preview = null;
    }

    private void pickApps() {
        worker.execute(() -> {
            PackageManager pm = getPackageManager();
            TreeMap<String, Item> sorted = new TreeMap<>();
            Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            Set<String> seen = new HashSet<>();
            for (ResolveInfo r : pm.queryIntentActivities(launcher, 0)) {
                String pkg = r.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || pkg.equals(AnkiApi.PACKAGE) || !seen.add(pkg)) continue;
                String label = r.activityInfo.applicationInfo.loadLabel(pm).toString();
                sorted.put(label.toLowerCase(Locale.getDefault()) + pkg,
                        new Item(pkg, label, r.loadIcon(pm)));
            }
            runOnUiThread(() -> pick("Choose apps", new ArrayList<>(sorted.values()),
                    settings.apps(), settings::apps));
        });
    }

    private void pickDecks() {
        if (!AnkiApi.allowed(this)) {
            askAnki();
            return;
        }
        worker.execute(() -> {
            List<Item> items = new ArrayList<>();
            boolean failed = false;
            try {
                for (AnkiApi.Deck d : new AnkiApi(this).decks()) {
                    items.add(new Item(String.valueOf(d.id), d.name + "  (" + d.due + " due)", null));
                }
            } catch (RuntimeException e) {
                failed = true;
            }
            boolean error = failed;
            runOnUiThread(() -> {
                if (error || items.isEmpty()) {
                    Toast.makeText(this, "Couldn't load decks. Open AnkiDroid once and try again.",
                            Toast.LENGTH_LONG).show();
                } else {
                    pick("Choose decks", items, settings.decks(), settings::decks);
                }
            });
        });
    }

    private void pick(String title, List<Item> all, Set<String> chosen, Consumer<Set<String>> save) {
        if (isFinishing() || isDestroyed()) return;
        Set<String> valid = new HashSet<>();
        for (Item i : all) valid.add(i.key);
        chosen.retainAll(valid); // Drops uninstalled apps and deleted decks.
        List<Item> shown = new ArrayList<>(all);
        BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int p) { return shown.get(p); }
            @Override public long getItemId(int p) { return p; }
            @Override public View getView(int p, View old, ViewGroup parent) {
                CheckedTextView v = (CheckedTextView) (old != null ? old : getLayoutInflater().inflate(
                        android.R.layout.simple_list_item_multiple_choice, parent, false));
                Item i = shown.get(p);
                v.setText(i.label);
                v.setChecked(chosen.contains(i.key));
                if (i.icon != null) {
                    i.icon.setBounds(0, 0, dp(32), dp(32));
                    v.setCompoundDrawablesRelative(i.icon, null, null, null);
                    v.setCompoundDrawablePadding(dp(12));
                }
                return v;
            }
        };
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, v, p, id) -> {
            String key = shown.get(p).key;
            if (!chosen.remove(key)) chosen.add(key);
            adapter.notifyDataSetChanged();
        });
        EditText search = new EditText(this);
        search.setHint("Search");
        search.setSingleLine();
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            @Override public void onTextChanged(CharSequence s, int a, int c, int d) {}
            @Override public void afterTextChanged(Editable e) {
                String q = e.toString().toLowerCase(Locale.getDefault()).trim();
                shown.clear();
                for (Item i : all) {
                    if (i.label.toLowerCase(Locale.getDefault()).contains(q)) shown.add(i);
                }
                adapter.notifyDataSetChanged();
            }
        });
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);
        box.addView(search);
        box.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        new AlertDialog.Builder(this).setTitle(title).setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (d, w) -> {
                    save.accept(chosen);
                    refresh();
                }).show();
    }

    // ---- View helpers ----

    private void open(Intent i) {
        try {
            startActivity(i);
        } catch (RuntimeException e) {
            startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));
        }
    }

    private Uri self() { return Uri.fromParts("package", getPackageName(), null); }

    private void permission(String label, boolean ok, View.OnClickListener fix) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(52));
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(16);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (ok) {
            text(row, "Allowed", 14);
        } else {
            Button b = new Button(this);
            b.setText("Allow");
            b.setAllCaps(false);
            b.setContentDescription("Allow: " + label);
            b.setOnClickListener(fix);
            row.addView(b);
        }
        setup.addView(row);
    }

    private static String countLabel(int n) {
        return n + (n == 1 ? " card" : " cards") + " per pop-up (tap to change)";
    }

    private void heading(LinearLayout parent, String s) {
        TextView t = text(parent, s, 16);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(24), 0, dp(4));
        t.setAccessibilityHeading(true);
    }

    private TextView text(LinearLayout parent, String s, int size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        parent.addView(t);
        return t;
    }

    private Button action(LinearLayout parent, View.OnClickListener l) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setOnClickListener(l);
        parent.addView(b, new LinearLayout.LayoutParams(-1, -2));
        return b;
    }

    private EditText number(LinearLayout parent, int value, String description) {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(3)});
        e.setText(String.valueOf(value));
        e.setContentDescription(description);
        e.setGravity(Gravity.CENTER);
        e.setMinimumWidth(dp(64));
        parent.addView(e);
        return e;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}

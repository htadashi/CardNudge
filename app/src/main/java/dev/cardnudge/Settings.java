package dev.cardnudge;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

final class Settings {
    final SharedPreferences prefs;

    Settings(Context c) { prefs = c.getSharedPreferences("settings", Context.MODE_PRIVATE); }

    boolean running() { return prefs.getBoolean("running", false); }
    void running(boolean v) { prefs.edit().putBoolean("running", v).apply(); }

    Set<String> apps() { return new HashSet<>(prefs.getStringSet("apps", new HashSet<>())); }
    void apps(Set<String> v) { prefs.edit().putStringSet("apps", new HashSet<>(v)).apply(); }

    Set<String> decks() { return new HashSet<>(prefs.getStringSet("decks", new HashSet<>())); }
    void decks(Set<String> v) { prefs.edit().putStringSet("decks", new HashSet<>(v)).apply(); }

    int min() { return prefs.getInt("min", 5); }
    int max() { return prefs.getInt("max", 15); }
    void interval(int min, int max) { prefs.edit().putInt("min", min).putInt("max", max).apply(); }

    int perPopup() { return prefs.getInt("perPopup", 1); }
    void perPopup(int v) { prefs.edit().putInt("perPopup", v).apply(); }

    boolean allowLater() { return prefs.getBoolean("allowLater", true); }
    void allowLater(boolean v) { prefs.edit().putBoolean("allowLater", v).apply(); }
}

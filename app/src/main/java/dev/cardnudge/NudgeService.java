package dev.cardnudge;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Watches which app is open and shows a card when the countdown ends. */
public final class NudgeService extends Service implements CardOverlay.Listener {
    static final String STOP = "dev.cardnudge.STOP";
    private static final String CHANNEL = "status";
    private static final int NOTIFICATION = 1;
    private static final long POLL_MS = 2_000;
    private static final long LATER_MS = 2 * 60_000L;
    private static final long INTERRUPTED_MS = 30_000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Countdown countdown = new Countdown(new Random());
    private final Runnable tick = this::tick;
    private Settings settings;
    private AnkiApi anki;
    private ForegroundApp foreground;
    private CardOverlay overlay;
    private boolean started;
    private boolean destroyed;
    private boolean busy; // Waiting for AnkiDroid.
    private int cardsLeft;
    private int session; // Changes whenever a pop-up closes, so late results are ignored.
    private long lastTick;
    private String status = "";

    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            main.removeCallbacks(tick);
            if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) {
                lastTick = SystemClock.elapsedRealtime();
                main.post(tick);
            } else {
                interrupt();
            }
        }
    };

    // SharedPreferences keeps only a weak reference, so this must be a field.
    private final SharedPreferences.OnSharedPreferenceChangeListener changed = (p, key) -> {
        if ("min".equals(key) || "max".equals(key)) restart();
    };

    static void start(Context c) {
        c.startForegroundService(new Intent(c, NudgeService.class));
    }

    @Override public void onCreate() {
        super.onCreate();
        settings = new Settings(this);
        anki = new AnkiApi(this);
        foreground = new ForegroundApp(this);
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "Running status", NotificationManager.IMPORTANCE_LOW));
    }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent != null && STOP.equals(intent.getAction())) {
            settings.running(false);
            stopSelf();
            return START_NOT_STICKY;
        }
        Notification n = notification("Waiting for one of your apps");
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION, n);
        }
        if (!started) {
            started = true;
            IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_SCREEN_OFF);
            registerReceiver(screen, f);
            settings.prefs.registerOnSharedPreferenceChangeListener(changed);
            restart();
            lastTick = SystemClock.elapsedRealtime();
            main.post(tick);
        }
        return START_STICKY;
    }

    private void tick() {
        long now = SystemClock.elapsedRealtime();
        long elapsed = Math.min(now - lastTick, 2 * POLL_MS);
        lastTick = now;
        if (!getSystemService(PowerManager.class).isInteractive()) return; // Resumes on screen on.
        main.postDelayed(tick, POLL_MS);

        if (!inChosenApp()) {
            interrupt();
            return;
        }
        if (busy || showing() || inCall()) return;
        if (countdown.advance(elapsed)) {
            cardsLeft = settings.perPopup();
            load();
        }
    }

    private boolean inChosenApp() {
        if (!ForegroundApp.allowed(this)) {
            status("Turn on usage access to continue");
            return false;
        }
        String app = foreground.poll();
        return app != null && settings.apps().contains(app)
                && !getSystemService(KeyguardManager.class).isKeyguardLocked();
    }

    private boolean inCall() {
        int mode = getSystemService(AudioManager.class).getMode();
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
                || mode == AudioManager.MODE_RINGTONE;
    }

    private boolean showing() { return overlay != null && overlay.isShowing(); }

    private void load() {
        busy = true;
        int expected = session;
        Set<String> decks = settings.decks();
        worker.execute(() -> {
            AnkiCard card = null;
            String problem = null;
            try {
                List<String> order = new ArrayList<>(decks);
                Collections.shuffle(order);
                for (String deck : order) {
                    card = anki.nextCard(Long.parseLong(deck));
                    if (card != null) break;
                }
            } catch (RuntimeException e) {
                Log.w("CardNudge", "AnkiDroid query failed", e);
                problem = "Couldn't read AnkiDroid. Open it once, then check access here.";
            }
            AnkiCard found = card;
            String error = problem;
            main.post(() -> loaded(expected, found, error));
        });
    }

    private void loaded(int expected, AnkiCard card, String error) {
        busy = false;
        if (destroyed || expected != session) return;
        if (card == null) {
            close();
            restart();
            status(error != null ? error : "No cards due right now");
            return;
        }
        if (!inChosenApp() || inCall()) {
            interrupt();
            countdown.set(INTERRUPTED_MS);
            return;
        }
        try {
            if (overlay == null) overlay = new CardOverlay(this, settings.allowLater(), this);
            overlay.show(card);
            status("Running");
        } catch (RuntimeException e) {
            Log.w("CardNudge", "Overlay failed", e);
            overlay = null;
            restart();
            status("Allow \"Display over other apps\" to see cards");
        }
    }

    @Override public void onGrade(AnkiCard card, int ease, long timeTakenMs) {
        boolean more = --cardsLeft > 0;
        if (!more) {
            close();
            restart();
        }
        busy = true;
        worker.execute(() -> {
            boolean ok = false;
            try {
                ok = anki.answer(card, ease, timeTakenMs);
            } catch (RuntimeException e) {
                Log.w("CardNudge", "Answer failed", e);
            }
            boolean saved = ok;
            main.post(() -> {
                busy = false;
                if (!saved) {
                    Toast.makeText(this, "AnkiDroid didn't save that answer. The card will come back.",
                            Toast.LENGTH_LONG).show();
                }
                if (more && !destroyed && showing()) load();
            });
        });
    }

    @Override public void onLater() {
        close();
        countdown.set(LATER_MS);
    }

    /** The user left the app: never leave a card covering something else. */
    private void interrupt() {
        if (!showing()) return;
        close();
        countdown.set(INTERRUPTED_MS);
    }

    private void close() {
        if (overlay != null) overlay.dismiss();
        overlay = null;
        session++;
    }

    private void restart() { countdown.restart(settings.min(), settings.max()); }

    private void status(String text) {
        if (text.equals(status)) return;
        status = text;
        getSystemService(NotificationManager.class).notify(NOTIFICATION, notification(text));
    }

    private Notification notification(String text) {
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, NudgeService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Card Nudge is on")
                .setContentText(text)
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Turn off", stop).build())
                .build();
    }

    @Override public void onDestroy() {
        destroyed = true;
        main.removeCallbacks(tick);
        close();
        if (started) {
            unregisterReceiver(screen);
            settings.prefs.unregisterOnSharedPreferenceChangeListener(changed);
        }
        worker.shutdown(); // Lets a pending answer finish saving.
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}

package dev.cardnudge;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.os.Process;

/** Remembers which app was opened last, using Android's usage access. */
final class ForegroundApp {
    private final UsageStatsManager usage;
    private String current;
    private long since;

    ForegroundApp(Context c) {
        usage = c.getSystemService(UsageStatsManager.class);
        since = System.currentTimeMillis() - 2 * 60 * 60_000L;
    }

    static boolean allowed(Context c) {
        return c.getSystemService(AppOpsManager.class).unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName())
                == AppOpsManager.MODE_ALLOWED;
    }

    String poll() {
        long now = System.currentTimeMillis();
        // Events can be reported slightly late, and the clock can be moved back.
        UsageEvents events = usage.queryEvents(Math.min(since, now - 10_000), now);
        long newest = 0;
        UsageEvents.Event e = new UsageEvents.Event();
        while (events != null && events.getNextEvent(e)) {
            if (e.getEventType() == UsageEvents.Event.ACTIVITY_RESUMED
                    && e.getTimeStamp() >= newest) {
                newest = e.getTimeStamp();
                current = e.getPackageName();
            }
        }
        since = now - 10_000;
        return current;
    }
}

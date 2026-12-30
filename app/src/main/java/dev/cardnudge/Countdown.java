package dev.cardnudge;

import java.util.Random;

/** Counts only the time spent in chosen apps, towards a random target. */
final class Countdown {
    private final Random random;
    private long remainingMs;

    Countdown(Random random) { this.random = random; }

    /** Picks a new target, uniformly between min and max minutes (inclusive). */
    void restart(int minMinutes, int maxMinutes) {
        long min = Math.max(1, minMinutes) * 60_000L;
        long max = Math.max(min, maxMinutes * 60_000L);
        remainingMs = min + (long) (random.nextDouble() * (max - min + 1));
    }

    void set(long ms) { remainingMs = ms; }

    long remaining() { return remainingMs; }

    /** Returns true once the target has been reached. */
    boolean advance(long elapsedMs) {
        remainingMs -= Math.max(0, elapsedMs);
        return remainingMs <= 0;
    }
}

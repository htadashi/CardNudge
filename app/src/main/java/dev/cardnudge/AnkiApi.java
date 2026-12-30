package dev.cardnudge;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

/** AnkiDroid's public content provider. Every method blocks: call off the main thread. */
final class AnkiApi {
    static final String PACKAGE = "com.ichi2.anki";
    static final String PERMISSION = "com.ichi2.anki.permission.READ_WRITE_DATABASE";
    private static final Uri BASE = Uri.parse("content://com.ichi2.anki.flashcards");
    private static final Uri SCHEDULE = Uri.withAppendedPath(BASE, "schedule");

    static final class Deck {
        final long id;
        final String name;
        final int due;

        Deck(long id, String name, int due) {
            this.id = id;
            this.name = name;
            this.due = due;
        }
    }

    private final ContentResolver resolver;

    AnkiApi(Context context) { resolver = context.getContentResolver(); }

    static boolean installed(Context c) {
        try {
            c.getPackageManager().getPackageInfo(PACKAGE, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    static boolean allowed(Context c) {
        return c.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED;
    }

    List<Deck> decks() {
        List<Deck> out = new ArrayList<>();
        try (Cursor c = resolver.query(Uri.withAppendedPath(BASE, "decks"),
                new String[]{"deck_id", "deck_name", "deck_count"}, null, null, null)) {
            while (c != null && c.moveToNext()) {
                int due = 0;
                try {
                    JSONArray counts = new JSONArray(c.getString(2)); // [learn, review, new]
                    for (int i = 0; i < counts.length(); i++) due += counts.getInt(i);
                } catch (JSONException | NullPointerException ignored) {
                    // Counts are only informative.
                }
                out.add(new Deck(c.getLong(0), c.getString(1), due));
            }
        }
        return out;
    }

    /** The next card AnkiDroid would show for this deck, or null if nothing is due. */
    AnkiCard nextCard(long deckId) {
        AnkiCard card = new AnkiCard();
        try (Cursor c = resolver.query(SCHEDULE,
                new String[]{"note_id", "ord", "button_count", "next_review_times"},
                "limit=?, deckID=?", new String[]{"1", String.valueOf(deckId)}, null)) {
            if (c == null || !c.moveToFirst()) return null;
            card.noteId = c.getLong(0);
            card.ord = c.getInt(1);
            card.buttons = Math.max(2, Math.min(4, c.getInt(2)));
            card.nextTimes = parseTimes(c.getString(3));
        }
        try (Cursor c = resolver.query(cardUri(card), new String[]{"question", "answer"},
                null, null, null)) {
            if (c == null || !c.moveToFirst()) return null;
            card.question = c.getString(0);
            card.answer = c.getString(1);
        }
        card.css = css(card.noteId);
        return card;
    }

    /**
     * Records the answer. AnkiDroid swallows scheduler errors and still reports success,
     * so the card's review count is compared before and after where it is available.
     */
    boolean answer(AnkiCard card, int ease, long timeTakenMs) {
        int before = reps(card);
        ContentValues v = new ContentValues();
        v.put("note_id", card.noteId);
        v.put("ord", card.ord);
        v.put("answer_ease", ease);
        v.put("time_taken", Math.min(timeTakenMs, 60_000L));
        if (resolver.update(SCHEDULE, v, null, null) < 1) return false;
        int after = reps(card);
        return before < 0 || after < 0 || after != before;
    }

    private int reps(AnkiCard card) {
        try (Cursor c = resolver.query(cardUri(card), new String[]{"reps"}, null, null, null)) {
            return c != null && c.moveToFirst() ? c.getInt(0) : -1;
        } catch (RuntimeException olderAnkiDroid) {
            return -1;
        }
    }

    private String css(long noteId) {
        try (Cursor n = resolver.query(Uri.withAppendedPath(BASE, "notes/" + noteId),
                new String[]{"mid"}, null, null, null)) {
            if (n == null || !n.moveToFirst()) return "";
            try (Cursor m = resolver.query(Uri.withAppendedPath(BASE, "models/" + n.getLong(0)),
                    new String[]{"css"}, null, null, null)) {
                return m != null && m.moveToFirst() && m.getString(0) != null ? m.getString(0) : "";
            }
        } catch (RuntimeException e) {
            return ""; // Styling is optional; the card is still readable.
        }
    }

    private static Uri cardUri(AnkiCard c) {
        return Uri.withAppendedPath(BASE, "notes/" + c.noteId + "/cards/" + c.ord);
    }

    private static String[] parseTimes(String json) {
        try {
            JSONArray a = new JSONArray(json);
            String[] out = new String[a.length()];
            // Anki wraps numbers in invisible direction marks.
            for (int i = 0; i < out.length; i++) {
                out[i] = a.getString(i).replaceAll("[\\u2066-\\u2069]", "");
            }
            return out;
        } catch (JSONException | NullPointerException e) {
            return new String[0];
        }
    }
}

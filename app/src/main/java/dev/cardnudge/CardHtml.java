package dev.cardnudge;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns the HTML AnkiDroid renders into a standalone page. */
final class CardHtml {
    private static final Pattern SOUND =
            Pattern.compile("\\[(?:sound:[^\\]]*|anki:(?:play|tts)[^\\]]*)\\]", Pattern.CASE_INSENSITIVE);
    private static final Pattern ANKI_TTS =
            Pattern.compile("\\[anki:tts[^\\]]*\\].*?\\[/anki:tts\\]", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern TYPE_ANSWER = Pattern.compile("\\[\\[type:[^\\]]*\\]\\]");
    private static final Pattern IMG = Pattern.compile("<img\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern DATA_SRC =
            Pattern.compile("\\bsrc\\s*=\\s*[\"']?data:", Pattern.CASE_INSENSITIVE);

    private CardHtml() {}

    /** AnkiDroid does not share its media folder, so media is marked instead of left broken. */
    static String clean(String html) {
        if (html == null) return "";
        String s = ANKI_TTS.matcher(html).replaceAll("");
        s = SOUND.matcher(s).replaceAll("<span class=\"cn-media\">[audio]</span>");
        s = TYPE_ANSWER.matcher(s).replaceAll("");
        Matcher m = IMG.matcher(s);
        StringBuilder out = new StringBuilder();
        int last = 0;
        while (m.find()) {
            out.append(s, last, m.start());
            out.append(DATA_SRC.matcher(m.group()).find()
                    ? m.group() : "<span class=\"cn-media\">[image]</span>");
            last = m.end();
        }
        return out.append(s.substring(last)).toString();
    }

    static String page(String css, String body, int ord, boolean night) {
        return "<!doctype html><html" + (night ? " class=\"night-mode\"" : "") + "><head>"
                + "<meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><style>"
                + ".card{font-size:20px;text-align:center;color:#1c1c1c;background:#fff}"
                + "body.nightMode.card{color:#ececec;background:#24282a}"
                + "body{margin:16px;overflow-wrap:break-word}"
                + ".cn-media{font-size:13px;opacity:.6}"
                + "</style><style>" + (css == null ? "" : css.replace("</style", "<\\/style"))
                + "</style></head><body class=\"card card" + (ord + 1)
                + (night ? " nightMode night_mode" : "") + "\">"
                + clean(body) + "</body></html>";
    }
}

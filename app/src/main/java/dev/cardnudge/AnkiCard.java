package dev.cardnudge;

final class AnkiCard {
    long noteId;
    int ord;
    int buttons = 4;
    String[] nextTimes = new String[0];
    String question = "";
    String answer = "";
    String css = "";
}

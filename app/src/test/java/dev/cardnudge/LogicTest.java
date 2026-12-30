package dev.cardnudge;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Random;

public class LogicTest {
    @Test public void waitsStayInRangeAndVary() {
        Countdown c = new Countdown(new Random(1));
        long low = Long.MAX_VALUE, high = 0;
        for (int i = 0; i < 20_000; i++) {
            c.restart(5, 15);
            low = Math.min(low, c.remaining());
            high = Math.max(high, c.remaining());
        }
        assertTrue(low >= 300_000 && low < 303_000);
        assertTrue(high <= 900_000 && high > 897_000);
    }

    @Test public void equalBoundsAreFixed() {
        Countdown c = new Countdown(new Random());
        c.restart(10, 10);
        assertEquals(600_000, c.remaining());
        assertFalse(c.advance(599_999));
        assertTrue(c.advance(1));
    }

    @Test public void mediaIsMarkedAndInlineImagesKept() {
        assertEquals("a<span class=\"cn-media\">[audio]</span>", CardHtml.clean("a[sound:x.mp3]"));
        assertEquals("<span class=\"cn-media\">[audio]</span>", CardHtml.clean("[anki:play:q:0]"));
        assertEquals("<span class=\"cn-media\">[image]</span>b", CardHtml.clean("<img src=\"a.png\">b"));
        String inline = "<img src='data:image/png;base64,AA=='>";
        assertEquals(inline, CardHtml.clean(inline));
        assertEquals("", CardHtml.clean("[anki:tts lang=ja_JP]猫[/anki:tts]"));
        assertEquals("", CardHtml.clean("[[type:Back]]"));
        assertEquals("", CardHtml.clean(null));
        assertEquals("cost $1 \\ ok", CardHtml.clean("cost $1 \\ ok"));
    }

    @Test public void pageHasCardClassesAndStyle() {
        String p = CardHtml.page(".card{color:red}", "漢字", 1, true);
        assertTrue(p.contains("class=\"card card2 nightMode night_mode\""));
        assertTrue(p.contains(".card{color:red}") && p.contains("漢字"));
    }
}

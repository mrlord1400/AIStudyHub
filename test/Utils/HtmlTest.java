package Utils;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class HtmlTest {

    @Test
    public void escapesTheFiveCharacters() {
        assertEquals("&amp;&lt;&gt;&quot;&#39;", Html.esc("&<>\"'"));
    }

    @Test
    public void hostileNameStaysText() {
        assertEquals("&quot;&gt;&lt;img src=x onerror=alert(1)&gt;", Html.esc("\"><img src=x onerror=alert(1)>"));
    }

    @Test
    public void plainTextIsUnchanged() {
        assertEquals("Tài liệu 1", Html.esc("Tài liệu 1"));
    }

    @Test
    public void nullIsEmpty() {
        assertEquals("", Html.esc(null));
    }

    @Test
    public void nonStringUsesToString() {
        assertEquals("7", Html.esc(7));
    }

    @Test
    public void escOrFallsBackOnlyWhenEmpty() {
        assertEquals("-", Html.escOr(null, "-"));
        assertEquals("-", Html.escOr("", "-"));
        assertEquals("&lt;b&gt;", Html.escOr("<b>", "-"));
    }
}

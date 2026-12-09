package Utils;

/**
 * Builds the parameter for a SQL {@code LIKE ? ESCAPE '\'} "contains" search (T6.5).
 *
 * User input goes through a bind parameter, so there is no injection, but {@code %}, {@code _} and
 * (on SQL Server) {@code [} inside the text still act as wildcards: searching for {@code %} would match
 * every row. {@link #contains(String)} escapes them with a backslash and caps the length, so the search
 * means what the user typed.
 *
 * Every query that binds the result must say {@code LIKE ? ESCAPE '\'} (in Java source the string is
 * {@code "... LIKE ? ESCAPE '\\'"}).
 */
public final class Like {

    /** Longest search text used; the rest is dropped. */
    public static final int MAX_LENGTH = 100;

    private Like() {
    }

    /** {@code %text%} with the wildcards in {@code text} escaped; null counts as empty. */
    public static String contains(String text) {
        return "%" + escape(cap(text)) + "%";
    }

    /** Trim, then keep at most {@link #MAX_LENGTH} characters (never splitting a surrogate pair). */
    static String cap(String text) {
        if (text == null) {
            return "";
        }
        String t = text.trim();
        if (t.length() <= MAX_LENGTH) {
            return t;
        }
        int end = MAX_LENGTH;
        if (Character.isHighSurrogate(t.charAt(end - 1))) {
            end--;
        }
        return t.substring(0, end);
    }

    /** Backslash first, then the three wildcard characters. */
    static String escape(String text) {
        StringBuilder sb = new StringBuilder(text.length() + 8);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' || c == '%' || c == '_' || c == '[') {
                sb.append('\\');
            }
            sb.append(c);
        }
        return sb.toString();
    }
}

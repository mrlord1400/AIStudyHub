package Utils;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

/**
 * One page of a list (T6.3): which page, how many rows per page, how many rows in total.
 *
 * Usage in a controller:
 * <pre>
 * long total = dao.countThings();
 * Page page = Page.of(request.getParameter("page"), total, Page.size("PAGE_SIZE", 20));
 * List&lt;Thing&gt; rows = dao.getThings(page.offset(), page.getSize());
 * </pre>
 * The requested page number is clamped (missing, text, zero, negative or past the end all give a valid page), so a
 * hand-edited URL never produces an empty page or an error. Every list query behind it must have a total order
 * (a tie-breaker on the id) so rows do not repeat or vanish between pages.
 *
 * Page sizes come from config: {@code PAGE_SIZE_MAX} (default 100) caps every size, and each list names its own key
 * (for example {@code PAGE_SIZE}, {@code EXPLORE_PAGE_SIZE}).
 */
public final class Page {

    public static final int HARD_MAX = 100;

    private final int page;
    private final int size;
    private final long total;
    private final int totalPages;

    private Page(int page, int size, long total, int totalPages) {
        this.page = page;
        this.size = size;
        this.total = total;
        this.totalPages = totalPages;
    }

    /** @param requested the raw {@code page} request parameter (may be null or garbage) */
    public static Page of(String requested, long total, int size) {
        int s = Math.max(1, size);
        long t = Math.max(0, total);
        int pages = (int) Math.max(1, Math.min(Integer.MAX_VALUE, (t + s - 1) / s));
        int p = 1;
        if (requested != null) {
            String r = requested.trim();
            try {
                p = Integer.parseInt(r);
            } catch (NumberFormatException e) {
                // digits that do not fit an int mean "far past the end": show the last page; anything else is page 1
                p = r.matches("[0-9]{10,}") ? Integer.MAX_VALUE : 1;
            }
        }
        p = Math.max(1, Math.min(p, pages));
        return new Page(p, s, t, pages);
    }

    /** Rows per page for the config key, default {@code def}, never above PAGE_SIZE_MAX (default 100, itself at most 100). */
    public static int size(String key, int def) {
        int max = AppConfig.getIntInRange("PAGE_SIZE_MAX", HARD_MAX, 1, HARD_MAX);
        return AppConfig.getIntInRange(key, Math.min(def, max), 1, max);
    }

    /** Rows to skip: {@code (page - 1) * size}. */
    public int offset() {
        return (int) Math.min(Integer.MAX_VALUE, (long) (page - 1) * size);
    }

    public int getPage() {
        return page;
    }

    public int getSize() {
        return size;
    }

    public long getTotal() {
        return total;
    }

    public int getTotalPages() {
        return totalPages;
    }

    public boolean isHasPrev() {
        return page > 1;
    }

    public boolean isHasNext() {
        return page < totalPages;
    }

    /** URL-encodes a request parameter value for a pager link base (UTF-8). */
    public static String enc(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}

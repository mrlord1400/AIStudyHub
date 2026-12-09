package Utils;

import javax.servlet.http.HttpServletRequest;

/**
 * Mã yêu cầu (request id) của luồng đang xử lý (Conv §7, T5.2). {@code Filter.RequestIdFilter} đặt giá trị này ở
 * đầu mỗi request và trả lại giá trị cũ khi xong; {@link RequestLogFormatter} đọc nó để mọi dòng log mang cùng một mã.
 */
public final class RequestContext {

    /** Tên request attribute chứa mã yêu cầu (JSP/trang lỗi đọc qua đây). */
    public static final String ATTRIBUTE = "requestId";

    /** Header nhận vào và trả ra. */
    public static final String HEADER = "X-Request-Id";

    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private RequestContext() {
    }

    /** Mã của request đang chạy trên luồng này, hoặc null (luồng nền, scheduler, khởi động). */
    public static String get() {
        return CURRENT.get();
    }

    public static void set(String id) {
        if (id == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(id);
        }
    }

    /** Mã của request (kể cả khi luồng đã được dọn, ví dụ trang lỗi), hoặc "-" nếu chưa có. */
    public static String of(HttpServletRequest request) {
        Object id = request == null ? null : request.getAttribute(ATTRIBUTE);
        return id == null ? "-" : id.toString();
    }
}

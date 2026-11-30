package Utils;

import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * Cách duy nhất để trả lời một lỗi bất ngờ (Conv §6): ghi log MỘT lần với đầy đủ stack trace, còn người dùng chỉ
 * thấy câu chung chung kèm mã yêu cầu. Không bao giờ đưa {@code e.getMessage()} (đường dẫn, SQL, tên bảng...) ra ngoài.
 * Trang HTML nhận trang lỗi chung (web.xml &rarr; error.jsp, HTTP 500); endpoint JSON nhận phong bì lỗi; endpoint
 * chat nhận text/plain. Lỗi đã biết (hết quota, không có quyền...) vẫn dùng mã {@code ?error=<code>} như trước.
 */
public final class Errors {

    public static final String SYSTEM_MESSAGE = "Đã xảy ra lỗi hệ thống. Vui lòng thử lại.";

    private Errors() {
    }

    /** Câu thông báo chung kèm mã yêu cầu để người dùng đọc cho quản trị viên. */
    public static String systemMessage(HttpServletRequest request) {
        String id = RequestContext.of(request);
        return "-".equals(id) ? SYSTEM_MESSAGE : SYSTEM_MESSAGE + " (Mã yêu cầu: " + id + ")";
    }

    /**
     * Ghi log lỗi rồi trả lời theo loại endpoint. Nếu phản hồi đã gửi đi một phần thì chỉ ghi log.
     *
     * @param what mô tả ngắn không chứa dữ liệu nhạy cảm, ví dụ {@code "friend request failed"}
     */
    public static void systemError(HttpServletRequest request, HttpServletResponse response, Logger log,
            String what, Throwable cause) throws IOException {
        log.log(Level.SEVERE, what, cause);
        if (response.isCommitted()) {
            return;
        }
        String path = request.getServletPath();
        if (AccessRules.isJsonEndpoint(path, request.getParameter("action"))) {
            ApiResponse.error(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "SERVER_ERROR", systemMessage(request));
        } else if (AccessRules.isPlainTextEndpoint(path)) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            response.setContentType("text/plain;charset=UTF-8");
            response.getWriter().write(systemMessage(request));
        } else {
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }
}

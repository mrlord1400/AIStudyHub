package Utils;

import com.google.gson.Gson;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.servlet.http.HttpServletResponse;

/**
 * Phong bì JSON duy nhất của các endpoint AJAX (Conv §6): lỗi là {@code {"ok":false,"code":"NOT_FOUND","message":"..."}}
 * kèm status HTTP thật (400/401/403/404/409/429/500); thành công là {@code {"ok":true, ...dữ liệu}}.
 * Dựng bằng Gson, không nối chuỗi.
 */
public final class ApiResponse {

    private static final Gson GSON = new Gson();

    private ApiResponse() {
    }

    public static void error(HttpServletResponse response, int status, String code, String message) throws IOException {
        error(response, status, code, message, null);
    }

    /** Như {@link #error(HttpServletResponse, int, String, String)} kèm trường phụ (ví dụ {@code retryAfterSeconds}). */
    public static void error(HttpServletResponse response, int status, String code, String message, Map<String, ?> extra) throws IOException {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("ok", false);
        body.put("code", code);
        body.put("message", message);
        if (extra != null) {
            body.putAll(extra);
        }
        write(response, status, body);
    }

    /** 200 với {@code ok:true} và các trường dữ liệu (có thể null). */
    public static void ok(HttpServletResponse response, Map<String, ?> data) throws IOException {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("ok", true);
        if (data != null) {
            body.putAll(data);
        }
        write(response, HttpServletResponse.SC_OK, body);
    }

    private static void write(HttpServletResponse response, int status, Map<String, Object> body) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(GSON.toJson(body));
    }
}

package Listener;

import Utils.AppConfig;
import javax.servlet.annotation.WebListener;
import javax.servlet.http.HttpSessionEvent;
import javax.servlet.http.HttpSessionListener;

/**
 * Thời gian chờ của phiên đọc từ cấu hình thay vì sửa web.xml (T6.4): {@code SESSION_TIMEOUT_MINUTES}, mặc định 30,
 * kẹp trong 1..1440. Giá trị sai (không phải số) cũng dùng mặc định. Phiên mới nhận giá trị hiện hành; web.xml vẫn giữ
 * 30 phút làm giá trị dự phòng cho container.
 */
@WebListener
public class SessionTimeoutListener implements HttpSessionListener {

    public static final int DEFAULT_MINUTES = 30;

    /** Số giây chờ cho phiên mới. */
    public static int timeoutSeconds() {
        return AppConfig.getIntInRange("SESSION_TIMEOUT_MINUTES", DEFAULT_MINUTES, 1, 1440) * 60;
    }

    @Override
    public void sessionCreated(HttpSessionEvent se) {
        se.getSession().setMaxInactiveInterval(timeoutSeconds());
    }

    @Override
    public void sessionDestroyed(HttpSessionEvent se) {
    }
}

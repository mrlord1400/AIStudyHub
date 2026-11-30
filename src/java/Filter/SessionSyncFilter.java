package Filter;

import Model.DAO.UserDAO;
import Model.DTO.User;
import Utils.Errors;

import javax.servlet.*;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.io.IOException;
import java.util.logging.Logger;

// Đăng ký trong web.xml (không dùng @WebFilter) để đảm bảo chạy trước AuthFilter.
public class SessionSyncFilter implements Filter {

    private static final Logger LOG = Logger.getLogger(SessionSyncFilter.class.getName());

    // Khoảng thời gian tối thiểu giữa 2 lần đồng bộ, tránh query DB mỗi request
    private static final long SYNC_INTERVAL_MS = 60_000; // 1 phút (test có thể để 5_000)

    private final UserDAO userDAO = new UserDAO();

    @Override
    public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain)
            throws IOException, ServletException {

        HttpServletRequest request = (HttpServletRequest) req;
        HttpServletResponse response = (HttpServletResponse) res;

        HttpSession session = request.getSession(false);

        if (session != null && session.getAttribute("userId") != null) {
            Long lastSync = (Long) session.getAttribute("lastSessionSync");
            long now = System.currentTimeMillis();

            if (lastSync == null || (now - lastSync) >= SYNC_INTERVAL_MS) {
                int userId = (int) session.getAttribute("userId");
                User freshUser;
                try {
                    freshUser = userDAO.getUserById(userId);
                } catch (RuntimeException e) {
                    // CSDL lỗi không có nghĩa là user đã bị xóa: không đăng xuất, chỉ báo lỗi (F-30)
                    Errors.systemError(request, response, LOG, "session sync failed userId=" + userId, e);
                    return;
                }

                if (freshUser != null) {
                    // Nếu tài khoản bị BAN giữa chừng -> logout ngay
                    if ("BANNED".equalsIgnoreCase(freshUser.getStatus())) {
                        session.invalidate();
                        response.sendRedirect(request.getContextPath() + "/login.jsp?error=banned");
                        return;
                    }

                    session.setAttribute("tierId", freshUser.getTierId());
                    session.setAttribute("balance", freshUser.getBalance());
                    session.setAttribute("role", freshUser.getRole());
                    session.setAttribute("lastSessionSync", now);
                } else {
                    // User bị xóa khỏi DB -> logout
                    session.invalidate();
                    response.sendRedirect(request.getContextPath() + "/login.jsp?error=invalid_session");
                    return;
                }
            }
        }

        chain.doFilter(request, response);
    }

    @Override
    public void init(FilterConfig filterConfig) { }

    @Override
    public void destroy() { }
}
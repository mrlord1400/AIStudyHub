package Filter;

import Utils.RequestContext;
import java.io.IOException;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * Filter đầu tiên trong web.xml (Conv §7, T5.2): gắn cho mỗi request một mã để nối log, trang lỗi và phản hồi.
 * Dùng lại mã gửi lên trong header {@code X-Request-Id} nếu hợp lệ ({@code [A-Za-z0-9-]{8,64}}, nên không thể
 * chèn xuống dòng hay ký tự lạ vào log), nếu không thì sinh UUID. Mã nằm trong request attribute, ThreadLocal
 * và header phản hồi. Cũng chạy cho ERROR dispatch: lúc đó ThreadLocal đã được dọn, còn attribute thì vẫn còn.
 */
public class RequestIdFilter implements Filter {

    private static final Logger LOG = Logger.getLogger(RequestIdFilter.class.getName());

    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9-]{8,64}");

    @Override
    public void init(FilterConfig filterConfig) {
    }

    @Override
    public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest request = (HttpServletRequest) req;
        HttpServletResponse response = (HttpServletResponse) res;

        Object existing = request.getAttribute(RequestContext.ATTRIBUTE);
        String id = existing != null ? existing.toString() : chooseId(request.getHeader(RequestContext.HEADER));
        request.setAttribute(RequestContext.ATTRIBUTE, id);
        if (!response.isCommitted()) {
            response.setHeader(RequestContext.HEADER, id);
        }

        String previous = RequestContext.get();
        RequestContext.set(id);
        try {
            chain.doFilter(req, res);
        } catch (RuntimeException | ServletException | Error e) {
            // Lỗi không ai bắt: ghi MỘT lần cùng mã yêu cầu rồi để container hiển thị error.jsp (T5.3). IOException (khách đóng kết nối) không ghi.
            LOG.log(Level.SEVERE, "unhandled error path=" + request.getServletPath(), e);
            throw e;
        } finally {
            // Lần ngoài cùng dọn sạch (previous == null); lần lồng nhau trả lại giá trị cũ
            RequestContext.set(previous);
        }
    }

    static String chooseId(String inbound) {
        if (inbound != null && VALID.matcher(inbound).matches()) {
            return inbound;
        }
        return UUID.randomUUID().toString();
    }

    @Override
    public void destroy() {
    }
}

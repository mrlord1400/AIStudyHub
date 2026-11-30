package Controller;

import Model.DAO.ReportDAO;
import Model.DAO.DocumentDAO;
import Model.DTO.Report;
import Model.Service.DocumentAccess;
import Model.Service.ReportService;
import Utils.Access;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;

@WebServlet(name = "ReportController", urlPatterns = {"/ReportController"})
public class ReportController extends HttpServlet {

    private static final Logger LOG = Logger.getLogger(ReportController.class.getName());

    private final DocumentAccess documentAccess = new DocumentAccess();
    private final ReportService reportService = new ReportService();

    protected void processRequest(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {

        request.setCharacterEncoding("UTF-8");

        // 1. Kiểm tra trạng thái đăng nhập của tài khoản (Security Guard)
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("userId") == null) {
            response.sendRedirect(request.getContextPath() + "/login.jsp");
            return;
        }

        int userId = (int) session.getAttribute("userId");
        String action = request.getParameter("action");

        // Cơ chế Failsafe: Mặc định chuyển hướng nếu không chỉ định rõ action
        if (action == null || action.trim().isEmpty()) {
            response.sendRedirect(request.getContextPath() + "/FileExplore.jsp");
            return;
        }

        ReportDAO reportDao = new ReportDAO();
        DocumentDAO docDao = new DocumentDAO();

        try {
            if ("report".equals(action)) {
                // Đọc documentId từ request tham số gửi lên
                int documentId = Integer.parseInt(request.getParameter("documentId"));

                // Chỉ báo cáo được tài liệu mình có quyền xem (không dò được tài liệu riêng tư của người khác)
                if (!documentAccess.canView(docDao.findById(documentId), userId, Access.isAdmin(request))) {
                    response.sendRedirect(request.getContextPath() + "/FileExplore.jsp?error=not_found");
                    return;
                }

                // Kiểm tra tính hợp lệ (Chưa có báo cáo nào ở trạng thái PENDING)
                boolean isValid = reportDao.checkValid(userId, documentId);

                if (isValid) {
                    // Chuyển hướng nội bộ sang trang tạo mới kèm thông tin
                    request.setAttribute("userId", userId);
                    request.setAttribute("documentId", documentId);
                    request.getRequestDispatcher("/report_create.jsp").forward(request, response);
                } else {
                    // Lấy báo cáo PENDING hiện tại đang có sẵn
                    Report existingReport = reportDao.getReportByUserAndDoc(userId, documentId);

                    // Thiết lập thuộc tính lên Request Scope và forward qua màn hình chỉnh sửa
                    request.setAttribute("report", existingReport);
                    request.getRequestDispatcher("/report_edit.jsp").forward(request, response);
                }

            } else if ("createReport".equals(action)) {
                // 1. Thu thập dữ liệu từ biểu mẫu gửi lên
                int documentId = Integer.parseInt(request.getParameter("documentId"));
                String reasonCode = request.getParameter("reasonCode");
                String details = request.getParameter("details");

                if (!documentAccess.canView(docDao.findById(documentId), userId, Access.isAdmin(request))) {
                    response.sendRedirect(request.getContextPath() + "/FileExplore.jsp?error=not_found");
                    return;
                }

                // Mỗi người chỉ có 1 báo cáo PENDING cho mỗi tài liệu; nếu không có thể gọi lặp để đẩy điểm và cắm cờ tài liệu của người khác
                if (!reportDao.checkValid(userId, documentId)) {
                    response.sendRedirect(request.getContextPath() + "/FileExplore.jsp?error=create_report_failed");
                    return;
                }

                // Tạo đối tượng Report mới (mặc định ban đầu là PENDING)
                Report newReport = new Report();
                newReport.setDocumentId(documentId);
                newReport.setReporterId(userId);
                newReport.setReasonCode(reasonCode);
                newReport.setDetails(details);
                newReport.setStatus("PENDING");

                // Lưu báo cáo và cộng điểm/cờ cho tài liệu trong MỘT transaction (T4.7)
                ReportService.Result created = reportService.createReport(newReport);

                if (created == ReportService.Result.OK) {
                    // Đóng gói Report hiện tại vào Request Scope và forward về màn hình quản lý file
                    request.setAttribute("report", newReport);
                    request.getRequestDispatcher("/FileExplore.jsp").forward(request, response);
                } else {
                    response.sendRedirect(request.getContextPath() + "/FileExplore.jsp?error=create_report_failed");
                }
            } else if ("updateReport".equals(action)) {
                // CẬP NHẬT BÁO CÁO ĐANG PENDING của chính người dùng (T4.7: đổi lý do và chỉnh điểm trong một transaction)
                int reportId = Integer.parseInt(request.getParameter("reportId"));
                int documentId = Integer.parseInt(request.getParameter("documentId"));
                String newReasonCode = request.getParameter("reasonCode");
                String newDetails = request.getParameter("details");

                ReportService.Result updated = reportService.changeReason(reportId, userId, documentId, newReasonCode, newDetails);

                if (updated == ReportService.Result.OK) {
                    Report updatedReport = reportDao.getReportByUserAndDoc(userId, documentId);
                    request.setAttribute("report", updatedReport);
                    request.getRequestDispatcher("/FileExplore.jsp?success=report_updated").forward(request, response);
                    return;
                }
                response.sendRedirect(request.getContextPath() + "/FileExplore.jsp?error=update_report_failed");
            }

        } catch (Exception e) {
            LOG.log(Level.SEVERE, "report request failed", e);
            response.sendRedirect(request.getContextPath() + "/FileExplore.jsp?error=system_error");
        }
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        processRequest(request, response);
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        processRequest(request, response);
    }
}
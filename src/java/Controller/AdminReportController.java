package Controller;

import Model.DAO.ReportDAO;
import Model.DAO.DocumentDAO;
import Model.DTO.Report;
import Model.DTO.Document;
import Model.Service.ReportService;
import Model.Service.AuditLog;
import Utils.Access;
import Utils.AuditActions;
import Utils.Validation;
import Utils.Errors;
import Utils.Page;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@WebServlet(name = "AdminReportController", urlPatterns = {"/AdminReportController"})
public class AdminReportController extends HttpServlet {

    private static final java.util.logging.Logger LOG = java.util.logging.Logger.getLogger(AdminReportController.class.getName());

    private final ReportService reportService = new ReportService();

    protected void processRequest(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        request.setCharacterEncoding("UTF-8");

        // 1. Kiểm tra bảo mật Admin (AuthFilter đã chặn trước; đây là lớp phòng thủ thứ hai)
        Integer adminIdOrNull = Access.currentUserId(request);
        if (adminIdOrNull == null) {
            response.sendRedirect(request.getContextPath() + "/login.jsp");
            return;
        }
        if (!Access.isAdmin(request)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        int adminId = adminIdOrNull; // ID của admin đang đăng nhập
        String action = request.getParameter("action");

        ReportDAO reportDao = new ReportDAO();
        DocumentDAO docDao = new DocumentDAO();

        try {
            if ("adminReportList".equals(action)) {
                int documentId = Integer.parseInt(request.getParameter("documentId"));
                Document document = docDao.findById(documentId);
                Page pg = Page.of(request.getParameter("page"), reportDao.countReports(documentId), Page.size("PAGE_SIZE", 20));
                List<Report> documentReports = reportDao.getReportListPage(documentId, pg.offset(), pg.getSize());

                request.setAttribute("document", document);
                request.setAttribute("documentReports", documentReports);
                request.setAttribute("pager", pg);
                request.setAttribute("pagerBase", request.getContextPath() + "/MainController?action=adminReportList&documentId=" + documentId);
                request.getRequestDispatcher("/admin_document_reports.jsp").forward(request, response);

            } else if ("adminUpdateReportStatus".equals(action)) {
                int reportId = Integer.parseInt(request.getParameter("reportId"));
                int documentId = Integer.parseInt(request.getParameter("documentId"));
                String newStatus = request.getParameter("status");

                // Whitelist trạng thái báo cáo (khớp CHECK của document_reports.status)
                if (!Validation.isOneOf(newStatus, "PENDING", "REVIEWED", "DISMISSED", "ACTION_TAKEN")) {
                    response.sendRedirect(request.getContextPath() + "/MainController?action=adminReportList&documentId=" + documentId + "&error=invalid_input");
                    return;
                }

                List<Report> allReps = reportDao.getReportList(documentId);
                for (Report r : allReps) {
                    if (r.getReportId() == reportId) {
                        r.setStatus(newStatus);
                        r.setAdminId(adminId); 
                        r.setResolvedAt(java.time.LocalDateTime.now()); 
                        reportDao.updateReport(r); 
                        break;
                    }
                }
                response.sendRedirect(request.getContextPath() + "/MainController?action=adminReportList&documentId=" + documentId);

            } else if ("adminDeleteReport".equals(action)) {
                // Xóa bỏ lượt report rác từ user tố cáo xàm và HỒI ĐIỂM
                int reportId = Integer.parseInt(request.getParameter("reportId"));
                int documentId = Integer.parseInt(request.getParameter("documentId"));

                // Xóa report và hoàn điểm cho tài liệu trong MỘT transaction (T4.7); điểm trừ trong SQL, không đọc-sửa-ghi
                reportService.adminDeleteReport(reportId, documentId);

                response.sendRedirect(request.getContextPath() + "/MainController?action=adminReportList&documentId=" + documentId);

            } else if ("adminDeleteDocument".equals(action)) {
                int documentId = Integer.parseInt(request.getParameter("documentId"));
                Document toDelete = docDao.findById(documentId);
                boolean isDeleted = docDao.deleteDocumentAndDependencies(documentId);

                Map<String, Object> auditMeta = new LinkedHashMap<String, Object>();
                if (toDelete != null) {
                    auditMeta.put("ownerUserId", toDelete.getUserId());
                    auditMeta.put("wasFlagged", toDelete.isFlagged());
                }
                AuditLog.record(Access.currentUserId(request), AuditActions.ADMIN_DOCUMENT_DELETE, AuditActions.T_DOCUMENT, documentId, isDeleted, auditMeta);

                if (isDeleted) {
                    // Chỉ xóa file vật lý sau khi DB đã xóa thành công (như DocumentController.deleteDoc)
                    if (toDelete != null) {
                        Utils.FileStorage.delete(toDelete.getCloudStorageUrl());
                    }
                    response.sendRedirect(request.getContextPath() + "/MainController?action=listDashboard");
                } else {
                    response.sendRedirect(request.getContextPath() + "/MainController?action=adminReportList&documentId=" + documentId + "&error=delete_failed");
                }
            }
        } catch (Exception e) {
            Errors.systemError(request, response, LOG, "request failed", e);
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
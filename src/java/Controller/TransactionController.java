package Controller;

import Model.DTO.Tier;
import Model.DTO.Transaction;
import Model.DAO.TransactionDAO;
import Model.Service.PremiumService;
import Model.Service.WalletService;
import Model.Service.AuditLog;
import Utils.Access;
import Utils.AuditActions;
import Utils.Errors;
import Utils.Page;
import Utils.AppConfig;
import Utils.Validation;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

@WebServlet(name = "TransactionController", urlPatterns = {"/TransactionController"})
public class TransactionController extends HttpServlet {

    private static final Logger LOG = Logger.getLogger(TransactionController.class.getName());

    /** Trần nạp mặc định (coin) khi MAX_DEPOSIT không được cấu hình; khớp app.properties.example. */
    private static final int DEFAULT_MAX_DEPOSIT = 10_000_000;

    private final WalletService walletService = new WalletService();
    private final PremiumService premiumService = new PremiumService();

    protected void processRequest(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {

        request.setCharacterEncoding("UTF-8");

        String action = request.getParameter("action");

        try {
            switch (action) {

                case "createTransaction":
                    handleCreateTransaction(request, response);
                    break;

                case "listTransactions":
                    handleListTransactions(request, response);
                    break;

                case "adminListTransactions":
                    handleAdminListTransactions(request, response);
                    break;

                case "adminUpdateTransaction":
                    handleUpdateTransactionStatus(request, response);
                    break;
                case "buyPremium":
                    handleBuyPremium(request, response);
                    break;
                default:
                    response.sendRedirect(request.getContextPath() + "/login.jsp");
                    break;
            }
        } catch (Exception e) {
            Errors.systemError(request, response, LOG, "request failed action=" + action, e);
        }
    }

    /**
     * User tạo giao dịch NẠP TIỀN mới (T4.4). Chỉ chấp nhận type=DEPOSIT; amount là số nguyên coin trong
     * [1, MAX_DEPOSIT] (D-04). Status mặc định = PENDING, chờ admin duyệt.
     */
    private void handleCreateTransaction(HttpServletRequest request,
            HttpServletResponse response)
            throws IOException {

        Integer userId = Access.currentUserId(request);
        if (userId == null) {
            response.sendRedirect(request.getContextPath() + "/login.jsp");
            return;
        }

        String amountStr = request.getParameter("amount");
        String type = request.getParameter("type");

        if (amountStr == null || amountStr.trim().isEmpty() || !"DEPOSIT".equals(type)) {
            response.sendRedirect(request.getContextPath()
                    + "/CreditWallet.jsp?error=invalid_input");
            return;
        }

        // "1.5", "1e12", "-5", "abc" và số quá lớn đều bị từ chối: không dùng double cho tiền
        Long coins = Validation.parseLongInRange(amountStr, 1, AppConfig.getInt("MAX_DEPOSIT", DEFAULT_MAX_DEPOSIT));
        if (coins == null) {
            response.sendRedirect(request.getContextPath()
                    + "/CreditWallet.jsp?error=invalid_amount");
            return;
        }

        Transaction t = new Transaction();
        t.setUserId(userId);
        t.setAmount(coins);
        t.setType("DEPOSIT");

        TransactionDAO dao = new TransactionDAO();
        boolean success = dao.createTransaction(t);

        if (success) {
            response.sendRedirect(request.getContextPath()
                    + "/MainController?action=listTransactions&transactionSuccess=1");
        } else {
            response.sendRedirect(request.getContextPath()
                    + "/CreditWallet.jsp?error=create_failed");
        }
    }

    /**
     * User xem danh sách giao dịch của mình.
     */
    private void handleListTransactions(HttpServletRequest request,
            HttpServletResponse response)
            throws ServletException, IOException {

        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("userId") == null) {
            response.sendRedirect(request.getContextPath() + "/login.jsp");
            return;
        }

        int userId = (int) session.getAttribute("userId");

        TransactionDAO dao = new TransactionDAO();
        List<Transaction> transactions = dao.getTransactionsByUserId(userId);

        request.setAttribute("transactions", transactions);
        request.getRequestDispatcher("/CreditWallet.jsp").forward(request, response);
    }

    /**
     * Admin xem tất cả giao dịch.
     */
    private void handleAdminListTransactions(HttpServletRequest request,
            HttpServletResponse response)
            throws ServletException, IOException {

        if (!Access.isAdmin(request)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        TransactionDAO dao = new TransactionDAO();
        // Số liệu của các thẻ thống kê tính trên TOÀN BỘ giao dịch, danh sách chỉ lấy một trang (T6.3)
        double[] stats = dao.getAdminStats();
        Page pg = Page.of(request.getParameter("page"), (long) stats[0], Page.size("PAGE_SIZE", 20));

        request.setAttribute("transaction_list", dao.getTransactionsPage(pg.offset(), pg.getSize()));
        request.setAttribute("transStats", stats);
        request.setAttribute("pager", pg);
        request.setAttribute("pagerBase", request.getContextPath() + "/MainController?action=adminListTransactions");
        request.getRequestDispatcher("/admin_manageTrans.jsp").forward(request, response);
    }

    /**
     * Admin cập nhật trạng thái giao dịch (T4.2). Chuyển trạng thái có điều kiện và cộng tiền (nếu SUCCESS + DEPOSIT)
     * nằm trong một transaction ở WalletService, nên bấm duyệt hai lần / từ hai tab chỉ cộng một lần.
     */
    private void handleUpdateTransactionStatus(HttpServletRequest request,
            HttpServletResponse response)
            throws IOException {

        if (!Access.isAdmin(request)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        Integer transactionIdParsed = Validation.parseIntInRange(request.getParameter("transactionId"), 1, Integer.MAX_VALUE);
        String newStatus = request.getParameter("newStatus");

        // Admin được đánh dấu đang xử lý, duyệt hoặc hủy; không thể đưa về PENDING và mọi giá trị lạ đều bị từ chối
        if (transactionIdParsed == null || !Validation.isOneOf(newStatus, "PROCESSING", "SUCCESS", "CANCELLED")) {
            response.sendRedirect(request.getContextPath()
                    + "/MainController?action=adminListTransactions&error=invalid_input");
            return;
        }

        WalletService.Outcome outcome = walletService.updateStatus(transactionIdParsed, newStatus);

        Map<String, Object> meta = new LinkedHashMap<String, Object>();
        meta.put("newStatus", newStatus);
        if (outcome != WalletService.Outcome.OK) {
            meta.put("result", outcome.name());
        }
        AuditLog.record(Access.currentUserId(request),
                "SUCCESS".equals(newStatus) ? AuditActions.TRANSACTION_APPROVE
                        : "CANCELLED".equals(newStatus) ? AuditActions.TRANSACTION_CANCEL : AuditActions.TRANSACTION_PROCESSING,
                AuditActions.T_TRANSACTION, transactionIdParsed, outcome == WalletService.Outcome.OK, meta);

        String target = "/MainController?action=adminListTransactions";
        switch (outcome) {
            case OK:
                target += "&updateSuccess=1";
                break;
            case NOT_FOUND:
                target += "&error=not_found";
                break;
            default:
                target += "&error=already_completed";
                break;
        }
        response.sendRedirect(request.getContextPath() + target);
    }

    private void handleBuyPremium(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {

        Integer userId = Access.currentUserId(request);
        if (userId == null) {
            response.sendRedirect(request.getContextPath() + "/login.jsp");
            return;
        }

        // Giá Premium thiếu/không hợp lệ -> DataAccessException -> trang lỗi hệ thống (không có giá dự phòng, F-23)
        PremiumService.Result result = premiumService.purchase(userId);

        String base = request.getContextPath() + "/MainController?action=listTransactions";
        switch (result) {
            case OK:
                request.getSession(false).setAttribute("tierId", Tier.PREMIUM);
                response.sendRedirect(base + "&premiumSuccess=1");
                break;
            case INSUFFICIENT_BALANCE:
                response.sendRedirect(base + "&error=insufficient_balance");
                break;
            case ALREADY_PREMIUM:
                response.sendRedirect(base + "&error=already_premium");
                break;
            default:
                response.sendRedirect(request.getContextPath() + "/login.jsp");
                break;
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

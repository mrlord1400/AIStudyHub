package Model.Service;

import Model.DAO.DataAccessException;
import Model.DAO.TransactionDAO;
import Model.DAO.UserDAO;
import Model.DTO.Transaction;

/**
 * Duyệt/hủy giao dịch ví (T4.2, F-21). Chuyển trạng thái CÓ ĐIỀU KIỆN và cộng tiền trong CÙNG một transaction:
 * hai admin bấm duyệt cùng lúc thì chỉ một người chuyển được dòng, và chỉ người đó cộng tiền.
 */
public class WalletService {

    public enum Outcome {
        OK, NOT_FOUND, ALREADY_COMPLETED
    }

    private final TransactionDAO transactionDAO = new TransactionDAO();
    private final UserDAO userDAO = new UserDAO();

    /** @param newStatus một trong PROCESSING / SUCCESS / CANCELLED (đã được controller kiểm tra) */
    public Outcome updateStatus(int transactionId, String newStatus) {
        return Tx.run(conn -> {
            if (!transactionDAO.transitionStatus(conn, transactionId, newStatus)) {
                // 0 dòng: không tồn tại, hoặc người khác đã duyệt/hủy xong
                return transactionDAO.getById(conn, transactionId) == null ? Outcome.NOT_FOUND : Outcome.ALREADY_COMPLETED;
            }
            if ("SUCCESS".equals(newStatus)) {
                Transaction t = transactionDAO.getById(conn, transactionId);
                // Chỉ nạp tiền mới cộng vào ví. Giao dịch cũ có thể mang số lẻ (trước T4.4): cắt phần lẻ như trước đây.
                if (t != null && "DEPOSIT".equals(t.getType())) {
                    long coins = (long) Math.abs(t.getAmount());
                    if (coins > Integer.MAX_VALUE || !userDAO.adjustBalance(conn, t.getUserId(), (int) coins)) {
                        throw new DataAccessException("deposit credit failed transactionId=" + transactionId);
                    }
                }
            }
            return Outcome.OK;
        }, o -> o == Outcome.OK);
    }
}

package Model.Service;

import Model.DAO.DataAccessException;
import Utils.DBUtils;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.function.Predicate;

/**
 * Chạy một đơn vị công việc trong MỘT transaction CSDL (Conv §8): setAutoCommit(false), commit khi kết quả
 * cho phép, rollback khi có ngoại lệ hoặc kết quả là "không áp dụng", và luôn đóng kết nối ở finally.
 */
final class Tx {

    interface Work<T> {

        T run(Connection conn) throws SQLException;
    }

    private Tx() {
    }

    /**
     * @param commitWhen true -> commit kết quả này; false (vd. INSUFFICIENT_BALANCE) -> rollback mọi thay đổi đã làm
     * @throws DataAccessException khi CSDL lỗi (đã rollback)
     */
    static <T> T run(Work<T> work, Predicate<T> commitWhen) {
        Connection conn = null;
        try {
            conn = DBUtils.getConnection();
            conn.setAutoCommit(false);
            try {
                T result = work.run(conn);
                if (commitWhen.test(result)) {
                    conn.commit();
                } else {
                    conn.rollback();
                }
                return result;
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new DataAccessException("transaction failed", e);
        } finally {
            if (conn != null) {
                try {
                    conn.setAutoCommit(true);
                } catch (SQLException ignored) {
                    // kết nối sắp đóng
                }
            }
            DBUtils.closeConnection(conn);
        }
    }
}

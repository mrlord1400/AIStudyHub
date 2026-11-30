package Utils;

import java.sql.SQLException;

/**
 * Nhận dạng lỗi vi phạm ràng buộc duy nhất ở MỘT chỗ (Conv §8): SQL Server báo 2601 (unique index)
 * hoặc 2627 (unique/primary key constraint); SQLState chuẩn 23505 dùng cho các CSDL khác (H2 trong bộ kiểm tra offline).
 */
public final class DbErrors {

    private DbErrors() {
    }

    public static boolean isDuplicateKey(SQLException e) {
        for (SQLException x = e; x != null; x = x.getNextException()) {
            if (x.getErrorCode() == 2601 || x.getErrorCode() == 2627 || "23505".equals(x.getSQLState())) {
                return true;
            }
        }
        return false;
    }
}

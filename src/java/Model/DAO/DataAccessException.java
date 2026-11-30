package Model.DAO;

import java.sql.SQLException;

/**
 * Lỗi truy cập dữ liệu (Conv §6): bọc SQLException để người gọi phân biệt được
 * "không tìm thấy / bị từ chối" với "CSDL gặp sự cố". Unchecked để service có thể rollback bằng try/finally.
 */
public class DataAccessException extends RuntimeException {

    public DataAccessException(String message, SQLException cause) {
        super(message, cause);
    }

    public DataAccessException(String message) {
        super(message);
    }
}

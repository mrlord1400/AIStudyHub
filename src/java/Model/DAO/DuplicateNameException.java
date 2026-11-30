package Model.DAO;

import java.sql.SQLException;

/**
 * Một ràng buộc duy nhất của CSDL (UQ_folders_user_parent_name, UQ_documents_user_folder_title, UQ_friendships_pair)
 * bị vi phạm (T4.6, F-25). Kiểm tra trước ở Java chỉ để báo lỗi thân thiện; ràng buộc mới là thứ chặn race.
 */
public class DuplicateNameException extends DataAccessException {

    public DuplicateNameException(String message, SQLException cause) {
        super(message, cause);
    }
}

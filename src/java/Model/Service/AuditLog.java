package Model.Service;

import Model.DAO.AuditLogDAO;
import Utils.RequestContext;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Nhật ký kiểm toán cho hành động của admin và hành động liên quan đến tiền (T5.6, F-40).
 *
 * Ghi MỘT dòng SAU hành động, với kết quả thật (SUCCESS / FAILED). Mã yêu cầu lấy từ {@link RequestContext}, nên dòng
 * kiểm toán nối được với log và trang lỗi. Ghi lỗi thì chỉ log ở mức SEVERE và KHÔNG ném: nhật ký hỏng không được làm hỏng
 * hành động chính (cũng không được làm lộ lỗi cho người dùng).
 *
 * Metadata là JSON nhỏ: id, tên trường, giá trị cũ/mới không mang dữ liệu cá nhân. Không đưa mật khẩu, token, email hay nội dung vào đây.
 */
public final class AuditLog {

    private static final Logger LOG = Logger.getLogger(AuditLog.class.getName());
    // Không thoát HTML: "ADMIN->STUDENT" phải đọc được nguyên văn trong bảng
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final int MAX_METADATA = 4000;
    private static final AuditLogDAO DAO = new AuditLogDAO();

    private AuditLog() {
    }

    /**
     * @param actorUserId người thực hiện; null = hệ thống (bộ lập lịch)
     * @param targetId id của đối tượng (có thể là mã chữ như reason_code), null nếu không có
     * @param metadata có thể null
     */
    public static void record(Integer actorUserId, String action, String targetType, Object targetId, boolean success,
            Map<String, ?> metadata) {
        try {
            String json = metadata == null || metadata.isEmpty() ? null : GSON.toJson(metadata);
            if (json != null && json.length() > MAX_METADATA) {
                json = "{\"truncated\":true}";
            }
            DAO.insert(actorUserId, action, targetType, targetId == null ? null : String.valueOf(targetId), success,
                    RequestContext.get(), json);
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "audit write failed action=" + action + " targetType=" + targetType + " targetId=" + targetId, e);
        }
    }
}

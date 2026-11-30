package Utils;

/**
 * Tên hành động và loại đối tượng của nhật ký kiểm toán (T5.6), gom ở MỘT chỗ để truy vấn không phải đoán chuỗi.
 * Một yêu cầu của admin ghi đúng MỘT dòng; khi một lần sửa user đổi nhiều thứ, tên hành động là thay đổi quan trọng
 * nhất (trạng thái &gt; vai trò &gt; số dư &gt; gói) và mọi thay đổi nằm trong metadata.
 */
public final class AuditActions {

    private AuditActions() {
    }

    // target_type
    public static final String T_USER = "USER";
    public static final String T_TRANSACTION = "TRANSACTION";
    public static final String T_SUBSCRIPTION = "SUBSCRIPTION";
    public static final String T_REPORT_REASON = "REPORT_REASON";
    public static final String T_DOCUMENT = "DOCUMENT";

    // người dùng (admin)
    public static final String USER_CREATE = "USER_CREATE";
    public static final String USER_UPDATE = "USER_UPDATE";
    public static final String USER_DELETE = "USER_DELETE";
    public static final String USER_BAN = "USER_BAN";
    public static final String USER_SUSPEND = "USER_SUSPEND";
    public static final String USER_REACTIVATE = "USER_REACTIVATE";
    public static final String USER_ROLE_CHANGE = "USER_ROLE_CHANGE";
    public static final String USER_TIER_CHANGE = "USER_TIER_CHANGE";
    public static final String BALANCE_EDIT = "BALANCE_EDIT";

    // tiền
    public static final String TRANSACTION_APPROVE = "TRANSACTION_APPROVE";
    public static final String TRANSACTION_CANCEL = "TRANSACTION_CANCEL";
    public static final String TRANSACTION_PROCESSING = "TRANSACTION_PROCESSING";
    public static final String PREMIUM_PURCHASE = "PREMIUM_PURCHASE";
    public static final String PREMIUM_RENEW = "PREMIUM_RENEW";

    // cấu hình
    public static final String TIER_CONFIG_UPDATE = "TIER_CONFIG_UPDATE";
    public static final String REPORT_REASON_CREATE = "REPORT_REASON_CREATE";
    public static final String REPORT_REASON_UPDATE = "REPORT_REASON_UPDATE";
    public static final String REPORT_REASON_DELETE = "REPORT_REASON_DELETE";

    // nội dung
    public static final String ADMIN_DOCUMENT_DELETE = "ADMIN_DOCUMENT_DELETE";
}

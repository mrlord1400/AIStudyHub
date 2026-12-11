package Utils;

import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.mail.Authenticator;
import javax.mail.Message;
import javax.mail.PasswordAuthentication;
import javax.mail.Session;
import javax.mail.Transport;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;

public class EmailUtil {

    private static final Logger LOG = Logger.getLogger(EmailUtil.class.getName());

    private static final String SENDER_DISPLAY_NAME = "AI Study Hub";

    // SMTP_USER is also the From address. SMTP_PASSWORD never leaves AppConfig/the Authenticator.
    private static String senderEmail() {
        return AppConfig.require("SMTP_USER");
    }

    // Hàm dùng chung để tạo Properties chuẩn, tránh lặp lại code
    static Properties getMailProperties() {
        Properties props = new Properties();
        props.put("mail.smtp.host", AppConfig.get("SMTP_HOST", "smtp.gmail.com"));
        props.put("mail.smtp.port", AppConfig.get("SMTP_PORT", "587"));
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.starttls.enable", "true");
        props.put("mail.smtp.ssl.protocols", "TLSv1.2");
        
        // FIX LỖI: Bỏ qua chờ phản hồi khi gửi lệnh QUIT để đóng kết nối
        props.put("mail.smtp.quitwait", "false"); 
        
        // Không có hạn chờ thì JavaMail chờ vô hạn và giữ luôn thread của request (F-78).
        String timeout = String.valueOf(AppConfig.getIntInRange("SMTP_TIMEOUT_MS", 10_000, 1_000, 60_000));
        props.put("mail.smtp.connectiontimeout", timeout);
        props.put("mail.smtp.timeout", timeout);
        props.put("mail.smtp.writetimeout", timeout);

        return props;
    }

    private static Session newSession() {
        final String user = AppConfig.require("SMTP_USER");
        final String password = AppConfig.require("SMTP_PASSWORD");
        return Session.getInstance(getMailProperties(), new Authenticator() {
            @Override
            protected PasswordAuthentication getPasswordAuthentication() {
                return new PasswordAuthentication(user, password);
            }
        });
    }

    public static boolean sendOTP(String toEmail, String otp) {
        try {
            Session session = newSession();
            MimeMessage message = new MimeMessage(session);
            message.setFrom(new InternetAddress(senderEmail(), SENDER_DISPLAY_NAME));
            message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(toEmail));

            // Set tiêu đề Email chuẩn UTF-8
            message.setSubject("Mã xác thực đổi mật khẩu - AI Study Hub", "UTF-8");

            // Truyền thẳng nội dung HTML
            message.setContent(buildOtpEmailHtml(otp), "text/html; charset=UTF-8");

            Transport.send(message);
            return true;
        } catch (Exception e) {
            LOG.log(Level.SEVERE, "SMTP error in sendOTP", e);
            return false;
        }
    }

    public static boolean sendPremiumExpiryWarning(String toEmail, String username, int hoursLeft) {
        String subject = "Gói Premium sắp hết hạn - AI Study Hub";
        String html = buildSimpleNoticeHtml(
                "Gói Premium sắp hết hạn",
                "Xin chào " + Html.esc(username) + ",<br><br>"
                + "Gói Premium của bạn sẽ hết hạn trong khoảng <strong>" + hoursLeft + " giờ</strong> tới. "
                + "Số dư trong ví hiện không đủ để hệ thống tự động gia hạn.<br><br>"
                + "Vui lòng nạp thêm Coin vào ví để tiếp tục sử dụng Premium không bị gián đoạn."
        );
        return sendHtmlEmail(toEmail, subject, html);
    }

    public static boolean sendPremiumDowngraded(String toEmail, String username) {
        String subject = "Gói Premium đã bị huỷ - AI Study Hub";
        String html = buildSimpleNoticeHtml(
                "Gói Premium đã bị huỷ",
                "Xin chào " + Html.esc(username) + ",<br><br>"
                + "Gói Premium của bạn đã hết hạn và không thể tự động gia hạn do số dư trong ví không đủ. "
                + "Tài khoản của bạn đã được chuyển về gói Free.<br><br>"
                + "Bạn có thể nạp Coin và nâng cấp lại Premium bất cứ lúc nào."
        );
        return sendHtmlEmail(toEmail, subject, html);
    }

    private static boolean sendHtmlEmail(String toEmail, String subject, String htmlBody) {
        try {
            Session session = newSession();
            MimeMessage message = new MimeMessage(session);
            message.setFrom(new InternetAddress(senderEmail(), SENDER_DISPLAY_NAME));
            message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(toEmail));
            message.setSubject(subject, "UTF-8");
            message.setContent(htmlBody, "text/html; charset=UTF-8");
            Transport.send(message);
            return true;
        } catch (Exception e) {
            LOG.log(Level.SEVERE, "SMTP error in sendHtmlEmail", e);
            return false;
        }
    }

    /**
     * Template email OTP dạng HTML
     */
    private static String buildOtpEmailHtml(String otp) {
        String logoUrl = "https://i.postimg.cc/nhWz4dLJ/web-app-manifest-512x512.png";

        return "<!DOCTYPE html>"
                + "<html>"
                + "<head><meta charset=\"UTF-8\"></head>"
                + "<body style=\"margin:0; padding:0; background-color:#f4f4f7; font-family:'Segoe UI', Arial, Helvetica, sans-serif;\">"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"background-color:#f4f4f7; padding:32px 16px;\">"
                + "<tr><td align=\"center\">"
                + "<table role=\"presentation\" width=\"480\" cellpadding=\"0\" cellspacing=\"0\" style=\"max-width:480px; width:100%; background-color:#ffffff; border-radius:16px; overflow:hidden; box-shadow:0 4px 18px rgba(92,60,245,0.12);\">"
                // Phần Header màu Gradient Tím + Logo
                + "<tr><td style=\"background:linear-gradient(135deg, #5c3cf5 0%, #7c3aed 100%); padding:36px 32px; text-align:center;\">"
                + "<div style=\"display:inline-block; width:56px; height:56px; background-color:rgba(255,255,255,0.18); border-radius:16px; text-align:center; line-height:62px;\">"
                + "<img src=\"" + logoUrl + "\" width=\"34\" height=\"34\" style=\"vertical-align:middle; border:none;\" alt=\"AI Study Hub Logo\" />"
                + "</div>"
                + "<div style=\"color:#ffffff; font-size:22px; font-weight:700; letter-spacing:0.3px; margin-top:12px;\">AI Study Hub</div>"
                + "</td></tr>"
                // Nội dung chính
                + "<tr><td style=\"padding:36px 32px 8px 32px;\">"
                + "<h1 style=\"margin:0 0 8px 0; font-size:20px; color:#111827; font-weight:700;\">Mã xác thực của bạn</h1>"
                + "<p style=\"margin:0 0 24px 0; font-size:14px; line-height:22px; color:#6b7280;\">"
                + "Chúng tôi nhận được yêu cầu đặt lại mật khẩu cho tài khoản AI Study Hub của bạn. "
                + "Vui lòng nhập mã bên dưới để tiếp tục:"
                + "</p>"
                + "</td></tr>"
                // Khối OTP
                + "<tr><td style=\"padding:0 32px;\">"
                + "<div style=\"background-color:#f5f3ff; border:1px solid #ddd6fe; border-radius:12px; padding:20px; text-align:center;\">"
                + "<span style=\"font-size:34px; font-weight:700; letter-spacing:10px; color:#5c3cf5;\">" + Html.esc(otp) + "</span>"
                + "</div>"
                + "</td></tr>"
                // Lưu ý thời gian
                + "<tr><td style=\"padding:16px 32px 0 32px;\">"
                + "<p style=\"margin:0; font-size:13px; color:#9ca3af; text-align:center;\">Mã có hiệu lực trong <strong style=\"color:#6b7280;\">2 phút</strong> kể từ thời điểm gửi.</p>"
                + "</td></tr>"
                // Dòng gạch ngang
                + "<tr><td style=\"padding:28px 32px 0 32px;\">"
                + "<hr style=\"border:none; border-top:1px solid #eef0f4; margin:0;\">"
                + "</td></tr>"
                // Lưu ý bảo mật
                + "<tr><td style=\"padding:20px 32px 32px 32px;\">"
                + "<p style=\"margin:0; font-size:12.5px; line-height:20px; color:#9ca3af;\">"
                + "Nếu bạn không yêu cầu đặt lại mật khẩu, hãy bỏ qua email này. "
                + "Tài khoản của bạn vẫn an toàn và không cần thực hiện thêm thao tác nào. "
                + "Không chia sẻ mã này cho bất kỳ ai, kể cả nhân viên AI Study Hub."
                + "</p>"
                + "</td></tr>"
                // Footer
                + "<tr><td style=\"background-color:#fafafa; padding:20px 32px; text-align:center;\">"
                + "<p style=\"margin:0; font-size:12px; color:#b0b3ba;\">Dự án SWP391 &middot; Đại học FPT</p>"
                + "</td></tr>"
                + "</table>"
                + "</td></tr>"
                + "</table>"
                + "</body>"
                + "</html>";
    }
    
    // Thêm 1 hàm mới
    private static String buildSimpleNoticeHtml(String title, String bodyHtml) {
        return "<!DOCTYPE html><html><head><meta charset=\"UTF-8\"></head>"
                + "<body style=\"margin:0;padding:0;background-color:#f4f4f7;font-family:'Segoe UI',Arial,sans-serif;\">"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"padding:32px 16px;\">"
                + "<tr><td align=\"center\">"
                + "<table role=\"presentation\" width=\"480\" cellpadding=\"0\" cellspacing=\"0\" style=\"max-width:480px;width:100%;background:#ffffff;border-radius:16px;overflow:hidden;box-shadow:0 4px 18px rgba(92,60,245,0.12);\">"
                + "<tr><td style=\"background:linear-gradient(135deg,#5c3cf5 0%,#7c3aed 100%);padding:28px 32px;text-align:center;color:#fff;font-size:20px;font-weight:700;\">" + title + "</td></tr>"
                + "<tr><td style=\"padding:32px;font-size:14px;line-height:22px;color:#374151;\">" + bodyHtml + "</td></tr>"
                + "<tr><td style=\"background:#fafafa;padding:16px 32px;text-align:center;\">"
                + "<span style=\"font-size:12px;color:#b0b3ba;\">Dự án SWP391 &middot; Đại học FPT</span></td></tr>"
                + "</table></td></tr></table></body></html>";
    }
}
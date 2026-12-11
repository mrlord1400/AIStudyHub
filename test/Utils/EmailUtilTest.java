package Utils;

import static org.junit.Assert.assertTrue;

import java.util.Properties;
import org.junit.Test;

/** Mọi lời gọi SMTP phải có hạn chờ (F-78). */
public class EmailUtilTest {

    @Test
    public void everySmtpStepHasATimeout() {
        Properties p = EmailUtil.getMailProperties();
        for (String key : new String[]{"mail.smtp.connectiontimeout", "mail.smtp.timeout", "mail.smtp.writetimeout"}) {
            assertTrue(key, Integer.parseInt(p.getProperty(key, "0")) > 0);
        }
    }
}
